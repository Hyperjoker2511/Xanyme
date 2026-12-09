package com.xanyme.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import com.xanyme.app.ui.tv.TvColors
import com.xanyme.app.ui.tv.du
import com.xanyme.app.ui.tv.su
import com.xanyme.app.ui.tv.tvFloatFocus

/**
 * The in-page compact TV keyboard (1.15.0, spec C-B11): the TV
 * Search screen's default text entry, drawn inside the page —
 * never a system IME popup. QWERTY letter rows under a number
 * row (rows of at most 10 keys), key height 44u, gap 4u, plus a
 * bottom action row of Space / Delete / Done.
 *
 * The keyboard is a plain focus citizen: it never traps focus —
 * every key is an ordinary clickable, so D-pad travel leaves the
 * zone in any direction the caller's layout allows, and Back is
 * the caller's to handle (Search dismisses the zone on Back).
 *
 * [onChar] receives the typed character (letters lower-case;
 * the key faces read upper-case). [onDone] is the caller's
 * "finish" — Search collapses the keyboard zone on it.
 */
@Composable
fun TvKeyboard(
    onChar: (Char) -> Unit,
    onDelete: () -> Unit,
    onDone: () -> Unit,
    modifier: Modifier = Modifier
) {
    val rows = listOf(
        "1234567890",
        "QWERTYUIOP",
        "ASDFGHJKL",
        "ZXCVBNM"
    )
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(du(4f))
    ) {
        for (row in rows) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(du(4f))
            ) {
                for (ch in row) {
                    TvKey(
                        label = ch.toString(),
                        modifier = Modifier.weight(1f)
                    ) { onChar(if (ch.isLetter()) ch.lowercaseChar() else ch) }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(du(4f))
        ) {
            TvKey(label = "Space", modifier = Modifier.weight(3f)) { onChar(' ') }
            TvKey(label = "Delete", modifier = Modifier.weight(2f)) { onDelete() }
            TvKey(label = "Done", modifier = Modifier.weight(2f)) { onDone() }
        }
    }
}

@Composable
private fun TvKey(
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(du(8f))
    Box(
        modifier = modifier
            .height(du(44f))
            .clip(shape)
            .background(TvColors.Surface2)
            .tvFloatFocus(1.04f)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = TvColors.Text,
            fontSize = su(15f),
            fontWeight = FontWeight.SemiBold
        )
    }
}
