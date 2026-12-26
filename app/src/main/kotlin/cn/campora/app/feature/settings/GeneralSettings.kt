package cn.campora.app.feature.settings

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.campora.app.data.CampusViewModel
import cn.campora.app.design.*
import cn.campora.app.school.AccountCard

@Composable
internal fun GeneralSettings(
    hapticsEnabled: Boolean, channelCount: Int, vm: CampusViewModel,
    panel: Color, outline: Color, ink: Color, muted: Color, openSection: (String) -> Unit
) {
    AccountCard(panel,outline) {
        Row(Modifier.fillMaxWidth().settingsRowHeight()
            .toggleable(value=hapticsEnabled,role=Role.Switch,interactionSource=rememberCampusPressSource(),
                indication=LocalIndication.current,onValueChange={vm.haptics(it)})
            .padding(horizontal=SettingsCapsule.horizontal,vertical=SettingsCapsule.vertical),
            verticalAlignment=Alignment.CenterVertically) {
            Text("触觉反馈",Modifier.weight(1f),fontSize=16.sp,color=ink)
            CampusToggle(hapticsEnabled)
        }
        if (channelCount > 0) {
            SettingsCapsuleDivider()
            Row(Modifier.fillMaxWidth().settingsRowHeight().campusClickable { openSection("日常频道") }
                .padding(horizontal=SettingsCapsule.horizontal,vertical=SettingsCapsule.vertical),
                verticalAlignment=Alignment.CenterVertically) {
                Text("日常频道",Modifier.weight(1f),fontSize=16.sp,color=ink)
                Text("${channelCount} 个频道",fontSize=14.sp,color=muted)
                Spacer(Modifier.width(7.dp))
                Icon(Icons.Default.KeyboardArrowRight,"进入",tint=muted,modifier=Modifier.size(20.dp))
            }
        }
    }
}

@Composable
internal fun AppearanceSettings(
    mode: String, design: CampusDesignTheme, aiButtonSide: String, appIcon: AppIconOption, vm: CampusViewModel,
    panel: Color, outline: Color, ink: Color, muted: Color, openSection: (String) -> Unit
) {
    var applyingTheme by remember { mutableStateOf(false) }
    val isGlass = design == CampusDesignTheme.LIQUID_GLASS
    val activity = androidx.activity.compose.LocalActivity.current
    val launchRevealPreset = vm.launchRevealPreset.collectAsStateWithLifecycle().value ?: LaunchRevealPreset.LIGHT
    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        // Capsule 1: Appearance theme
        AccountCard(panel, outline) {
            GeneralChoiceRow("外观", mode,
                listOf("system" to "系统", "light" to "浅色", "dark" to "深色"),
                ink, muted, onSelect = { vm.theme(it) })
        }
        // Capsule 2: Tab bar style
        AccountCard(panel, outline) {
            GeneralChoiceRow("标签栏", design.id,
                CampusDesignTheme.entries.map { it.id to it.label },
                ink, muted, onSelect = { id ->
                    val next = CampusDesignTheme.fromId(id)
                    if (!applyingTheme && next != design) {
                        applyingTheme = true
                        vm.setDesignTheme(next, onSaved = { applyingTheme = false }, onFailure = { applyingTheme = false })
                    }
                })
        }
        // Capsule 3: Liquid Glass AI button side (strictly fixed small capsule height)
        val disabledInk = muted.copy(alpha = 0.55f)
        AccountCard(panel, outline) {
            Row(
                Modifier.fillMaxWidth().height(SettingsCapsule.smallHeight)
                    .padding(horizontal = SettingsCapsule.horizontal),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "AI 助手位置",
                    Modifier.weight(1f),
                    fontSize = 16.sp,
                    color = if (isGlass) ink else disabledInk
                )
                if (isGlass) {
                    CampusSegmentedControl(
                        options = listOf("left" to "左侧", "right" to "右侧"),
                        selectedOption = aiButtonSide,
                        modifier = Modifier.width(116.dp),
                        height = 34.dp,
                        onSelect = { vm.setAiButtonSide(it) }
                    )
                } else {
                    Text(
                        "仅在标签栏为 Liquid Glass 时可用",
                        fontSize = 12.sp,
                        color = disabledInk
                    )
                }
            }
        }
        // Capsule 4: App icon
        AccountCard(panel, outline) {
            Row(Modifier.fillMaxWidth().settingsRowHeight().campusClickable { openSection("应用图标") }
                .padding(horizontal = SettingsCapsule.horizontal, vertical = SettingsCapsule.vertical),
                verticalAlignment = Alignment.CenterVertically) {
                Text("应用图标", Modifier.weight(1f), fontSize = 16.sp, color = ink)
                Text(androidx.compose.ui.res.stringResource(appIcon.labelRes), fontSize = 14.sp, color = muted)
                Spacer(Modifier.width(7.dp))
                Icon(Icons.Default.KeyboardArrowRight, "进入", tint = muted, modifier = Modifier.size(20.dp))
            }
        }
        // Capsule 5: Launch splash animation (user-selected Light / Dark, defaults to Light)
        AccountCard(panel, outline) {
            Row(
                Modifier.fillMaxWidth().height(SettingsCapsule.smallHeight)
                    .padding(horizontal = SettingsCapsule.horizontal),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("启动动画", Modifier.weight(1f), fontSize = 16.sp, color = ink)
                CampusSegmentedControl(
                    options = LaunchRevealPreset.entries.map { it to it.label },
                    selectedOption = launchRevealPreset,
                    modifier = Modifier.width(116.dp),
                    height = 34.dp,
                    onSelect = { nextPreset ->
                        vm.setLaunchRevealPreset(nextPreset)
                        runCatching {
                            activity?.splashScreen?.setSplashScreenTheme(
                                resolveSystemSplashThemeRes(nextPreset)
                            )
                        }
                    }
                )
            }
        }
    }
}
