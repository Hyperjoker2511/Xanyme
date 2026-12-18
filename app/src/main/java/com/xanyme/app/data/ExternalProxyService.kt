package com.xanyme.app.data

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.xanyme.app.MainActivity
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Foreground-service guard for the external-player
 * loopback proxy ([ExternalStreamProxy], row 191).
 *
 * The hole this closes: while VLC/MX plays in the
 * foreground, Xanyme is a backgrounded process holding
 * the ONLY copy of the stream (the proxy re-serves it on
 * 127.0.0.1 with the source's headers applied). On a
 * 2 GB TV box the low-memory killer reaps backgrounded
 * apps aggressively, so Xanyme could be killed
 * mid-episode and the other player's stream died with
 * it — a freeze/black screen in VLC with no error and
 * no way back. A foreground service raises the process
 * to foreground importance for exactly the handoff's
 * duration, which is the importance class LMK does not
 * reap while another app is playing.
 *
 * Scope, deliberately narrow:
 *  - Started ONLY for a proxied handoff, immediately
 *    before the other player is launched (the app is
 *    still foreground then, so the Android 12+
 *    background-start restriction does not apply). A
 *    direct handoff needs no guard: the other player
 *    fetches the stream itself and Xanyme's death
 *    cannot hurt playback.
 *  - Stopped on every road that stops the proxy:
 *    return from the other player, a blocked/failed
 *    launch, and player-screen dispose (all funnel
 *    through [ExternalPlayer.stopStreamProxy]).
 *  - It owns nothing. The proxy's lifecycle stays with
 *    [ExternalPlayer]; this service only holds process
 *    importance + the mandatory notification. If the
 *    user stops it from the Android 13+ task manager,
 *    the proxy keeps serving unguarded rather than
 *    cutting the episode — degraded, not dead.
 *  - START_NOT_STICKY: if the process is killed anyway,
 *    the proxy server object died with it, so a sticky
 *    restart would show a notification guarding
 *    nothing. Never resurrect.
 *
 * Failure posture: starting must never break the
 * handoff. [start] swallows every failure (FGS start
 * restrictions, OEM quirks) and the launch proceeds
 * unguarded, exactly as before this service existed.
 * Likewise [onStartCommand] promotes to foreground
 * first thing and falls back to the untyped call
 * before giving up, because a started FGS that never
 * calls startForeground() is itself a crash on
 * Android 12+.
 *
 * Notification: minimal and plain. No POST_NOTIFICATIONS
 * is declared or requested — on Android 13+ without it
 * the notification simply stays out of the shade (it
 * still shows in the task manager) while the service
 * runs at full foreground importance; on TV there is
 * no shade to speak of. The importance, not the
 * notification, is the point.
 */
class ExternalProxyService : Service() {

    override fun onCreate() {
        super.onCreate()
        // Channel first: startForeground() needs a valid
        // notification, and on API 26+ (our minSdk) that
        // means a channel must exist before it is built.
        val channel = NotificationChannel(
            CHANNEL_ID,
            "External player",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description =
                "Shown while an episode plays in another player"
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java)
            ?.createNotificationChannel(channel)
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {
        val notification = buildNotification()
        try {
            // Typed mediaPlayback (manifest declares the
            // same type; ServiceCompat no-ops the type
            // below API 29, so Android 11 TV and older
            // phones take the same road).
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
            )
        } catch (t: Throwable) {
            // Never let promotion failure crash the process
            // that is serving the stream. One untyped retry
            // (the manifest type still applies on API 34+),
            // then stand down: an unguarded proxy beats a
            // dead one.
            try {
                @Suppress("DEPRECATION")
                startForeground(NOTIFICATION_ID, notification)
            } catch (t2: Throwable) {
                stopSelf()
            }
        }
        // Readiness: promotion was attempted (success, or
        // the untyped fallback, or stand-down) — release
        // the launcher waiting briefly before opening the
        // other player, so the guard is really foreground
        // before Xanyme backgrounds behind VLC/MX.
        markReady()
        // Race guard: a launch that failed/cancelled at
        // once stops the proxy and this service, but the
        // start may be delivered after that stop. Promote
        // first (a started FGS that never promotes crashes
        // on Android 12+), then stand down if the proxy it
        // guards is already gone — never guard nothing.
        if (!ExternalStreamProxy.isRunning()) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        // Remove the notification; do NOT stop the proxy
        // here. The guard is not the owner (see class
        // doc): every real end-of-handoff road stops the
        // proxy through ExternalPlayer, and a user
        // stopping just this service should degrade to
        // unguarded serving, not cut the episode.
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(): Notification {
        // Tapping returns to Xanyme (the player screen is
        // still composed behind the other player).
        val tapIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or
                PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Playing in another player")
            .setContentText(
                "Xanyme is sending this episode to the other player."
            )
            .setContentIntent(tapIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "external_player"
        private const val NOTIFICATION_ID = 19101

        // Foreground-promotion readiness latch. start()
        // arms a fresh latch; onStartCommand releases it
        // after startForeground() was attempted. The
        // launcher awaits it briefly (bounded) instead of
        // fire-and-forget racing the other player's open
        // on a 2 GB box. A refused start releases it at
        // once — the handoff proceeds unguarded, as before.
        private val readyLatch =
            AtomicReference(CountDownLatch(0))

        private fun markReady() {
            readyLatch.get().countDown()
        }

        /** Wait (bounded) for promotion; true when ready.
         *  Call off the main thread. Timeout is not an
         *  error: the launch proceeds either way. */
        fun awaitReady(timeoutMs: Long): Boolean = try {
            readyLatch.get().await(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (t: Throwable) {
            false
        }

        /**
         * Start the guard. Best effort by contract: any
         * failure (Android 12+ FGS-start restriction if
         * the app somehow is not foreground, OEM refusal)
         * is swallowed and the caller launches the other
         * player unguarded, as before.
         */
        fun start(context: Context) {
            readyLatch.set(CountDownLatch(1))
            try {
                ContextCompat.startForegroundService(
                    context.applicationContext,
                    Intent(
                        context.applicationContext,
                        ExternalProxyService::class.java
                    )
                )
            } catch (t: Throwable) {
                // Unguarded handoff; never block playback.
                markReady()
            }
        }

        /** Stop the guard. Idempotent; safe when never started. */
        fun stop(context: Context) {
            // Release any waiter: a stopped guard must not
            // hold a launch for its full timeout.
            markReady()
            try {
                context.applicationContext.stopService(
                    Intent(
                        context.applicationContext,
                        ExternalProxyService::class.java
                    )
                )
            } catch (t: Throwable) {
                // Already gone is the desired state.
            }
        }
    }
}
