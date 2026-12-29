package com.xanyme.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xanyme.app.ui.theme.DesignTokens
import com.xanyme.app.ui.theme.SemanticColors
import com.xanyme.app.ui.tv.TvColors

/** Semantic visual tone shared by banners across TV and mobile. */
enum class XanymeStatusTone { WARNING, ERROR, INFO, SUCCESS }

/**
 * Shared status banner used across phone and TV screens so
 * warnings, errors, info notices, and success states share one
 * shape, spacing, typography, and SemanticColors palette.
 */
@Composable
fun XanymeStatusBanner(
    message: String,
    tone: XanymeStatusTone = XanymeStatusTone.INFO,
    isTv: Boolean = false,
    icon: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val (bg, fg, glyph) = when (tone) {
        XanymeStatusTone.WARNING -> Triple(
            SemanticColors.WarningBg,
            SemanticColors.WarningText,
            icon ?: "⚠"
        )
        XanymeStatusTone.ERROR -> Triple(
            SemanticColors.ErrorBg,
            SemanticColors.Error,
            icon ?: "!"
        )
        XanymeStatusTone.SUCCESS -> Triple(
            SemanticColors.Success.copy(alpha = 0.14f),
            SemanticColors.Success,
            icon ?: "✓"
        )
        XanymeStatusTone.INFO -> Triple(
            SemanticColors.Info.copy(alpha = 0.14f),
            SemanticColors.Info,
            icon ?: "i"
        )
    }
    val shape = RoundedCornerShape(DesignTokens.RadiusCard)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(bg)
            .padding(
                horizontal = if (isTv) 18.dp else DesignTokens.Space4,
                vertical = if (isTv) 14.dp else DesignTokens.Space3
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (glyph.isNotBlank()) {
            Text(
                text = glyph,
                color = fg,
                fontSize = if (isTv) 16.sp else 15.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.width(DesignTokens.Space3))
        }
        Text(
            text = message,
            color = fg,
            fontSize = if (isTv) 14.sp else 13.sp,
            lineHeight = if (isTv) 20.sp else 18.sp,
            modifier = Modifier.weight(1f)
        )
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            Spacer(Modifier.width(DesignTokens.Space3))
            Box(
                modifier = Modifier
                    .heightIn(min = if (isTv) 40.dp else 36.dp)
                    .clip(RoundedCornerShape(DesignTokens.RadiusSmall))
                    .background(fg.copy(alpha = 0.16f))
                    .tvFocus(isTv, RoundedCornerShape(DesignTokens.RadiusSmall))
                    .clickable(onClick = onAction)
                    .padding(horizontal = DesignTokens.Space3, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = actionLabel,
                    color = fg,
                    fontSize = if (isTv) 13.sp else 12.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

/**
 * Shared compact pill badge for resolutions, codecs, SUB/DUB,
 * filler tags, and status readouts across TV and mobile.
 */
@Composable
fun XanymeBadgePill(
    label: String,
    modifier: Modifier = Modifier,
    isTv: Boolean = false,
    containerColor: Color = if (isTv) TvColors.Surface2 else Pack.Card2,
    contentColor: Color = if (isTv) TvColors.Text else Pack.Text,
    borderColor: Color? = null
) {
    val shape = RoundedCornerShape(percent = 50)
    Box(
        modifier = modifier
            .clip(shape)
            .background(containerColor)
            .then(
                if (borderColor != null) {
                    Modifier.border(1.dp, borderColor, shape)
                } else {
                    Modifier
                }
            )
            .padding(
                horizontal = if (isTv) 10.dp else 8.dp,
                vertical = if (isTv) 4.dp else 3.dp
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = contentColor,
            fontSize = if (isTv) 12.sp else 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Shared section header with optional item count and optional
 * trailing action ("See all", etc.), matching typography and
 * D-pad focus behavior on TV and mobile.
 */
@Composable
fun XanymeSectionHeader(
    title: String,
    isTv: Boolean,
    modifier: Modifier = Modifier,
    count: Int? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    val primary = if (isTv) TvColors.Text else Pack.Text
    val secondary = if (isTv) TvColors.Secondary else Pack.Muted
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(DesignTokens.Space2),
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = title,
                color = primary,
                fontSize = if (isTv) 22.sp else 18.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (count != null && count > 0) {
                XanymeBadgePill(
                    label = count.toString(),
                    isTv = isTv,
                    contentColor = secondary
                )
            }
        }
        if (!actionLabel.isNullOrBlank() && onAction != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(DesignTokens.RadiusSmall))
                    .tvFocus(isTv, RoundedCornerShape(DesignTokens.RadiusSmall))
                    .clickable(onClick = onAction)
                    .padding(horizontal = DesignTokens.Space2, vertical = 4.dp)
            ) {
                Text(
                    text = actionLabel,
                    color = secondary,
                    fontSize = if (isTv) 14.sp else 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}
