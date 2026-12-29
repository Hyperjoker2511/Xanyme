package com.xanyme.app.ui.components

import com.xanyme.app.ui.theme.motionIncoming
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Pack design system (1.22.0): faithful port of the owner's
 * mobile design pack tokens/geometry to Compose.
 * Pack: bg #0A0A0C, surface #121215, card #1A1A1F,
 * card2 #25252C, muted #9B9BA7, gutter 20, radii 16-28,
 * title 30, section 19, body 14.5/13.5, buttons h52 pill,
 * chips h40-44 pill, press scale .955 spring.
 * White/accent surfaces always carry explicit dark text.
 * Phone only: TV never calls these.
 */
object Pack {
    // AMOLED: phone canvas/surfaces go true black / near-black
    // with the toggle (see Theme.kt BackgroundDark).
    val Bg: Color
        get() = when {
            !com.xanyme.app.ui.theme.AppearanceStore.darkActive ->
                Color(0xFFF4F4F7)
            com.xanyme.app.ui.theme.AppearanceStore.amoled -> Color.Black
            else -> Color(0xFF050507)
        }
    val Surface: Color
        get() = when {
            !com.xanyme.app.ui.theme.AppearanceStore.darkActive ->
                Color.White
            com.xanyme.app.ui.theme.AppearanceStore.amoled ->
                Color(0xFF0A0A0A)
            else -> Color(0xFF101014)
        }
    val Card: Color
        get() = when {
            !com.xanyme.app.ui.theme.AppearanceStore.darkActive ->
                Color.White
            com.xanyme.app.ui.theme.AppearanceStore.amoled ->
                Color(0xFF0E0E12)
            else -> Color(0xFF14141A)
        }
    val Card2: Color
        get() = when {
            !com.xanyme.app.ui.theme.AppearanceStore.darkActive ->
                Color(0xFFE8E8EE)
            com.xanyme.app.ui.theme.AppearanceStore.amoled ->
                Color(0xFF1A1A1A)
            else -> Color(0xFF1B1B22)
        }
    val Muted: Color
        get() = if (com.xanyme.app.ui.theme.AppearanceStore.darkActive) {
            Color(0xFFA7A3B8)
        } else {
            Color(0xFF55555F)
        }
    val Text: Color
        get() = if (com.xanyme.app.ui.theme.AppearanceStore.darkActive) {
            Color(0xFFF4F2FA)
        } else {
            Color(0xFF141419)
        }
    val Gutter = 20.dp
    // Legacy fixed clearance; adaptive screens use
    // rememberPhoneNavClearance() (nav + margin + safe
    // area + gap) so the last item clears the nav on
    // any phone. Kept for any unmigrated caller.
    val NavClearance = 130.dp
}

/** Press scale .955 on spring (pack .press), phone only. */
@Composable
fun Modifier.packPress(onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        // Patch D: press travel only in On; Reduced is
        // fade-only and Off is static, so both rest at 1.
        targetValue = if (pressed &&
            com.xanyme.app.ui.theme.XMotion.isOn
        ) {
            0.955f
        } else {
            1f
        },
        animationSpec = com.xanyme.app.ui.theme.XMotion
            .springPress(),
        label = "packPress"
    )
    return this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(interactionSource = interaction, indication = null) { onClick() }
}

@Composable
fun MobileSpringIn(content: @Composable () -> Unit) {
    // Header wrapper: the header itself carries NO
    // offset (a header rising over static rows was the
    // 1.22.73 overlap) — TabStage's uniform whole-page
    // rise moves header and rows together. Kept as the
    // one place Library/History/Downloads/Settings
    // headers pass through.
    Box(
        modifier = Modifier.motionIncoming(
            "mobile-header", isTv = false, riseDp = 14.dp
        )
    ) { content() }
}

/** Pack ScreenTitle: 30sp bold, sub 13.5 muted, right slot.
 *  The Scaffold already applies the status-bar inset as its
 *  top content padding (M2, 1.22.0 re-check: adding
 *  statusBarsPadding here stacked it twice). */
