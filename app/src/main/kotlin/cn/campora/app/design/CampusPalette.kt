package cn.campora.app.design

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** Campora's neutral palette:
 * Light: #F2F2F7 grouped canvas + borderless crisp #FFFFFF cards;
 * Dark: deep obsidian #09090B canvas + #161618 elevated cards with top-lit specular hairline. */
internal object CampusPalette {
    // Light appearance
    val lightBackground=Color(0xFFF2F2F7)
    val lightCard=Color.White
    val lightPanel=Color.White
    val lightControl=Color(0xFFE5E5EA)
    // Whisper-soft classic bottom tab highlight pill on #F2F2F7
    val lightSelected=Color(0xFFE5E5EC)
    val lightInk=Color(0xFF1C1C1E)
    val lightMuted=Color(0xFF6E6E73)
    val lightInactiveGlyph=Color(0xFF86868B)
    val lightOutline=Color(0xFFE5E5EA)
    val lightOutlineStrong=Color(0xFFC7C7CC)
    val lightAccent=Color(0xFF1C1C1E)
    val lightOnAccent=Color.White
    val lightAccentContainer=Color(0xFFE5E5EA)
    val lightOnAccentContainer=Color(0xFF1C1C1E)

    // Dark appearance (Deep obsidian canvas + elevated charcoal layers)
    val darkBackground=Color(0xFF09090B)
    val darkCard=Color(0xFF161618)
    val darkPopup=Color(0xFF1F1F23)
    val darkControl=Color(0xFF242429)
    // Whisper-soft classic bottom tab highlight pill on #09090B
    val darkSelected=Color(0xFF1C1C20)
    val darkInk=Color(0xFFF2F2F5)
    val darkMuted=Color(0xFF8E8E96)
    val darkInactiveGlyph=Color(0xFF9898A0)
    val darkOutline=Color(0xFF242429)
    val darkOutlineStrong=Color(0xFF3E3E45)
    val darkAccent=Color(0xFFF2F2F5)
    val darkOnAccent=Color(0xFF09090B)
    val darkAccentContainer=Color(0xFF242429)
    val darkOnAccentContainer=Color(0xFFF2F2F5)

    fun background(dark:Boolean)=if(dark) darkBackground else lightBackground
    fun card(dark:Boolean)=if(dark) darkCard else lightCard
    fun panel(dark:Boolean)=if(dark) darkCard else lightPanel
    fun popup(dark:Boolean)=if(dark) darkPopup else lightCard
    fun control(dark:Boolean)=if(dark) darkControl else lightControl
    fun outline(dark:Boolean)=if(dark) darkOutline else lightOutline
    fun outlineStrong(dark:Boolean)=if(dark) darkOutlineStrong else lightOutlineStrong
    fun ink(dark:Boolean)=if(dark) darkInk else lightInk
    fun muted(dark:Boolean)=if(dark) darkMuted else lightMuted
    fun accent(dark:Boolean)=if(dark) darkAccent else lightAccent
    fun onAccent(dark:Boolean)=if(dark) darkOnAccent else lightOnAccent
    fun accentContainer(dark:Boolean)=if(dark) darkAccentContainer else lightAccentContainer
    fun onAccentContainer(dark:Boolean)=if(dark) darkOnAccentContainer else lightOnAccentContainer

    // Shared semantic colors (consistent across all pages)
    val lightSuccess=Color(0xFF187449)
    val darkSuccess=Color(0xFF7DD7A0)
    val lightWarning=Color(0xFFB7790A)
    val darkWarning=Color(0xFFF6C667)
    val lightDanger=Color(0xFFC93428)
    val darkDanger=Color(0xFFFF8379)

    // Brand colors reserved for app icon, Welcome screen, and brand showcases
    val brandLightBg=Color(0xFFF4F1E8)
    val brandLightPrimary=Color(0xFF0E4F43)
    val brandLightSecondary=Color(0xFF20765E) // WCAG AA on #F4F1E8
    val brandDarkBg=Color(0xFF000000)
    val brandDarkPrimary=Color(0xFF2EC492)
    val brandDarkSecondary=Color(0xFFF4F1E8)

    fun success(dark:Boolean)=if(dark) darkSuccess else lightSuccess
    fun warning(dark:Boolean)=if(dark) darkWarning else lightWarning
    fun danger(dark:Boolean)=if(dark) darkDanger else lightDanger
    fun link(dark:Boolean)=glassNavigationAccent(dark)
    fun disabled(dark:Boolean)=muted(dark).copy(alpha=.45f)
    fun pressed(dark:Boolean)=if(dark) Color.White.copy(alpha=.08f) else Color.Black.copy(alpha=.05f)
    fun selectedState(dark:Boolean)=if(dark) darkSelected else lightSelected

    /** Borderless pure white cards on light #F2F2F7; subtle specular hairline on deep obsidian #09090B. */
    fun cardBorder(dark:Boolean):Color=if(dark) Color.White.copy(alpha=.06f) else Color.Transparent
    /** Top-lit vertical specular hairline brush giving dark elevated cards crisp physical depth. */
    fun cardBorderBrush(dark:Boolean):Brush?=if(dark) {
        Brush.verticalGradient(
            0.0f to Color.White.copy(alpha=0.09f),
            0.35f to Color.White.copy(alpha=0.04f),
            1.0f to Color.White.copy(alpha=0.015f)
        )
    } else null
    /** Ultra-crisp inset row divider matching Campora design tokens. */
    fun divider(dark:Boolean):Color=if(dark) Color.White.copy(alpha=.065f) else Color.Black.copy(alpha=.07f)

    // Shared blue for links and actions. The glass tab lens uses the classic foreground.
    fun glassNavigationAccent(dark:Boolean):Color =
        if (dark) Color(0xFF0A84FF) else Color(0xFF007AFF)

    fun tabInk(dark:Boolean,selected:Boolean,glass:Boolean,onSurface:Color):Color =
        if(glass) {
            if(selected) (if(dark) darkInk else lightInk)
            else if(dark) darkMuted else lightInactiveGlyph
        } else if(dark && !selected) darkInactiveGlyph else onSurface

    fun selected(background:Color)=if(background==darkBackground) darkSelected else lightSelected
}
