package com.xanyme.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.ui.unit.dp
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.animation.animateColorAsState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Full Bleed palette — owner pick A (plan Step 4, 2026-11-30): the
// violet accent and near-black surfaces supersede the earlier teal
// accent app-wide. Text on the accent is near-black (DESIGN-V1 token).
val Accent = Color(0xFF8B5CF6)
val AccentDarkText = Color(0xFF0B0B10)

/**
 * Patch D material polish tokens: one 4 dp spacing grid,
 * one shape family, one accent, M3 state-layer alphas and
 * a 48 dp minimum touch target. Compact means breathing
 * room kept, never small: text and targets do not shrink
 * to fit more in. New/retouched surfaces read these;
 * proven TV geometry (du units) is untouched.
 */
object DesignTokens {
    val Space1 = 4.dp
    val Space2 = 8.dp
    val Space3 = 12.dp
    val Space4 = 16.dp
    val Space5 = 20.dp
    val Space6 = 24.dp
    val Space8 = 32.dp
    val RadiusSmall = 8.dp
    val RadiusMedium = 12.dp
    val RadiusCard = 16.dp
    val RadiusLarge = 20.dp
    val RadiusSheet = 24.dp
    val MinTouch = 48.dp
    // M3 state layers (alpha of the content/accent colour).
    const val StateHover = 0.08f
    const val StateFocus = 0.10f
    const val StatePressed = 0.12f
    const val StateSelected = 0.16f
    const val StateDisabledContent = 0.38f
}
// AMOLED (1.22.6 doubt review): the hardcoded canvas/surface
// tokens follow AppearanceStore too — the Material scheme
// alone left most screens on the old near-black, so the toggle
// looked dead. Snapshot reads in composition recompose live.
// Light/Dark/System (1.22.7): tokens follow the effective
// dark state MainActivity resolves; AMOLED only darkens dark.
val BackgroundDark: Color
    get() = when {
        !AppearanceStore.darkActive -> Color(0xFFF4F4F7)
        AppearanceStore.amoled -> Color.Black
        else -> Color(0xFF050507)
    }
val SurfaceDark: Color
    get() = when {
        !AppearanceStore.darkActive -> Color.White
        AppearanceStore.amoled -> Color(0xFF0A0A0A)
        else -> Color(0xFF101014)
    }
val SurfaceVariantDark: Color
    get() = when {
        !AppearanceStore.darkActive -> Color(0xFFE8E8EE)
        AppearanceStore.amoled -> Color(0xFF1A1A1A)
        else -> Color(0xFF1B1B22)
    }
val TextPrimary: Color
    get() = if (AppearanceStore.darkActive) Color(0xFFF4F2FA)
    else Color(0xFF141419)
val TextSecondary: Color
    get() = if (AppearanceStore.darkActive) Color(0xFFA7A3B8)
    else Color(0xFF55555F)
val TextFaint: Color
    get() = if (AppearanceStore.darkActive) Color(0xFF6E6A82)
    else Color(0xFF8A8A96)
val DividerDark: Color
    get() = if (AppearanceStore.darkActive) Color(0xFF23232B)
    else Color(0xFFDCDCE4)

/**
 * Shared semantic status colors used across mobile and TV screens
 * so warnings, errors, success states, and AniList accents stay
 * visually consistent everywhere instead of drifting per screen.
 */
object SemanticColors {
    val Warning = Color(0xFFFBBF24)
    val WarningText = Color(0xFFFDE68A)
    val WarningBg = Color(0xFFFBBF24).copy(alpha = 0.14f)
    val Error = Color(0xFFF87171)
    val ErrorBg = Color(0xFFF87171).copy(alpha = 0.14f)
    val Success = Color(0xFF4ADE80)
    val Info = Color(0xFF60A5FA)
    val AnilistBlue = Color(0xFF02A9FF)
    val ScoreGold = Color(0xFFFFC53D)
}

/**
 * Always-dark overlay colors for video player sheets and HUDs.
 * Video playback stays dark even when the viewer selects Light
 * theme, so these never flip to white behind white overlay text.
 */
