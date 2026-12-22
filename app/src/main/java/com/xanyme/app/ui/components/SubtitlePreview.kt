package com.xanyme.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.xanyme.app.ui.theme.AppearanceStore

/**
 * The subtitle style preview (Patch D), shared by
 * Settings phone, Settings TV and the player panel so
 * every preview renders the SAME preset the real cue
 * wears: bold in the viewer's chosen colour, with
 * Hard's black outline and no box, Boxed's dark box
 * (the exact alpha the cue reads from
 * [AppearanceStore.subtitlePresetBgAlpha]) and no
 * outline, or Shadow's drop shadow and no box. The
 * old previews promised Bold while the real cue was
 * regular weight over a soft box — that lie is what
 * this component exists to prevent: one preset value
 * in, the cue's own look out.
 */
@Composable
fun SubtitlePreviewText(
    text: String,
    preset: Int,
    color: Color,
    fontSize: TextUnit,
    modifier: Modifier = Modifier
) {
    when (preset) {
        AppearanceStore.SUBTITLE_PRESET_BOXED -> Text(
            text,
            color = color,
            fontSize = fontSize,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 2,
            modifier = modifier
                .clip(RoundedCornerShape(4.dp))
                .background(
                    Color.Black.copy(
                        alpha = AppearanceStore
                            .subtitlePresetBgAlpha(preset) / 255f
                    )
                )
                .padding(horizontal = 10.dp, vertical = 4.dp)
        )
        AppearanceStore.SUBTITLE_PRESET_SHADOW -> {
            val density = LocalDensity.current
            val offsetPx = with(density) {
                (fontSize.value * 0.07f).dp.toPx()
            }
            Text(
                text,
                fontSize = fontSize,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                maxLines = 2,
                style = TextStyle(
                    color = color,
                    shadow = Shadow(
                        color = Color.Black,
                        offset = Offset(offsetPx, offsetPx * 1.4f),
                        blurRadius = offsetPx * 1.6f
                    )
                ),
                modifier = modifier
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
        else -> {
            // Hard (and any unknown value, matching the
            // player's own fallback): black outline drawn
            // as a stroked copy under the bold fill, no box.
            val density = LocalDensity.current
            val strokePx = with(density) {
                (fontSize.value * 0.16f).dp.toPx()
            }
            Box(
                modifier = modifier
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text,
                    fontSize = fontSize,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    style = TextStyle(
                        color = Color.Black,
                        drawStyle = Stroke(
                            width = strokePx,
                            join = StrokeJoin.Round
                        )
                    )
                )
                Text(
                    text,
                    color = color,
                    fontSize = fontSize,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    maxLines = 2
                )
            }
        }
    }
}
