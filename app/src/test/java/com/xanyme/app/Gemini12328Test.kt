package com.xanyme.app

import com.xanyme.app.ui.screens.PlaybackWatchdogState
import com.xanyme.app.ui.screens.WatchdogAction
import com.xanyme.app.ui.screens.heightFromWidth
import com.xanyme.app.ui.screens.volumePercent
import org.junit.Assert.assertEquals
import org.junit.Test

class Gemini12328Test {
    @Test fun watchdogResolveDeadline() {
        val st = PlaybackWatchdogState().onResolveStart(0L, true)
        assertEquals(WatchdogAction.NONE,
            st.evaluate(17_000L, true, true, 0L, false, false).second)
        assertEquals(WatchdogAction.CANCEL_RESOLVE_AND_FAILOVER,
            st.evaluate(18_000L, true, true, 0L, false, false).second)
    }
    @Test fun watchdogDeferDoesNotConsume() {
        val st = PlaybackWatchdogState().onResolveStart(0L, true)
        assertEquals(WatchdogAction.NONE,
            st.evaluate(99_000L, true, true, 0L, false, true).second)
        assertEquals(WatchdogAction.CANCEL_RESOLVE_AND_FAILOVER,
            st.evaluate(99_000L, true, true, 0L, false, false).second)
    }
    @Test fun watchdogBlackPictureDecoderThenFailover() {
        var st = PlaybackWatchdogState().onPrepare(0L, "a")
        st = st.evaluate(5_000L, true, false, 4_000L, false, false).first
        val (st2, act) = st.evaluate(10_500L, true, false, 9_000L, false, false)
        assertEquals(WatchdogAction.TRY_DECODER_FALLBACK_KEEP_CLOCK, act)
        assertEquals(WatchdogAction.FAILOVER_NEXT_SERVER,
            st2.evaluate(15_500L, true, false, 14_000L, false, false).second)
    }
    @Test fun watchdogSameLinkPreservesClock() {
        val st = PlaybackWatchdogState().onPrepare(0L, "a")
        assertEquals(0L, st.onPrepare(8_000L, "a").phaseStartedAtMs)
    }
    @Test fun widthHeights() {
        assertEquals(2160, heightFromWidth(3840))
        assertEquals(1080, heightFromWidth(1920))
        assertEquals(720, heightFromWidth(1280))
        assertEquals(480, heightFromWidth(854))
        assertEquals(360, heightFromWidth(640))
        assertEquals(0, heightFromWidth(1000))
    }
    @Test fun volumePercentStaleBoost() {
        assertEquals(50, volumePercent(0.5f, 600))
        assertEquals(100, volumePercent(1f, 0))
    }
}
