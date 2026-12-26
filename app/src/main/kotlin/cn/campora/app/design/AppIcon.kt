package cn.campora.app.design

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import cn.campora.app.R

/**
 * Supported launcher icon styles for Campora.
 */
enum class AppIconOption(
    val id: String,
    val label: String,
    @StringRes val labelRes: Int,
    val aliasClassName: String,
    // Original, full-canvas artwork shared by the settings preview and SuperX.
    @DrawableRes val artworkRes: Int
) {
    LIGHT(
        id = "light",
        label = "浅色",
        labelRes = R.string.launcher_icon_light,
        aliasClassName = "cn.campora.app.LauncherLight",
        artworkRes = R.drawable.brand_artwork_light
    ),
    DARK(
        id = "dark",
        label = "深色",
        labelRes = R.string.launcher_icon_dark,
        aliasClassName = "cn.campora.app.LauncherDark",
        artworkRes = R.drawable.brand_artwork_dark
    );

    companion object {
        fun fromId(id: String?): AppIconOption = entries.firstOrNull { it.id == id } ?: LIGHT
    }
}

/**
 * Ordered alias update plan: enable [enableAlias] first so a valid launcher entry always exists,
 * then disable [disableAliases].
 */
data class IconTransition(
    val enableAlias: String,
    val disableAliases: List<String>
)

internal fun resolveIconTransition(active: AppIconOption, desired: AppIconOption): IconTransition? {
    if (active == desired) return null
    return IconTransition(
        enableAlias = desired.aliasClassName,
        disableAliases = AppIconOption.entries.filter { it != desired }.map { it.aliasClassName }
    )
}

/**
 * Maps every (app icon, system splash theme) pair to a static manifest <activity-alias>
 * so Android SystemUI draws the matching splash screen on the very first frame before process fork.
 */
internal data class LauncherAliasSpec(
    val icon: AppIconOption,
    val splash: LaunchRevealPreset,
    val aliasClassName: String
)

internal val ALL_LAUNCHER_ALIASES: List<LauncherAliasSpec> = listOf(
    LauncherAliasSpec(AppIconOption.LIGHT, LaunchRevealPreset.LIGHT, "cn.campora.app.LauncherLight"),
    LauncherAliasSpec(AppIconOption.DARK, LaunchRevealPreset.LIGHT, "cn.campora.app.LauncherDark"),
    LauncherAliasSpec(AppIconOption.LIGHT, LaunchRevealPreset.DARK, "cn.campora.app.LauncherLightSplashDark"),
    LauncherAliasSpec(AppIconOption.DARK, LaunchRevealPreset.DARK, "cn.campora.app.LauncherDarkSplashDark")
)

internal fun resolveLauncherAlias(icon: AppIconOption, splash: LaunchRevealPreset): String =
    ALL_LAUNCHER_ALIASES.first { it.icon == icon && it.splash == splash }.aliasClassName

internal fun resolveLauncherTransition(
    activeAlias: String,
    desiredIcon: AppIconOption,
    desiredSplash: LaunchRevealPreset
): IconTransition? {
    val target = resolveLauncherAlias(desiredIcon, desiredSplash)
    if (activeAlias == target) return null
    return IconTransition(
        enableAlias = target,
        disableAliases = ALL_LAUNCHER_ALIASES.map { it.aliasClassName }.filter { it != target }
    )
}

/**
 * Defers launcher activity-alias updates until [applyStagedIfNeeded] is called in Activity.onStop(),
 * preventing launchers/OEM systems from prematurely killing the visible Settings UI.
 */
object AppIconSwitcher {
    @Volatile
    private var staged: Pair<AppIconOption, LaunchRevealPreset>? = null

    fun currentActiveAlias(context: Context): String {
        val pm = context.packageManager
        val pkg = context.packageName
        for (spec in ALL_LAUNCHER_ALIASES) {
            val state = pm.getComponentEnabledSetting(ComponentName(pkg, spec.aliasClassName))
            if (state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED) {
                return spec.aliasClassName
            }
        }
        return AppIconOption.LIGHT.aliasClassName
    }

    fun currentActive(context: Context): AppIconOption {
        val active = currentActiveAlias(context)
        return ALL_LAUNCHER_ALIASES.firstOrNull { it.aliasClassName == active }?.icon ?: AppIconOption.LIGHT
    }

    internal fun currentActiveSplash(context: Context): LaunchRevealPreset {
        val active = currentActiveAlias(context)
        return ALL_LAUNCHER_ALIASES.firstOrNull { it.aliasClassName == active }?.splash ?: LaunchRevealPreset.LIGHT
    }

    fun stage(option: AppIconOption) {
        staged = option to LaunchRevealPreset.LIGHT
    }

    internal fun stage(icon: AppIconOption, splash: LaunchRevealPreset) {
        staged = icon to splash
    }

    fun hasStaged(): Boolean = staged != null

    fun clearStaged() {
        staged = null
    }

    fun applyStagedIfNeeded(context: Context): Boolean {
        val (targetIcon, targetSplash) = staged ?: return false
        staged = null
        val transition = resolveLauncherTransition(currentActiveAlias(context), targetIcon, targetSplash) ?: return false
        return runCatching {
            val pm = context.packageManager
            val pkg = context.packageName
            if(Build.VERSION.SDK_INT>=33) {
                pm.setComponentEnabledSettings(
                    listOf(PackageManager.ComponentEnabledSetting(
                        ComponentName(pkg, transition.enableAlias),
                        PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP
                    )) + transition.disableAliases.map { alias ->
                        PackageManager.ComponentEnabledSetting(ComponentName(pkg,alias),
                            PackageManager.COMPONENT_ENABLED_STATE_DISABLED,PackageManager.DONT_KILL_APP)
                    }
                )
            } else {
                pm.setComponentEnabledSetting(ComponentName(pkg,transition.enableAlias),
                    PackageManager.COMPONENT_ENABLED_STATE_ENABLED,PackageManager.DONT_KILL_APP)
                transition.disableAliases.forEach { alias ->
                    pm.setComponentEnabledSetting(ComponentName(pkg,alias),
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,PackageManager.DONT_KILL_APP)
                }
            }
            true
        }.getOrElse { staged = targetIcon to targetSplash; false }
    }
}
