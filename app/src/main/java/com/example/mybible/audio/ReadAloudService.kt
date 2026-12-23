package com.example.mybible.audio

import com.example.mybible.edition.tr
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.example.mybible.MainActivity
import com.example.mybible.R
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Keeps a reading aloud going with the screen off or the app out of view: a notification (and the lock
 * screen's media controls, and a headset's buttons or earbuds' taps) to pause, play, go to the next or
 * previous verse (Verse Scroll's next or previous card) and stop, and with a sleep timer set, the time
 * it has left and Cancel timer. It runs while something is being read
 * and stops itself once nothing is. It also gives way to other sound: a call or another app's audio
 * pauses the reading (picking up after a short interruption), as do headphones coming out.
 */
class ReadAloudService : Service() {
    private val engine by lazy { ReadAloudHub.get(this) }
    private val scope = MainScope()
    private lateinit var media: MediaSession
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private val notifications by lazy { getSystemService(NotificationManager::class.java) }

    private var focus: AudioFocusRequest? = null

    // Keeps the phone from dozing off between verses with the screen off (the voice itself is another app's).
    private val awake by lazy {
        getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MyBible:ReadAloud")
            .apply { setReferenceCounted(false) }
    }

    // Played while reading so the headset's buttons come to this app (see Silence).
    private val silence = Silence()

    // Paused because another sound took over for a moment (a call, a navigation prompt): plays on after it.
    private var pausedForFocus = false
    private var listeningForNoisy = false

    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) engine.pause()
        }
    }

    private val focusChange = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_GAIN -> if (pausedForFocus) {
                pausedForFocus = false
                engine.resume()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK ->
                if (engine.state.value.status == ReadAloudState.Status.PLAYING) {
                    pausedForFocus = true
                    engine.pause()
                }
            AudioManager.AUDIOFOCUS_LOSS -> {
                pausedForFocus = false
                engine.pause()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel(this)
        media = MediaSession(this, "ReadAloud").apply {
            // Earbuds' taps arrive as these: most send "next" for a double tap and "previous" for a
            // triple; a wired headset's double press is taken as "next".
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() = engine.resume()
                override fun onPause() = engine.pause()
                override fun onStop() = engine.stop()
                override fun onSkipToNext() = engine.skipToNext()
                override fun onSkipToPrevious() = engine.skipToPrevious()
                override fun onCustomAction(action: String, extras: Bundle?) {
                    when (action) {
                        ACTION_STOP -> engine.stop()
                        ACTION_CANCEL_TIMER -> engine.cancelSleep()
                    }
                }
            })
            setSessionActivity(openApp())
            isActive = true
        }
        scope.launch { engine.state.collect { render(it) } }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Started to play (startForegroundService), it has to be in the foreground at once, even to stop.
        goForeground(engine.state.value)
        when (intent?.action) {
            ACTION_PLAY -> engine.resume()
            ACTION_PAUSE -> engine.pause()
            ACTION_STOP -> engine.stop()
            ACTION_NEXT -> engine.skipToNext()
            ACTION_PREVIOUS -> engine.skipToPrevious()
            ACTION_CANCEL_TIMER -> engine.cancelSleep()
        }
        render(engine.state.value)
        return START_NOT_STICKY
    }

    // The app swiped away from Recents: whatever is being read stops, in the Reader or Verse Scroll, and
    // its notification goes with the app. (The screen off, or another app in front, it plays on.) Taken
    // down here, not left to render: the reading's own teardown runs in the collector onDestroy cancels,
    // and a paused reading's notification is no longer the service's to take with it.
    override fun onTaskRemoved(rootIntent: Intent?) {
        engine.stop()
        stopForeground(STOP_FOREGROUND_REMOVE)
        notifications.cancel(NOTIFICATION_ID)
        stopSelf()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        scope.cancel()
        silence.stop()
        stayAwake(false)
        abandonFocus()
        listenForNoisy(false)
        media.release()
        super.onDestroy()
    }

    private fun render(state: ReadAloudState) {
        media.setPlaybackState(playbackState(state))
        media.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, titleOf(state))
                // Under the verse on the lock screen: the sleep timer, while one's set.
                .putString(MediaMetadata.METADATA_KEY_ARTIST, sleepNote(state)?.let { tr("Sleep timer: $it") } ?: getString(R.string.app_name))
                .putString(MediaMetadata.METADATA_KEY_ALBUM, tr(state.title))
                .build()
        )
        when (state.status) {
            ReadAloudState.Status.PLAYING -> {
                requestFocus()
                silence.play()
                listenForNoisy(true)
                stayAwake(true)
                goForeground(state)
            }
            ReadAloudState.Status.PAUSED -> {
                // The headset's buttons still come here (this app's sound played last), to play again.
                silence.stop()
                listenForNoisy(false)
                stayAwake(false)
                if (pausedForFocus) {
                    // Back in a moment: stays in the foreground.
                    goForeground(state)
                } else {
                    abandonFocus()
                    stopForeground(STOP_FOREGROUND_DETACH)
                    notifyQuietly(state)
                }
            }
            ReadAloudState.Status.IDLE -> {
                silence.stop()
                abandonFocus()
                listenForNoisy(false)
                stayAwake(false)
                stopForeground(STOP_FOREGROUND_REMOVE)
                notifications.cancel(NOTIFICATION_ID)
                stopSelf()
            }
        }
    }

    private fun goForeground(state: ReadAloudState) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIFICATION_ID, notification(state), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
            } else {
                startForeground(NOTIFICATION_ID, notification(state))
            }
        } catch (e: Exception) {
            // Not allowed from the background on newer Android (rare: resuming after another app's sound):
            // the reading goes on, just without the notification.
        }
    }

    private fun stayAwake(on: Boolean) {
        // Released after a few hours however it went, should anything keep it held.
        if (on) awake.acquire(WAKE_LIMIT_MS) else if (awake.isHeld) awake.release()
    }

    private fun notifyQuietly(state: ReadAloudState) {
        try {
            notifications.notify(NOTIFICATION_ID, notification(state))
        } catch (e: SecurityException) {
            // Notifications not allowed.
        }
    }

    private fun requestFocus() {
        val request = focus ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setWillPauseWhenDucked(true)
            .setOnAudioFocusChangeListener(focusChange)
            .build()
            .also { focus = it }
        pausedForFocus = false
        if (audio.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_FAILED) {
            // Something else has the sound (a phone call): no reading over it.
            engine.pause()
        }
    }

    private fun abandonFocus() {
        focus?.let { audio.abandonAudioFocusRequest(it) }
        focus = null
        pausedForFocus = false
    }

    private fun listenForNoisy(on: Boolean) {
        if (on == listeningForNoisy) return
        listeningForNoisy = on
        if (on) {
            ContextCompat.registerReceiver(
                this, noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), ContextCompat.RECEIVER_NOT_EXPORTED
            )
        } else {
            unregisterReceiver(noisy)
        }
    }

    // What the reading answers to: from a headset, the notification, and the lock screen's controls, which
    // on newer Android are drawn from these (Stop among them as an action of the app's own).
    private fun playbackState(state: ReadAloudState): PlaybackState = PlaybackState.Builder()
        .setActions(
            PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or
                PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS
        )
        .addCustomAction(PlaybackState.CustomAction.Builder(ACTION_STOP, tr("Stop"), R.drawable.ic_read_stop).build())
        .apply {
            if (state.sleep != null) addCustomAction(PlaybackState.CustomAction.Builder(ACTION_CANCEL_TIMER, tr("Cancel timer"), R.drawable.ic_read_timer_off).build())
        }
        .setState(
            when (state.status) {
                ReadAloudState.Status.PLAYING -> PlaybackState.STATE_PLAYING
                ReadAloudState.Status.PAUSED -> PlaybackState.STATE_PAUSED
                ReadAloudState.Status.IDLE -> PlaybackState.STATE_STOPPED
            },
            PlaybackState.PLAYBACK_POSITION_UNKNOWN,
            1f
        )
        .build()

    private fun titleOf(state: ReadAloudState): String = tr(state.verse?.label ?: state.title.ifEmpty { getString(R.string.app_name) })

    // The sleep timer, in a few words, while one's set: "23 min left", "at the end of John 3".
    private fun sleepNote(state: ReadAloudState): String? {
        val sleep = state.sleep ?: return null
        return if (sleep.atChapterEnd) tr("at the end of ${state.title}") else tr("${sleep.minutesLeft ?: sleep.minutes} min left")
    }

    private fun notification(state: ReadAloudState): Notification {
        val playing = state.status != ReadAloudState.Status.PAUSED
        val toggle = Notification.Action.Builder(
            Icon.createWithResource(this, if (playing) R.drawable.ic_read_pause else R.drawable.ic_read_play),
            tr(if (playing) "Pause" else "Play"),
            command(if (playing) ACTION_PAUSE else ACTION_PLAY)
        ).build()
        val stop = Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_read_stop), tr("Stop"), command(ACTION_STOP)).build()
        val previous = Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_read_previous), tr("Previous"), command(ACTION_PREVIOUS)).build()
        val next = Notification.Action.Builder(Icon.createWithResource(this, R.drawable.ic_read_next), tr("Next"), command(ACTION_NEXT)).build()
        val reading = when {
            !playing -> tr("Paused")
            state.recording -> if (state.telugu) tr("Playing the Telugu recording") else "Playing the English recording"
            state.telugu -> tr("Reading aloud in Telugu")
            else -> "Reading aloud in English"
        }
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(titleOf(state))
            .setContentText(sleepNote(state)?.let { "$reading \u00b7 ${tr("Sleep timer: $it")}" } ?: reading)
            .setSubText(state.title.takeIf { it.isNotEmpty() }?.let(::tr))
            .setContentIntent(openApp())
            // Swiping a paused one away stops the reading.
            .setDeleteIntent(command(ACTION_STOP))
            .setOngoing(playing)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(previous)
            .addAction(toggle)
            .addAction(next)
            .addAction(stop)
            .apply {
                if (state.sleep != null) {
                    addAction(Notification.Action.Builder(Icon.createWithResource(this@ReadAloudService, R.drawable.ic_read_timer_off), tr("Cancel timer"), command(ACTION_CANCEL_TIMER)).build())
                }
            }
            .setStyle(Notification.MediaStyle().setMediaSession(media.sessionToken).setShowActionsInCompactView(0, 1, 2))
            .build()
    }

    private fun command(action: String): PendingIntent = PendingIntent.getService(
        this,
        action.hashCode(),
        Intent(this, ReadAloudService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    // Back to the app as it was left (not a widget's way in, which would clear its detours).
    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java)
            .putExtra(EXTRA_FROM_READ_ALOUD, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    companion object {
        /** On the intent that opens the app from the notification: open it as it was, nothing more. */
        const val EXTRA_FROM_READ_ALOUD = "from_read_aloud"

        private const val CHANNEL_ID = "read_aloud"
        private const val NOTIFICATION_ID = 3110
        private const val WAKE_LIMIT_MS = 3 * 60 * 60 * 1000L
        private const val ACTION_PLAY = "com.example.mybible.audio.PLAY"
        private const val ACTION_PAUSE = "com.example.mybible.audio.PAUSE"
        private const val ACTION_STOP = "com.example.mybible.audio.STOP"
        private const val ACTION_NEXT = "com.example.mybible.audio.NEXT"
        private const val ACTION_PREVIOUS = "com.example.mybible.audio.PREVIOUS"
        private const val ACTION_CANCEL_TIMER = "com.example.mybible.audio.CANCEL_TIMER"

        /** Something started playing: show the notification and keep the reading going. */
        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, ReadAloudService::class.java))
            } catch (e: Exception) {
                // Not allowed from the background on newer Android: the reading goes on without it.
            }
        }

        private fun ensureChannel(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, tr("Reading aloud"), NotificationManager.IMPORTANCE_LOW).apply {
                    description = tr("Pause, play or stop a reading aloud while the screen is off")
                    setShowBadge(false)
                }
            )
        }
    }
}
