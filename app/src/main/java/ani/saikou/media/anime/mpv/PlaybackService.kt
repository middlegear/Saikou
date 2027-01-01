package ani.saikou.media.anime.mpv

import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.util.Log
import android.view.KeyEvent
import androidx.core.content.IntentCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class PlaybackService : Service() {

    private val TAG = "mpv"

    inner class LocalBinder : Binder() {
        val service get() = this@PlaybackService
    }
    private val binder = LocalBinder()

    lateinit var player: MpvVideoPlayer
        private set

    private lateinit var mediaSession: MediaSessionCompat
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val audioManager: AudioManager by lazy {
        getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }

    private var focusRequest: AudioFocusRequest? = null
    private var hasAudioFocus = false

    private var windowFocused = true
    private var transientLoss = false
    private var pausedByFocus = false
    private var pendingPause: Job? = null
    private var pendingResume: Job? = null
    private val duckedMpvVolume = 35
    private val normalMpvVolume = 100

    fun cancelFocusResume() {
        pausedByFocus = false
        pendingResume?.cancel()
        pendingResume = null
    }

    private fun resetFocusChanges() {
        cancelFocusResume()
        pendingPause?.cancel()
        pendingPause = null
        transientLoss = false
    }

    fun setWindowFocused(focused: Boolean) {
        if (windowFocused == focused) return
        windowFocused = focused
        reconcileFocus()
    }

    // Window and audio callbacks can arrive in either order while Android reroutes audio.
    private fun reconcileFocus() {
        if (!mediaSession.isActive) return
        if (transientLoss || !windowFocused) {
            pendingResume?.cancel()
            pendingResume = null
            if (pendingPause?.isActive == true || pausedByFocus) return
            pendingPause = serviceScope.launch {
                delay(250)
                if (!player.playbackRequested || !mediaSession.isActive) return@launch
                pausedByFocus = true
                player.pause()
                publishState(PlaybackStateCompat.STATE_PAUSED)
            }
        } else {
            pendingPause?.cancel()
            pendingPause = null
            if (!pausedByFocus || pendingResume?.isActive == true) return
            pendingResume = serviceScope.launch {
                delay(450)
                if (pausedByFocus && hasAudioFocus && mediaSession.isActive && windowFocused && !transientLoss) {
                    pausedByFocus = false
                    player.play()
                }
            }
        }
    }

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { change ->
        if (!mediaSession.isActive) return@OnAudioFocusChangeListener
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                resetFocusChanges()
                hasAudioFocus = false
                player.setVolume(normalMpvVolume)
                player.pause()
                publishState(PlaybackStateCompat.STATE_PAUSED)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                transientLoss = true
                reconcileFocus()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                player.setVolume(duckedMpvVolume)
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                transientLoss = false
                hasAudioFocus = true
                player.setVolume(normalMpvVolume)
                reconcileFocus()
            }
        }
    }

    fun getMaxVolumeStep(): Int = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)

    fun getCurrentVolumeStep(): Int = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)

    fun setVolumeStep(step: Int) {
        val target = step.coerceIn(0, getMaxVolumeStep())
        try {
            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        } catch (e: SecurityException) {
            Log.e(TAG, "Failed to set system volume: ${e.message}")
        }
    }

    private fun requestAudioFocus(): Boolean {
        if (hasAudioFocus) return true

        val granted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                .build()

            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attributes)
                .setOnAudioFocusChangeListener(audioFocusListener)
                .setWillPauseWhenDucked(false)
                .build()

            focusRequest = request
            audioManager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            audioManager.requestAudioFocus(
                audioFocusListener,
                AudioManager.STREAM_MUSIC,
                AudioManager.AUDIOFOCUS_GAIN
            ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }

        hasAudioFocus = granted
        Log.d(TAG, "requestAudioFocus() -> granted=$granted")
        return granted
    }

    private fun abandonAudioFocus() {
        resetFocusChanges()
        if (!hasAudioFocus && focusRequest == null) return
        focusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
        hasAudioFocus = false
        focusRequest = null
        if (::player.isInitialized) player.setVolume(normalMpvVolume)
    }

    private val becomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                Log.d(TAG, "ACTION_AUDIO_BECOMING_NOISY ")
                resetFocusChanges()
                player.pause()
                publishState(PlaybackStateCompat.STATE_PAUSED)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()

        player = MpvVideoPlayer(this)
        player.init(Unit)
        player.setVolume(normalMpvVolume)

        mediaSession = MediaSessionCompat(this, "SaikouSession").apply {
            setCallback(sessionCallback)
        }

        registerReceiver(becomingNoisyReceiver, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))

        serviceScope.launch {
            player.isPlaying.collect { playing ->
                if (playing && !hasAudioFocus) {
                    val granted = requestAudioFocus()
                    if (!granted) {
                        Log.w(TAG, "Audio focus request denied ")
                        player.pause()
                        publishState(PlaybackStateCompat.STATE_PAUSED)
                    }
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    private val sessionCallback = object : MediaSessionCompat.Callback() {
        private var lastToggleDown = Long.MIN_VALUE

        override fun onMediaButtonEvent(mediaButtonEvent: Intent): Boolean {
            val key = IntentCompat.getParcelableExtra(mediaButtonEvent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
            if (key != null && key.action == KeyEvent.ACTION_DOWN &&
                (key.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || key.keyCode == KeyEvent.KEYCODE_HEADSETHOOK)
            ) {
                if (key.repeatCount > 0 || key.downTime == lastToggleDown) return true
                lastToggleDown = key.downTime
            }
            return super.onMediaButtonEvent(mediaButtonEvent)
        }

        override fun onPlay() {
            if (!mediaSession.isActive) {
                Log.d(TAG, "Ignoring onPlay: session inactive")
                return
            }
            if (transientLoss || !windowFocused || player.playbackRequested) return
            cancelFocusResume()
            player.play()
            publishState(PlaybackStateCompat.STATE_PLAYING)
            onRemoteControl?.invoke()
        }

        override fun onPause() {
            if (!mediaSession.isActive) {
                Log.d(TAG, "Ignoring onPause: session inactive")
                return
            }
            cancelFocusResume()
            if (!player.playbackRequested) return
            player.pause(showPausedScreen = true)
            publishState(PlaybackStateCompat.STATE_PAUSED)
            onRemoteControl?.invoke()
        }

        override fun onSeekTo(pos: Long) {
            if (!mediaSession.isActive) return
            player.seekTo(pos)
            onRemoteControl?.invoke()
        }

        override fun onSkipToNext() {
            if (!mediaSession.isActive) return
            onNext?.invoke()
            onRemoteControl?.invoke()
        }

        override fun onSkipToPrevious() {
            if (!mediaSession.isActive) return
            onPrev?.invoke()
            onRemoteControl?.invoke()
        }
    }

    var onNext: (() -> Unit)? = null
    var onPrev: (() -> Unit)? = null
    var onRemoteControl: (() -> Unit)? = null

    fun setSessionActive(active: Boolean) {
        mediaSession.isActive = active
        if (!active) {
            abandonAudioFocus()
        }
    }

    fun publishState(state: Int) {
        mediaSession.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setActions(
                    PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or
                            PlaybackStateCompat.ACTION_PLAY_PAUSE or PlaybackStateCompat.ACTION_SEEK_TO or
                            PlaybackStateCompat.ACTION_SKIP_TO_NEXT or PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS
                )
                .setState(state, player.currentPosition.value, player.playbackSpeed.value)
                .build()
        )
    }

    fun updateMetadata(title: String, subtitle: String, durationMs: Long) {
        mediaSession.setMetadata(
            MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, title)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, subtitle)
                .putLong(MediaMetadataCompat.METADATA_KEY_DURATION, durationMs)
                .build()
        )
    }

    fun teardown() {
        onNext = null
        onPrev = null
        onRemoteControl = null
        abandonAudioFocus()
        mediaSession.isActive = false
        mediaSession.release()
        player.release()
        stopSelf()
    }

    override fun onDestroy() {
        serviceScope.cancel()
        try {
            unregisterReceiver(becomingNoisyReceiver)
        } catch (e: IllegalArgumentException) {
            // already unregistered
        }

        abandonAudioFocus()
        if (::mediaSession.isInitialized) mediaSession.release()
        if (::player.isInitialized) player.release()
        super.onDestroy()
    }
}
