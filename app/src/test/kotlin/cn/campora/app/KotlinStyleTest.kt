package cn.campora.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KotlinStyleTest {
    @Test fun kotlinSourcesRespectEditorConfigWhitespace() {
        for (root in listOf("src/main/kotlin", "src/test/kotlin")) {
            File(root).walkTopDown().filter { it.isFile && it.extension == "kt" }.forEach { file ->
                val text = file.readText()
                assertTrue("Missing final newline in $file", text.endsWith('\n'))
                text.lineSequence().forEachIndexed { index, line ->
                    assertEquals("$file line ${index + 1}", line.trimEnd(), line)
                    assertFalse("$file line ${index + 1}", line.startsWith('\t'))
                }
            }
        }
    }
}
