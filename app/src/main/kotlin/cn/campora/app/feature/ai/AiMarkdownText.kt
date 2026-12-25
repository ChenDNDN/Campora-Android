package cn.campora.app.feature.ai

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.campora.app.design.CampusPalette
import cn.campora.app.design.LocalCampusDark
import cn.campora.app.design.LocalCampusToast
import cn.campora.app.design.campusClickable

internal sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class BulletItem(val text: String) : MdBlock
    data class NumberedItem(val index: String, val text: String) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class CodeBlock(val language: String, val code: String) : MdBlock
    data object Divider : MdBlock
}

/** Lightweight zero-dependency Markdown block parser (unit-testable). */
internal object AiMarkdownParser {
    private val headingRegex = Regex("^(#{1,3})\\s+(.+)$")
    private val bulletRegex = Regex("^[-*+]\\s+(.+)$")
    private val numberedRegex = Regex("^(\\d+[.)])\\s+(.+)$")
    private val dividerRegex = Regex("^(-{3,}|\\*{3,}|_{3,})$")

    fun parseBlocks(markdown: String): List<MdBlock> {
        val lines = markdown.replace("\r\n", "\n").split('\n')
        val blocks = mutableListOf<MdBlock>()
        var inCode = false
        var codeLang = ""
        val codeLines = mutableListOf<String>()
        val paraLines = mutableListOf<String>()

        fun flushPara() {
            if (paraLines.isNotEmpty()) {
                blocks.add(MdBlock.Paragraph(paraLines.joinToString("\n")))
                paraLines.clear()
            }
        }

        for (raw in lines) {
            val trimmed = raw.trim()
            if (trimmed.startsWith("```")) {
                flushPara()
                if (!inCode) {
                    inCode = true
                    codeLang = trimmed.removePrefix("```").trim()
                    codeLines.clear()
                } else {
                    blocks.add(MdBlock.CodeBlock(codeLang, codeLines.joinToString("\n")))
                    inCode = false
                    codeLang = ""
                    codeLines.clear()
                }
                continue
            }
            if (inCode) {
                codeLines.add(raw)
                continue
            }
            if (trimmed.isEmpty()) {
                flushPara()
                continue
            }
            if (dividerRegex.matches(trimmed)) {
                flushPara()
                blocks.add(MdBlock.Divider)
                continue
            }
            val hMatch = headingRegex.matchEntire(trimmed)
            if (hMatch != null) {
                flushPara()
                blocks.add(MdBlock.Heading(hMatch.groupValues[1].length, hMatch.groupValues[2].trim()))
                continue
            }
            if (trimmed.startsWith("> ")) {
                flushPara()
                blocks.add(MdBlock.Quote(trimmed.removePrefix("> ").trim()))
                continue
            }
            val bMatch = bulletRegex.matchEntire(trimmed)
            if (bMatch != null) {
                flushPara()
                blocks.add(MdBlock.BulletItem(bMatch.groupValues[1].trim()))
                continue
            }
            val nMatch = numberedRegex.matchEntire(trimmed)
            if (nMatch != null) {
                flushPara()
                blocks.add(MdBlock.NumberedItem(nMatch.groupValues[1], nMatch.groupValues[2].trim()))
                continue
            }
            paraLines.add(raw)
        }
        flushPara()
        if (inCode && codeLines.isNotEmpty()) {
            blocks.add(MdBlock.CodeBlock(codeLang, codeLines.joinToString("\n")))
        }
        return blocks
    }
}

