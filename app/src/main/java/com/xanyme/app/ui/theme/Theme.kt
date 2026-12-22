package com.xanyme.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.ui.unit.dp
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Full Bleed palette — owner pick A (plan Step 4, 2026-11-30): the
// violet accent and near-black surfaces supersede the earlier teal
// accent app-wide. Text on the accent is near-black (DESIGN-V1 token).
val Accent = Color(0xFF8B5CF6)
val AccentDarkText = Color(0xFF0B0B10)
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
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp)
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
    background = Color(0xFFF6F6F8),
    onBackground = Color(0xFF111114),
    surface = Color.White,
    onSurface = Color(0xFF111114),
    surfaceVariant = Color(0xFFE8E8EC),
    onSurfaceVariant = Color(0xFF55555E),
    secondary = accent,
    onSecondary = onAccent,
    outline = Color(0xFFD8D8DE)
)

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
    val colors = when {
        amoled && darkTheme -> darkColorScheme(
            primary = accent,
            onPrimary = onAccent,
            background = Color.Black,
            // Literal dark token values (see darkColors).
            onBackground = Color(0xFFF4F2FA),
            surface = Color(0xFF0A0A0A),
            onSurface = Color(0xFFF4F2FA),
            surfaceVariant = Color(0xFF1A1A1A),
            onSurfaceVariant = Color(0xFFA7A3B8),
            secondary = accent,
            onSecondary = onAccent,
            outline = Color(0xFF222222)
        )
        darkTheme -> darkColors(accent, onAccent)
        else -> lightColors(accent, onAccent)
    }
    MaterialTheme(
        colorScheme = colors,
        typography = XanymeTypography,
        shapes = xanymeShapesFor(AppearanceStore.cardRoundnessDp),
        content = content
    )
}