// Player settings (1.23.25): forced-dark sheet in
// BOTH app themes — a light app theme must never turn
// the player settings white behind the video. AMOLED
// darkens the same forced-dark surfaces further.
// Opaque fills keep ghost away.
object PlayerOverlayColors {
    val Surface: Color
        get() = if (AppearanceStore.amoled) {
            Color(0xFF0A0A0A)
        } else {
            Color(0xFF101014)
        }
    val SurfaceRaised: Color
        get() = if (AppearanceStore.amoled) {
            Color(0xFF1A1A1A)
        } else {
            Color(0xFF1B1B22)
        }
    val OnSurface = Color(0xFFF4F2FA)
    val Muted = Color(0xFFA7A3B8)
    val PillBg = Color.White.copy(alpha = 0.06f)
    val PillBorder = Color.White.copy(alpha = 0.12f)
}

// Full Bleed surfaces (DESIGN-V1 tokens): translucent white fills over
// the canvas / artwork — never solid grey boxes.
val SurfaceFill: Color
    get() = if (AppearanceStore.darkActive) {
        Color.White.copy(alpha = 0.06f)
    } else {
        Color.Black.copy(alpha = 0.05f)
    }
val SurfaceFillRaised: Color
    get() = if (AppearanceStore.darkActive) {
        Color.White.copy(alpha = 0.12f)
    } else {
        Color.Black.copy(alpha = 0.09f)
    }

// TV type scale (DESIGN-V1 tokens): hero/details title 48sp bold,
// screen title 32sp bold, section title 26sp semibold, card title
// 17-18sp, body 18sp, meta 15sp, pill labels 12-13sp. Nothing else.
val XanymeTypography = Typography(
    displayLarge = TextStyle(fontSize = 48.sp, fontWeight = FontWeight.Bold),
    headlineLarge = TextStyle(fontSize = 32.sp, fontWeight = FontWeight.Bold),
    headlineMedium = TextStyle(fontSize = 28.sp, fontWeight = FontWeight.Bold),
    headlineSmall = TextStyle(fontSize = 24.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 18.sp),
    bodyMedium = TextStyle(fontSize = 15.sp),
    bodySmall = TextStyle(fontSize = 13.sp),
    labelLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold),
    labelMedium = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
    labelSmall = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold)
)

// 1.20.0 full-redesign shape language: soft, large radii
// everywhere (ColorOS feel) — cards, buttons, dialogs, sheets
// all read as one family on phone and TV. Shapes only; no
// focus or layout behaviour changes.
val XanymeShapes = Shapes(
    // Restored 10 dp (fresh review P2): extraSmall had
    // drifted to RadiusSmall's 8 dp, shrinking every
    // extra-small Material corner (chips, small buttons)
    // from the shipped shape language.
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(DesignTokens.RadiusMedium),
    medium = RoundedCornerShape(DesignTokens.RadiusCard),
    large = RoundedCornerShape(DesignTokens.RadiusLarge),
    extraLarge = RoundedCornerShape(DesignTokens.RadiusSheet)
)

/**
 * Corner radius (Patch F1): the card-roundness pick also
 * shapes Material buttons/dialogs/sheets, so Sharp /
 * Soft / Round is one family everywhere. Soft (18, the
 * shipped default) is [XanymeShapes] exactly — an update
 * changes no corner until the viewer picks.
 */
fun xanymeShapesFor(cardRoundnessDp: Int): Shapes =
    when (cardRoundnessDp) {
        8 -> Shapes(
            extraSmall = RoundedCornerShape(6.dp),
            small = RoundedCornerShape(8.dp),
            medium = RoundedCornerShape(10.dp),
            large = RoundedCornerShape(12.dp),
            extraLarge = RoundedCornerShape(16.dp)
        )
        28 -> Shapes(
            extraSmall = RoundedCornerShape(14.dp),
            small = RoundedCornerShape(18.dp),
            medium = RoundedCornerShape(22.dp),
            large = RoundedCornerShape(28.dp),
            extraLarge = RoundedCornerShape(32.dp)
        )
        else -> XanymeShapes
    }