@Suppress("DEPRECATION")
@Composable
internal fun AiMarkdownText(
    markdown: String,
    modifier: Modifier = Modifier
) {
    val dark = LocalCampusDark.current
    val ink = CampusPalette.ink(dark)
    val muted = CampusPalette.muted(dark)
    val accent = CampusPalette.accent(dark)
    val codeBg = CampusPalette.control(dark)
    val dividerColor = CampusPalette.divider(dark)
    val clipboard = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current
    val toast = LocalCampusToast.current

    val blocks = remember(markdown) { AiMarkdownParser.parseBlocks(markdown) }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEach { block ->
            when (block) {
                is MdBlock.Heading -> {
                    val size = when (block.level) {
                        1 -> 18.sp
                        2 -> 16.sp
                        else -> 15.sp
                    }
                    Text(
                        text = rememberInlineAnnotated(block.text, accent, codeBg),
                        fontSize = size,
                        lineHeight = size * 1.35f,
                        fontWeight = FontWeight.SemiBold,
                        color = ink
                    )
                }
                is MdBlock.Paragraph -> {
                    val annotated = rememberInlineAnnotated(block.text, accent, codeBg)
                    ClickableText(
                        text = annotated,
                        style = TextStyle(fontSize = 15.sp, lineHeight = 23.sp, color = ink),
                        onClick = { offset ->
                            annotated.getStringAnnotations("URL", offset, offset).firstOrNull()?.let { ann ->
                                runCatching { uriHandler.openUri(ann.item) }
                            }
                        }
                    )
                }
                is MdBlock.BulletItem -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("•", fontSize = 15.sp, lineHeight = 22.sp, color = muted, fontWeight = FontWeight.Bold)
                        val annotated = rememberInlineAnnotated(block.text, accent, codeBg)
                        ClickableText(
                            text = annotated,
                            modifier = Modifier.weight(1f),
                            style = TextStyle(fontSize = 15.sp, lineHeight = 22.sp, color = ink),
                            onClick = { offset ->
                                annotated.getStringAnnotations("URL", offset, offset).firstOrNull()?.let { ann ->
                                    runCatching { uriHandler.openUri(ann.item) }
                                }
                            }
                        )
                    }
                }
                is MdBlock.NumberedItem -> {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(block.index, fontSize = 14.sp, lineHeight = 22.sp, color = muted, fontWeight = FontWeight.Medium)
                        val annotated = rememberInlineAnnotated(block.text, accent, codeBg)
                        ClickableText(
                            text = annotated,
                            modifier = Modifier.weight(1f),
                            style = TextStyle(fontSize = 15.sp, lineHeight = 22.sp, color = ink),
                            onClick = { offset ->
                                annotated.getStringAnnotations("URL", offset, offset).firstOrNull()?.let { ann ->
                                    runCatching { uriHandler.openUri(ann.item) }
                                }
                            }
                        )
                    }
                }
                is MdBlock.Quote -> {
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(codeBg.copy(alpha = 0.65f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            Modifier.width(3.dp).heightIn(min = 18.dp).background(accent.copy(alpha = 0.7f), RoundedCornerShape(2.dp))
                        )
                        Text(
                            text = rememberInlineAnnotated(block.text, accent, codeBg),
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                            color = muted,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                is MdBlock.CodeBlock -> {
                    Column(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(codeBg)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = block.language.ifBlank { "code" },
                                fontSize = 12.sp,
                                color = muted,
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                text = "复制",
                                fontSize = 12.sp,
                                color = accent,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .campusClickable {
                                        clipboard.setText(AnnotatedString(block.code))
                                        toast?.show("已复制代码")
                                    }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = block.code,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = ink,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        )
                    }
                }
                MdBlock.Divider -> {
                    HorizontalDivider(color = dividerColor, thickness = 0.75.dp)
                }
            }
        }
    }
}

@Composable
private fun rememberInlineAnnotated(
    text: String,
    accent: androidx.compose.ui.graphics.Color,
    codeBg: androidx.compose.ui.graphics.Color
): AnnotatedString = remember(text, accent, codeBg) {
    val inlineToken = Regex(
        "\\[([^\\]]+)]\\((https?://[^)\\s]+)\\)|\\*\\*([^*]+)\\*\\*|\\*([^*\\n]+)\\*|`([^`]+)`"
    )
    buildAnnotatedString {
        var cursor = 0
        for (m in inlineToken.findAll(text)) {
            if (m.range.first > cursor) {
                append(text.substring(cursor, m.range.first))
            }
            when {
                m.groups[1] != null && m.groups[2] != null -> {
                    val label = m.groupValues[1]
                    val url = m.groupValues[2]
                    val start = length
                    append(label)
                    addStyle(SpanStyle(color = accent, textDecoration = TextDecoration.Underline), start, length)
                    addStringAnnotation("URL", url, start, length)
                }
                m.groups[3] != null -> {
                    val start = length
                    append(m.groupValues[3])
                    addStyle(SpanStyle(fontWeight = FontWeight.SemiBold), start, length)
                }
                m.groups[4] != null -> {
                    val start = length
                    append(m.groupValues[4])
                    addStyle(SpanStyle(fontStyle = FontStyle.Italic), start, length)
                }
                m.groups[5] != null -> {
                    val start = length
                    append(" ${m.groupValues[5]} ")
                    addStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 13.sp,
                            background = codeBg
                        ),
                        start,
                        length
                    )
                }
            }
            cursor = m.range.last + 1
        }
        if (cursor < text.length) append(text.substring(cursor))
    }
}
