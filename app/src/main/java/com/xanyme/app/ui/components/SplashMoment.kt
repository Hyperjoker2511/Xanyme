package com.xanyme.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xanyme.app.R
import com.xanyme.app.ui.theme.BackgroundDark

/**
 * The cold-launch branded moment (1.7.0, owner-adopted from
 * Zangetsu's praised opening): the sharp-cut X mark over the
 * "XANYME" wordmark, on the app background, fading and settling
 * in over the Patch D hero token (320 ms On,
 * 80 ms Reduced fade, skipped in Off).
 *
 * It is an OVERLAY on the first composition, never a gate in
 * front of it: MainActivity composes the whole app underneath
 * from the first frame, so Home is loading (and usable) while
 * the moment plays — nothing ready is ever held hostage behind
 * a timer. The moment ends when its animation completes, or the
 * instant any remote key is pressed (MainActivity's
 * dispatchKeyEvent routes the press to [SplashGate.keyDismiss]),
 * whichever comes first.
 *
 * The mark is the production-v2 launcher foreground art
 * (white-on-transparent), tinted with the theme's primary — the
 * viewer's chosen accent from AccentStore, white by default
 * (owner ruling, 2026-12-02) — so the moment follows the same
 * accent as every other surface instead of a hard-coded colour.
 *
 * Allocation-light by design (it runs on a 2 GB TV box): one
 * image, one text, one Animatable driving two derived floats.
 */
object SplashGate {

    /**
     * True once the moment has played in THIS process. A plain
     * var, not snapshot state: it is read once at first
     * composition and written on dismissal, both on the main
     * thread. A configuration change recreates the activity in
     * the same process and must NOT replay the moment
     * mid-session; a genuine process death resets it, which is
     * a cold launch again — exactly when it should play. No
     * persistence: it plays on every cold launch.
     */
    var played: Boolean = false

    /**
     * The live dismissal hook, registered by [SplashOverlay]
     * while the moment is on screen and cleared as it leaves
     * composition. MainActivity.dispatchKeyEvent invokes it on
     * any key press — intercepted at the activity because TV key
     * events go to whichever view holds focus, and the moment
     * must dismiss regardless of who won the focus race.
     */
    var keyDismiss: (() -> Unit)? = null
}

@Composable
fun SplashOverlay() {
    // Already played in this process (activity recreated by a
    // configuration change or a restore): stay out of the way.
    if (SplashGate.played) return
    // Patch D: Off never covers the app at all.
    if (com.xanyme.app.ui.theme.XMotion.isOff) return

    var dismissed by remember { mutableStateOf(false) }

    // Keyed on [dismissed]: while the moment is up, the key
    // hook is live; the moment it dismisses, the effect restarts
    // and unhooks — SplashOverlay itself stays composed at the
    // root for the activity's whole life, so unhooking must not
    // wait for this composable to leave composition.
    DisposableEffect(dismissed) {
        SplashGate.keyDismiss = if (dismissed) null else ({ dismissed = true })
        onDispose {
            // Leaving composition for any reason also ends the
            // moment for this process and unhooks the key skip.
            SplashGate.keyDismiss = null
            SplashGate.played = true
        }
    }

    if (!dismissed) {
        SplashMoment(onFinished = { dismissed = true })
    }
}

@Composable
private fun SplashMoment(onFinished: () -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            // Patch D token cap: 320 ms On, 80 ms Reduced
            // fade; Off returned above. Key/tap dismiss
            // unchanged, input never waits.
            animationSpec = com.xanyme.app.ui.theme.XMotion
                .enter(com.xanyme.app.ui.theme.MotionPolicy.HERO_MS)
        )
        onFinished()
    }
    val p = progress.value
    // The mark leads: faded in by 70% of the run while it scales
    // 0.92 → 1.0. The wordmark follows over the back half.
    val markAlpha = (p / 0.7f).coerceIn(0f, 1f)
    // Scale travel is On-only; Reduced is fade-only.
    val markScale = if (com.xanyme.app.ui.theme.XMotion.isOn) {
        0.92f + 0.08f * p
    } else {
        1f
    }
    val wordAlpha = if (com.xanyme.app.ui.theme.XMotion.isOn) {
        ((p - 0.35f) / 0.65f).coerceIn(0f, 1f)
    } else {
        p.coerceIn(0f, 1f)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundDark),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painter = painterResource(R.drawable.splash_mark),
                contentDescription = null,
                colorFilter = ColorFilter.tint(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .size(168.dp)
                    .graphicsLayer {
                        alpha = markAlpha
                        scaleX = markScale
                        scaleY = markScale
                    }
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "XANYME",
                color = MaterialTheme.colorScheme.onBackground,
                style = MaterialTheme.typography.headlineLarge.copy(letterSpacing = 6.sp),
                modifier = Modifier.graphicsLayer { alpha = wordAlpha }
            )
        }
    }
}