// 1.22.15 (row 124): the dark scheme's colours are the
// tokens' DARK values stated literally, not read back
// through AppearanceStore.darkActive. A scheme built for
// darkTheme=true must never be able to pick up a light
// token (or the reverse) in a frame where the store and
// the composition disagree — that mix is the faint-titles
// photo. Values mirror BackgroundDark/SurfaceDark/
// SurfaceVariantDark/TextPrimary/TextSecondary/DividerDark
// in their dark, non-AMOLED state exactly.
private fun darkColors(accent: Color, onAccent: Color) = darkColorScheme(
    primary = accent,
    onPrimary = onAccent,
    background = Color(0xFF050507),
    onBackground = Color(0xFFF4F2FA),
    surface = Color(0xFF101014),
    onSurface = Color(0xFFF4F2FA),
    surfaceVariant = Color(0xFF1B1B22),
    onSurfaceVariant = Color(0xFFA7A3B8),
    secondary = accent,
    onSecondary = onAccent,
    outline = Color(0xFF23232B)
)

private fun lightColors(accent: Color, onAccent: Color) = lightColorScheme(
    primary = accent,
    onPrimary = onAccent,
    background = Color(0xFFF4F4F7),
    onBackground = Color(0xFF141419),
    surface = Color.White,
    onSurface = Color(0xFF141419),
    surfaceVariant = Color(0xFFE8E8EE),
    onSurfaceVariant = Color(0xFF55555F),
    secondary = accent,
    onSecondary = onAccent,
    outline = Color(0xFFDCDCE4)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun XanymeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    amoled: Boolean = false,
    // The viewer's accent (1.6.0): [Accent]/[AccentDarkText] stay
    // the defaults; MainActivity passes AccentStore's current
    // preset so a Settings pick recolours the whole app live.
    // Default accent is WHITE (owner ruling, 2026-12-02: white
    // like Zangetsu — "very good for my eyes"); MainActivity
    // always passes AccentStore's current colour, so this
    // default only shapes compositions the store doesn't feed
    // (test fixtures, previews) — it must match production's
    // no-preference state, which is White. The violet [Accent]
    // remains as a picker preset in AccentStore.
    accent: Color = Color.White,
    onAccent: Color = AccentDarkText,
    content: @Composable () -> Unit
) {
    // Patch D animated accent: one 250 ms crossfade (80 ms
    // Reduced, snap Off) feeds BOTH the Material scheme
    // and AccentStore's direct readers, so the whole app
    // recolours together instead of half snapping. The
    // caller passes the TARGET colour; publishing the
    // animated value back through AccentStore cannot loop
    // because MainActivity reads targetColor, not current.
    val animatedAccent by animateColorAsState(
        targetValue = accent,
        animationSpec = XMotion.color(MotionPolicy.ACCENT_MS),
        label = "animatedAccent"
    )
    SideEffect { AccentStore.noteAnimatedColor(animatedAccent) }
    val colors = when {
        amoled && darkTheme -> darkColorScheme(
            primary = animatedAccent,
            onPrimary = onAccent,
            background = Color.Black,
            // Literal dark token values (see darkColors).
            onBackground = Color(0xFFF4F2FA),
            surface = Color(0xFF0A0A0A),
            onSurface = Color(0xFFF4F2FA),
            surfaceVariant = Color(0xFF1A1A1A),
            onSurfaceVariant = Color(0xFFA7A3B8),
            secondary = animatedAccent,
            onSecondary = onAccent,
            outline = Color(0xFF222222)
        )
        darkTheme -> darkColors(animatedAccent, onAccent)
        else -> lightColors(animatedAccent, onAccent)
    }
    // Off is truly static: no ripple travel anywhere.
    // Reduced keeps the ripple (a fade-class feedback).
    val ripple = if (XMotion.isOff) {
        null
    } else {
        LocalRippleConfiguration.current
    }
    CompositionLocalProvider(
        LocalRippleConfiguration provides ripple
    ) {
        MaterialTheme(
            colorScheme = colors,
            typography = XanymeTypography,
            shapes = xanymeShapesFor(AppearanceStore.cardRoundnessDp),
            content = content
        )
    }
}