@Composable
fun MobileHeader(
    title: String,
    subtitle: String? = null,
    chip: String? = null,
    modifier: Modifier = Modifier,
    right: @Composable (() -> Unit)? = null
) {
    val ad = rememberPhoneAdaptive()
    MobileSpringIn {
        Row(
            modifier = modifier.fillMaxWidth()
                .padding(top = ad.dp(10f), bottom = ad.dp(12f)),
            verticalAlignment = Alignment.Bottom
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title, color = Pack.Text, fontSize = ad.sp(30f),
                    fontWeight = FontWeight.Bold, lineHeight = ad.sp(34f),
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                val sub = subtitle ?: chip
                if (sub != null) {
                    Text(
                        sub, color = Pack.Muted, fontSize = ad.sp(13.5f),
                        modifier = Modifier.padding(top = 2.dp),
                        maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (right != null) {
                Spacer(modifier = Modifier.width(ad.dp(12f)))
                right()
            }
        }
    }
}

/** Pack chip h40 (h44 with count): selected = accent fill
 *  + explicit onAccent text (white accent -> black text). */
@Composable
fun MobileChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    count: Int? = null
) {
    val ad = rememberPhoneAdaptive()
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    Row(
        modifier = modifier
            // Patch D: 48 dp minimum touch target; compact
            // never means small.
            .height(
                maxOf(
                    ad.dp(if (count != null) 44f else 40f),
                    com.xanyme.app.ui.theme.DesignTokens.MinTouch
                )
            )
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) accent else Pack.Card2)
            .packPress(onClick)
            .padding(horizontal = ad.dp(16f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            // Pack.Text, not white (1.22.15, row 124): the
            // unselected chip sits on Pack.Card2, which is
            // near-white in Light — white words vanished.
            color = if (selected) onAccent else Pack.Text.copy(alpha = 0.9f),
            fontSize = ad.sp(14f),
            fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false
        )
        if (count != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier.clip(RoundedCornerShape(12.dp))
                    .background(
                        if (selected) Color.Black.copy(alpha = 0.15f)
                        else Pack.Text.copy(alpha = 0.10f)
                    )
                    .padding(horizontal = 6.dp, vertical = 1.dp)
            ) {
                Text(
                    "$count",
                    color = if (selected) onAccent else Pack.Text,
                    fontSize = ad.sp(12f), fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun MobileSecondaryAction(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ad = rememberPhoneAdaptive()
    Box(
        modifier = modifier.height(ad.dp(40f)).clip(RoundedCornerShape(12.dp))
            .background(Pack.Card2).packPress(onClick)
            .padding(horizontal = ad.dp(16f)),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Pack.Text, fontSize = ad.sp(13.5f),
            fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
    }
}

/** Pack SectionTitle: 19sp bold, px-5 pb-3, optional action. */
@Composable
fun MobileSectionTitle(
    text: String,
    modifier: Modifier = Modifier,
    action: String? = null,
    onAction: (() -> Unit)? = null
) {
    val ad = rememberPhoneAdaptive()
    Row(
        modifier = modifier.fillMaxWidth()
            .motionIncoming(
                "section-$text", isTv = false, riseDp = 10.dp
            )
            .padding(bottom = ad.dp(12f)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text, color = Pack.Text, fontSize = ad.sp(19f),
            fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
            maxLines = 2, overflow = TextOverflow.Ellipsis
        )
        if (action != null && onAction != null) {
            Box(
                modifier = Modifier.clip(RoundedCornerShape(12.dp))
                    .packPress(onAction).padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(action, color = Pack.Muted, fontSize = ad.sp(13f),
                    fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/** Pack primary Btn lg: h52 pill, accent + explicit onAccent. */
@Composable
fun MobilePrimaryButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val ad = rememberPhoneAdaptive()
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    Box(
        modifier = modifier.height(ad.dp(52f)).clip(RoundedCornerShape(12.dp))
            .background(if (enabled) accent else accent.copy(alpha = 0.4f))
            .packPress { if (enabled) onClick() }
            .padding(horizontal = ad.dp(20f)),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = onAccent, fontSize = ad.sp(15f),
            fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
            overflow = TextOverflow.Ellipsis)
    }
}

/** Pack soft Btn: card2 fill, white text, h44/52. */
@Composable
fun MobileSoftButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    danger: Boolean = false,
    heightDp: Int = 44
) {
    val ad = rememberPhoneAdaptive()
    Box(
        modifier = modifier.height(ad.dp(heightDp.toFloat())).clip(RoundedCornerShape(12.dp))
            .background(
                if (danger) com.xanyme.app.ui.theme.SemanticColors.ErrorBg else Pack.Card2
            )
            .packPress(onClick).padding(horizontal = ad.dp(16f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (danger) com.xanyme.app.ui.theme.SemanticColors.Error else Pack.Text,
            fontSize = ad.sp(14f), fontWeight = FontWeight.SemiBold,
            maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis
        )
    }
}

/** Pack Segmented: card track p4, card2 indicator springs. */
@Composable
fun MobileSegmented(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val ad = rememberPhoneAdaptive()
    Row(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(Pack.Card).padding(4.dp)
    ) {
        options.forEachIndexed { i, label ->
            val selected = i == selectedIndex
            Box(
                modifier = Modifier.weight(1f).height(ad.dp(40f))
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .packPress { onSelect(i) }
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary else Pack.Muted,
                    fontSize = ad.sp(13.5f), fontWeight = FontWeight.SemiBold,
                    maxLines = 1, softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Pack Empty: 80dp rounded-28 card icon well, title, text. */
@Composable
fun MobileEmpty(
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val ad = rememberPhoneAdaptive()
    Column(
        modifier = modifier.fillMaxWidth()
            .padding(horizontal = ad.dp(32f), vertical = ad.dp(48f)),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(ad.dp(80f)).clip(RoundedCornerShape(12.dp))
                .background(Pack.Card),
            contentAlignment = Alignment.Center
        ) {
            Text("X", color = Pack.Muted, fontSize = ad.sp(28f),
                fontWeight = FontWeight.ExtraBold)
        }
        Text(title, color = Pack.Text, fontSize = ad.sp(18f),
            fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = ad.dp(16f)))
        Text(text, color = Pack.Muted, fontSize = ad.sp(14f), lineHeight = ad.sp(20f),
            modifier = Modifier.padding(top = 6.dp))
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(ad.dp(20f)))
            MobilePrimaryButton(actionLabel, onAction)
        }
    }
}
