package com.xanyme.app.ui.tv

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight

/**
 * The Downloads door for 1.15.0 (spec correction C-B6): the
 * Downloads FEATURE is the next update; this route is one
 * composed placeholder page in frame metrics — the title, one
 * plain line, nothing else. No fake rows, no dead controls.
 *
 * The page itself is focusable and takes focus on entry, so
 * the D-pad never lands on a dead screen and Back (handled by
 * the TV shell: non-Home tab → Home) always has somewhere to
 * be pressed from.
 */
@Composable
fun DownloadsPlaceholderScreen() {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focusRequester.requestFocus() } }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .focusRequester(focusRequester)
            .focusable()
    ) {
        Text(
            text = "Downloads",
            color = TvColors.Text,
            fontSize = su(22f),
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(du(12f)))
        Text(
            text = "Downloads arrive in the next update.",
            color = TvColors.Secondary,
            fontSize = su(15f)
        )
    }
}
