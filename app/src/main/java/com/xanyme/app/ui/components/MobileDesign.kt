package com.xanyme.app.ui.components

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
            else -> Color(0xFF0A0A0C)
        }
    val Surface: Color
        get() = when {
            !com.xanyme.app.ui.theme.AppearanceStore.darkActive ->
                Color.White
            com.xanyme.app.ui.theme.AppearanceStore.amoled ->
                Color(0xFF0A0A0A)
            else -> Color(0xFF121215)
        }
    val Card: Color
        get() = when {
            !com.xanyme.app.ui.theme.AppearanceStore.darkActive ->
                Color.White
            com.xanyme.app.ui.theme.AppearanceStore.amoled ->
                Color(0xFF101013)
            else -> Color(0xFF1A1A1F)
        }
    val Card2: Color
        get() = when {
            !com.xanyme.app.ui.theme.AppearanceStore.darkActive ->
                Color(0xFFE8E8EE)
            com.xanyme.app.ui.theme.AppearanceStore.amoled ->
                Color(0xFF16161A)
            else -> Color(0xFF25252C)
        }
    val Muted: Color
        get() = if (com.xanyme.app.ui.theme.AppearanceStore.darkActive) {
            Color(0xFF9B9BA7)
        } else {
            Color(0xFF5C5C68)
        }
    val Text: Color
        get() = if (com.xanyme.app.ui.theme.AppearanceStore.darkActive) {
            Color.White
        } else {
            Color(0xFF141419)
        }
    val Gutter = 20.dp
    val NavClearance = 130.dp
}

/** Press scale .955 on spring (pack .press), phone only. */
@Composable
fun Modifier.packPress(onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.955f else 1f,
        animationSpec = if (
            com.xanyme.app.ui.theme.AppearanceStore.reduceAnimations
        ) {
            androidx.compose.animation.core.snap()
        } else {
            spring(dampingRatio = 0.62f, stiffness = 420f)
        },
        label = "packPress"
    )
    return this
        .graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(interactionSource = interaction, indication = null) { onClick() }
}

@Composable
fun MobileSpringIn(content: @Composable () -> Unit) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val reduced =
        com.xanyme.app.ui.theme.AppearanceStore.reduceAnimations
    AnimatedVisibility(
        visible = shown,
        enter = if (reduced) {
            fadeIn(animationSpec = androidx.compose.animation.core.snap())
        } else {
            fadeIn(animationSpec = spring(dampingRatio = 0.85f, stiffness = 220f)) +
                slideInVertically(
                    animationSpec = spring(dampingRatio = 0.8f, stiffness = 200f),
                    initialOffsetY = { 24 }
                )
        }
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
    MobileSpringIn {
        Row(
            modifier = modifier.fillMaxWidth()
                .padding(top = 10.dp, bottom = 12.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title, color = Pack.Text, fontSize = 30.sp,
                    fontWeight = FontWeight.Bold, lineHeight = 34.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                val sub = subtitle ?: chip
                if (sub != null) {
                    Text(
                        sub, color = Pack.Muted, fontSize = 13.5.sp,
                        modifier = Modifier.padding(top = 2.dp),
                        maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (right != null) {
                Spacer(modifier = Modifier.width(12.dp))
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
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    Row(
        modifier = modifier
            .height(if (count != null) 44.dp else 40.dp)
            .clip(RoundedCornerShape(50))
            .background(if (selected) accent else Pack.Card2)
            .packPress(onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            // Pack.Text, not white (1.22.15, row 124): the
            // unselected chip sits on Pack.Card2, which is
            // near-white in Light — white words vanished.
            color = if (selected) onAccent else Pack.Text.copy(alpha = 0.9f),
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false
        )
        if (count != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Box(
                modifier = Modifier.clip(RoundedCornerShape(50))
                    .background(
                        if (selected) Color.Black.copy(alpha = 0.15f)
                        else Pack.Text.copy(alpha = 0.10f)
                    )
                    .padding(horizontal = 6.dp, vertical = 1.dp)
            ) {
                Text(
                    "$count",
                    color = if (selected) onAccent else Pack.Text,
                    fontSize = 12.sp, fontWeight = FontWeight.Bold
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
    Box(
        modifier = modifier.height(40.dp).clip(RoundedCornerShape(50))
            .background(Pack.Card2).packPress(onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = Pack.Text, fontSize = 13.5.sp,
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
    Row(
        modifier = modifier.fillMaxWidth().padding(bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text, color = Pack.Text, fontSize = 19.sp,
            fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f),
            maxLines = 2, overflow = TextOverflow.Ellipsis
        )
        if (action != null && onAction != null) {
            Box(
                modifier = Modifier.clip(RoundedCornerShape(50))
                    .packPress(onAction).padding(horizontal = 8.dp, vertical = 4.dp)
            ) {
                Text(action, color = Pack.Muted, fontSize = 13.sp,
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
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    Box(
        modifier = modifier.height(52.dp).clip(RoundedCornerShape(50))
            .background(if (enabled) accent else accent.copy(alpha = 0.4f))
            .packPress { if (enabled) onClick() }
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = onAccent, fontSize = 15.sp,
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
    Box(
        modifier = modifier.height(heightDp.dp).clip(RoundedCornerShape(50))
            .background(
                if (danger) Color(0xFFEF4444).copy(alpha = 0.15f) else Pack.Card2
            )
            .packPress(onClick).padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            color = if (danger) Color(0xFFF87171) else Pack.Text,
            fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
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
    Row(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(50))
            .background(Pack.Card).padding(4.dp)
    ) {
        options.forEachIndexed { i, label ->
            val selected = i == selectedIndex
            Box(
                modifier = Modifier.weight(1f).height(40.dp)
                    .clip(RoundedCornerShape(50))
                    .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .packPress { onSelect(i) }
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label,
                    color = if (selected) MaterialTheme.colorScheme.onPrimary else Pack.Muted,
                    fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold,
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
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(80.dp).clip(RoundedCornerShape(28.dp))
                .background(Pack.Card),
            contentAlignment = Alignment.Center
        ) {
            Text("X", color = Pack.Muted, fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold)
        }
        Text(title, color = Pack.Text, fontSize = 18.sp,
            fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp))
        Text(text, color = Pack.Muted, fontSize = 14.sp, lineHeight = 20.sp,
            modifier = Modifier.padding(top = 6.dp))
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(20.dp))
            MobilePrimaryButton(actionLabel, onAction)
        }
    }
}
