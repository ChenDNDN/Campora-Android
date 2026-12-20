package cn.campora.app.design

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

@Composable internal fun CampusTheme(
    mode:String,
    design:CampusDesignTheme,
    content:@Composable () -> Unit
) {
    val dark = mode == "dark" || mode == "system" && isSystemInDarkTheme()
    val view = LocalView.current
    val activity = LocalActivity.current
    SideEffect {
        activity?.window?.let { window ->
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                window.isNavigationBarContrastEnforced = false
                window.isStatusBarContrastEnforced = false
            }
        }
    }
    val accent=CampusPalette.accent(dark)
    val onAccent=CampusPalette.onAccent(dark)
    val accentContainer=CampusPalette.accentContainer(dark)
    val onAccentContainer=CampusPalette.onAccentContainer(dark)
    val colors = if(dark) darkColorScheme(
        primary=accent,onPrimary=onAccent,primaryContainer=accentContainer,onPrimaryContainer=onAccentContainer,
        secondary=accent,onSecondary=onAccent,secondaryContainer=accentContainer,onSecondaryContainer=onAccentContainer,
        tertiary=accent,onTertiary=onAccent,tertiaryContainer=accentContainer,onTertiaryContainer=onAccentContainer,
        background=CampusPalette.darkBackground,surface=CampusPalette.darkBackground,surfaceVariant=CampusPalette.darkCard,
        surfaceContainerLowest=CampusPalette.darkBackground,surfaceContainerLow=CampusPalette.darkCard,
        surfaceContainer=CampusPalette.darkCard,surfaceContainerHigh=CampusPalette.darkPopup,
        surfaceContainerHighest=CampusPalette.darkControl,onSurface=CampusPalette.darkInk,
        onBackground=CampusPalette.darkInk,onSurfaceVariant=CampusPalette.darkMuted,
        outline=CampusPalette.darkOutlineStrong,outlineVariant=CampusPalette.darkOutline,surfaceTint=accent
    ) else lightColorScheme(
        primary=accent,onPrimary=onAccent,primaryContainer=accentContainer,onPrimaryContainer=onAccentContainer,
        secondary=accent,onSecondary=onAccent,secondaryContainer=accentContainer,onSecondaryContainer=onAccentContainer,
        tertiary=accent,onTertiary=onAccent,tertiaryContainer=accentContainer,onTertiaryContainer=onAccentContainer,
        background=CampusPalette.lightBackground,surface=CampusPalette.lightCard,surfaceVariant=CampusPalette.lightPanel,
        surfaceContainerLowest=CampusPalette.lightBackground,surfaceContainerLow=CampusPalette.lightPanel,
        surfaceContainer=CampusPalette.lightPanel,surfaceContainerHigh=CampusPalette.lightControl,
        surfaceContainerHighest=CampusPalette.lightControl,onSurface=CampusPalette.lightInk,
        onBackground=CampusPalette.lightInk,onSurfaceVariant=CampusPalette.lightMuted,
        outline=CampusPalette.lightOutlineStrong,outlineVariant=CampusPalette.lightOutline,surfaceTint=accent
    )
    CompositionLocalProvider(
        LocalCampusDesign provides design,
        LocalCampusDark provides dark
    ) {
        MaterialTheme(colorScheme=colors,shapes=Shapes(small=RoundedCornerShape(12.dp),medium=RoundedCornerShape(18.dp),large=RoundedCornerShape(26.dp)),content=content)
    }
}
