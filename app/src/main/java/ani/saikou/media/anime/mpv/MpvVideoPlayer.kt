package ani.saikou.media.anime.mpv

import android.content.Context
import android.graphics.Bitmap
import android.view.PixelCopy
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.util.Log
import android.view.SurfaceHolder
import ani.saikou.R
import ani.saikou.media.anime.mpv.preferences.MpvPreferences
import ani.saikou.media.anime.mpv.preferences.TrackPreference
import `is`.xyz.mpv.BaseMPVView
import `is`.xyz.mpv.MPV
import `is`.xyz.mpv.MPVNode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

class MpvVideoPlayer(
    context: Context,
    attrs: AttributeSet? = null
) : BaseMPVView(context, attrs) {

    private val TAG = "mpv"

    private val mainHandler = Handler(Looper.getMainLooper())

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _showPausedScreen = MutableStateFlow(false)
    val showPausedScreen : StateFlow<Boolean> = _showPausedScreen .asStateFlow()

    private val _currentPosition = MutableStateFlow(0L)
    val currentPosition: StateFlow<Long> = _currentPosition.asStateFlow()

    private val _duration = MutableStateFlow(0L)
    val duration: StateFlow<Long> = _duration.asStateFlow()

    private val _playbackState = MutableStateFlow(PlaybackState.IDLE)
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    private val _bufferingProgress = MutableStateFlow(0f)
    val bufferingProgress: StateFlow<Float> = _bufferingProgress.asStateFlow()

    private val _mediaLoaded = MutableStateFlow(false)
    val mediaLoaded: StateFlow<Boolean> = _mediaLoaded.asStateFlow()
    private val _recoveryFrame = MutableStateFlow<Bitmap?>(null)
    val recoveryFrame = _recoveryFrame.asStateFlow()

    private val _audioTracks = MutableStateFlow<List<AudioTrack>>(emptyList())
    val audioTracks: StateFlow<List<AudioTrack>> = _audioTracks.asStateFlow()
    private val defaultAudioTrack = AudioTrack(id = 0, name = "Default Audio", language = "")
    private val _currentAudioTrack = MutableStateFlow(defaultAudioTrack)
    val currentAudioTrack: StateFlow<AudioTrack> = _currentAudioTrack.asStateFlow()

    private val _subtitleTracks = MutableStateFlow<List<SubtitleTrack>>(emptyList())
    val subtitleTracks: StateFlow<List<SubtitleTrack>> = _subtitleTracks.asStateFlow()
    private val defaultSubtitleTrack = SubtitleTrack(id = -1, name = "None/Off", language = "")
    private val _currentSubtitleTrack = MutableStateFlow(defaultSubtitleTrack)
    val currentSubtitleTrack: StateFlow<SubtitleTrack> = _currentSubtitleTrack.asStateFlow()

    private val _videoTracks = MutableStateFlow<List<VideoTrack>>(emptyList())
    val videoTracks: StateFlow<List<VideoTrack>> = _videoTracks.asStateFlow()
    private val defaultVideoTrack = VideoTrack(id = 0, name = "Default Video", codec = null, resolution = null)
    private val _currentVideoTrack = MutableStateFlow(defaultVideoTrack)
    val currentVideoTrack: StateFlow<VideoTrack> = _currentVideoTrack.asStateFlow()

    private val _chapters = MutableStateFlow<List<Chapter>>(emptyList())
    val chapters: StateFlow<List<Chapter>> = _chapters.asStateFlow()

    private val _currentChapter = MutableStateFlow<Chapter?>(null)
    val currentChapter: StateFlow<Chapter?> = _currentChapter.asStateFlow()


    private val _volume = MutableStateFlow(100)
    val volume: StateFlow<Int> = _volume.asStateFlow()

    private val _audioChannel = MutableStateFlow(AudioChannels.Auto)
    val audioChannel: StateFlow<AudioChannels> = _audioChannel.asStateFlow()

    private val _videoScaleMode = MutableStateFlow(VideoScaleMode.FIT)
    val videoScaleMode: StateFlow<VideoScaleMode> = _videoScaleMode.asStateFlow()

    private val _currentDecoder = MutableStateFlow(Decoder.Auto)
    val currentDecoder: StateFlow<Decoder> = _currentDecoder.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _bufferCacheDuration = MutableStateFlow(0L)
    val bufferCacheDuration: StateFlow<Long> = _bufferCacheDuration.asStateFlow()

    private val _playerReady = MutableStateFlow(false)
    val playerReady: StateFlow<Boolean> = _playerReady.asStateFlow()

    val isReady: Boolean
        get() = _playerReady.value

    private fun updatePlayerReady() {
        _playerReady.value = isInitialized && surfaceReady
    }

    var isInitialized: Boolean = false
        private set(value) {
            field = value
            updatePlayerReady()
        }

    var surfaceReady: Boolean = false
        private set(value) {
            field = value
            updatePlayerReady()
        }

    val isShutdownInFlight: Boolean
        get() = isShutdown.get()

    @Volatile private var isFileLoaded = false
    @Volatile private var preparingPlayback = false
    @Volatile private var playWhenReady = false
    val playbackRequested: Boolean get() = playWhenReady
    private val startupTimeout = Runnable { finishStartup() }
    private var initialBufferingDone = false
    @Volatile private var pendingMediaState: PendingMediaState? = null
    @Volatile private var currentMediaState: PendingMediaState? = null
    @Volatile private var recovery: StreamRecovery? = null
    @Volatile private var interrupted = false
    @Volatile private var manualRetry = false

    private val checkStream = object : Runnable {
        override fun run() {
            val request = currentMediaState ?: return
            val monitor = recovery ?: return
            if (surfaceReady && playWhenReady && !wasBackgrounded && !isShutdown.get() &&
                _playbackState.value != PlaybackState.ENDED
            ) {
                val action = monitor.check(
                    SystemClock.elapsedRealtime(), _currentPosition.value, _bufferCacheDuration.value,
                    preparingPlayback || pendingMediaState != null, interrupted
                ) {
                    val network = context.getSystemService(ConnectivityManager::class.java)
                    network?.getNetworkCapabilities(network.activeNetwork)
                        ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
                }
                if (request !== currentMediaState || monitor !== recovery) return
                when (action) {
                    StreamRecovery.Action.WAIT -> Unit
                    StreamRecovery.Action.OFFLINE -> {
                        _playbackState.value = PlaybackState.BUFFERING
                        _isPlaying.value = false
                    }
                    StreamRecovery.Action.RELOAD -> reopenStream(request, monitor)
                    StreamRecovery.Action.MANUAL -> {
                        manualRetry = true
                        _playbackState.value = PlaybackState.RETRY
                        _isPlaying.value = false
                        return
                    }
                }
            } else {
                monitor.suspendChecks(SystemClock.elapsedRealtime())
            }
            if (monitor === recovery && surfaceReady && playWhenReady) mainHandler.postDelayed(this, 2_000L)
        }
    }

    private fun scheduleStreamCheck() {
        val monitor = recovery ?: return
        mainHandler.removeCallbacks(checkStream)
        if (surfaceReady && playWhenReady) {
            monitor.suspendChecks(SystemClock.elapsedRealtime())
            mainHandler.postDelayed(checkStream, 2_000L)
        }
    }

    private fun clearRecovery() {
        _recoveryFrame.value = null
        recovery = null
        interrupted = false
        manualRetry = false
        mainHandler.removeCallbacks(checkStream)
    }

    private fun reopenStream(request: PendingMediaState, monitor: StreamRecovery) {
        val position = if (pendingMediaState != null || preparingPlayback) monitor.resumeMs
            else _currentPosition.value
        val retry = request.copy(startPositionMs = position)
        val restarting = _mediaLoaded.value
        val resume = Runnable {
            if (request !== currentMediaState || monitor !== recovery || !surfaceReady ||
                !playWhenReady || isShutdown.get()) return@Runnable
            // MPV may have resumed on its own while the frame was being copied.
            if (!interrupted && _currentPosition.value != position && isFileLoaded && !preparingPlayback) {
                _recoveryFrame.value = null
                return@Runnable
            }
            replaceStream(retry)
        }
        if (restarting && _recoveryFrame.value == null) {
            val surface = currentSurfaceHolder?.surface
            if (surface != null && surface.isValid && width > 0 && height > 0) {
                // Copy only the video surface, without controls. Bound memory on high-DPI displays.
                val scale = minOf(1f, 1280f / maxOf(width, height))
                val frame = Bitmap.createBitmap((width * scale).toInt().coerceAtLeast(1),
                    (height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                try {
                    PixelCopy.request(surface, frame, { result ->
                        if (request !== currentMediaState || monitor !== recovery) return@request
                        if (result == PixelCopy.SUCCESS && surfaceReady && playWhenReady) {
                            _recoveryFrame.value = frame
                            // Allow Compose to draw the overlay before loadfile clears the surface.
                            postOnAnimation { postOnAnimation(resume) }
                        } else resume.run()
                    }, mainHandler)
                    return
                } catch (_: IllegalArgumentException) {
                    // The surface can be detached between the validity check and PixelCopy.
                }
            }
        }
        resume.run()
    }

    private fun replaceStream(retry: PendingMediaState) {
        val position = retry.startPositionMs
        Log.d(TAG, "Reopening interrupted stream at ${position}ms")
        cancelStartup()
        interrupted = false
        manualRetry = false
        pendingMediaState = retry
        currentMediaState = retry
        loadMediaInternal(retry, recovering = _mediaLoaded.value)
    }

    private fun streamInterrupted(): Boolean {
        if (recovery == null || !isFileLoaded || pendingMediaState != null) return false
        if (!StreamRecovery.prematureEnd(_currentPosition.value, _duration.value)) return false
        interrupted = true
        _isPlaying.value = false
        _playbackState.value = PlaybackState.BUFFERING
        return true
    }

    private val isShutdown = AtomicBoolean(false)
    private var currentSurfaceHolder: SurfaceHolder? = null

    private val targetBufferSeconds = 5.0

    private var wasBackgrounded = false
    private var lastGoodPositionMs = 0L
    private val refreshTracksRunnable = Runnable { refreshTracks() }

    @Volatile
    private var suppressPausedScreen = false

    private var editionMode = false

    private val player: MPV?
        get() = mpv

    private fun copyFontsForMpv(): String {
        val fontsDir = File(context.filesDir, "mpv_fonts")
        fontsDir.mkdirs()

        val assetFonts = context.assets.list("fonts") ?: emptyArray()
        // Retire bundled fonts copied by earlier versions from mpv's private cache.
        if (assetFonts.isNotEmpty()) {
            fontsDir.listFiles()?.forEach { file ->
                if (file.isFile && file.extension == "ttf" && file.name !in assetFonts) file.delete()
            }
        }
        for (filename in assetFonts) {
            val outFile = File(fontsDir, filename)
            if (!outFile.exists() || outFile.length() == 0L) {
                context.assets.open("fonts/$filename").use { input ->
                    outFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            }
        }

        return fontsDir.absolutePath
    }

    private fun configureSubtitleFonts(configDir: String, fontsDir: String) {
        // libass needs a font provider to find glyphs missing from the selected face.
        val config = File(configDir, "fonts.conf")
        val cache = File(context.cacheDir, "fontconfig")
        val xml = """
            <fontconfig>
                <dir>${android.text.TextUtils.htmlEncode(fontsDir)}</dir>
                <dir>/system/fonts</dir>
                <dir>/product/fonts</dir>
                <cachedir>${android.text.TextUtils.htmlEncode(cache.absolutePath)}</cachedir>
            </fontconfig>
        """.trimIndent()
        try {
            cache.mkdirs()
            if (!config.exists() || config.readText() != xml) config.writeText(xml)
            android.system.Os.setenv("FONTCONFIG_FILE", config.absolutePath, true)
        } catch (e: java.io.IOException) {
            Log.w(TAG, "Could not write subtitle font configuration", e)
        } catch (e: android.system.ErrnoException) {
            Log.w(TAG, "Could not configure subtitle font fallback", e)
        }
    }

    private fun copyCaBundle(): String? {
        return try {
            val out = File(context.filesDir, "mpv_config/cacert.pem")
            out.parentFile?.mkdirs()
            context.assets.open("cacert.pem").use { input ->
                out.outputStream().use { output -> input.copyTo(output) }
            }

            out.absolutePath
        } catch (e: Exception) {
            null
        }
    }

    fun init(surfaceHolder: Any) {
        if (isInitialized && !isShutdown.get()) {
            Log.w(TAG, "Player already initialized")
            return
        }
        Log.d(TAG, "init() called, isShutdown=${isShutdown.get()}")

        if (isShutdown.get()) {
            Log.d(TAG, "Destroying before reinit due to shutdown state")
            releaseInternal()
            isShutdown.set(false)
        }

        val configDir = File(context.filesDir, "mpv_config").absolutePath
        val cacheDirPath = context.cacheDir.absolutePath
        File(configDir).mkdirs()

        val fontsDir = copyFontsForMpv()
        configureSubtitleFonts(configDir, fontsDir)
        mpv = MPV(context) { mpv ->
            copyCaBundle()?.let { path ->
                mpv.setOptionString("tls-ca-file", path)
                mpv.setOptionString("tls-verify", "yes")
            }

            mpv.setOptionString("config", "yes")
            mpv.setOptionString("config-dir", configDir)
            mpv.setOptionString("gpu-shader-cache-dir", cacheDirPath)
            mpv.setOptionString("icc-cache-dir", cacheDirPath)

            mpv.setOptionString("profile", "fast")
            mpv.setOptionString("msg-level", "all=v")
            mpv.setOptionString("ytdl", "no")

            mpv.setOptionString("alang", mpvLanguages(audioOrder))
            mpv.setOptionString("slang", mpvLanguages(subtitleOrder))
            mpv.setOptionString("audio-channels", "auto-safe")
            mpv.setOptionString("ad-lavc-downmix", "no")
            mpv.setOptionString("audio-buffer", "0.5")

            mpv.setOptionString("video-sync", "audio")
            mpv.setOptionString("initial-audio-sync", "yes")

            mpv.setOptionString("demuxer-thread", "yes")
            mpv.setOptionString("demuxer-readahead-secs", "240")

            mpv.setOptionString("cache", "yes")
            mpv.setOptionString("cache-pause", "yes")
            mpv.setOptionString("cache-pause-initial", "yes")
            mpv.setOptionString("cache-pause-wait", "5")

            mpv.setOptionString("network-timeout", "10")
            mpv.setOptionString("stream-lavf-o", "reconnect=1,reconnect_streamed=1,reconnect_delay_max=5")

            val cacheSize = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) 128 else 64) * 1024 * 1024
            mpv.setOptionString("demuxer-max-bytes", "$cacheSize")
            mpv.setOptionString("demuxer-max-back-bytes", "$cacheSize")

            mpv.setOptionString("framedrop", "vo")
            mpv.setOptionString("vd-lavc-framedrop", "nonkey")

            val targetDecoder = MpvPreferences.resolveDecoder(context)
            mpv.setOptionString("hwdec", targetDecoder.value)
            _currentDecoder.value = targetDecoder

            mpv.setOptionString("idle", "yes")
            mpv.setOptionString("keep-open", "always")
            mpv.setOptionString("volume-max", "100")
            mpv.setOptionString("volume", "100")
            mpv.setOptionString("speed", "1.0")

            mpv.setOptionString("sub-fonts-dir", fontsDir)
            mpv.setOptionString("sub-font-provider", "auto")
            mpv.setOptionString("embeddedfonts", "yes")
            mpv.setOptionString("sub-font", "Noto Sans")
            mpv.setOptionString("sub-visibility", "yes")
//            mpv.setOptionString("sub-ass-override", "scale")
//            mpv.setOptionString("sub-scale", "1.4")
            mpv.setOptionString("sub-ass-override", "force")
            mpv.setOptionString("sub-font-size", "65")
        }

        observeProperties()
        setupObservers()

        isInitialized = true

        Log.d(TAG, "Player initialized successfully")
    }

    private fun observeProperties() {
        val mpv = player ?: return
        mpv.observeProperty("time-pos", MPV.mpvFormat.MPV_FORMAT_DOUBLE)
        mpv.observeProperty("duration", MPV.mpvFormat.MPV_FORMAT_DOUBLE)
        mpv.observeProperty("pause", MPV.mpvFormat.MPV_FORMAT_FLAG)
        mpv.observeProperty("volume", MPV.mpvFormat.MPV_FORMAT_INT64)
        mpv.observeProperty("speed", MPV.mpvFormat.MPV_FORMAT_DOUBLE)
        mpv.observeProperty("track-list", MPV.mpvFormat.MPV_FORMAT_NODE)
        mpv.observeProperty("sid", MPV.mpvFormat.MPV_FORMAT_STRING)
        mpv.observeProperty("aid", MPV.mpvFormat.MPV_FORMAT_STRING)
        mpv.observeProperty("vid", MPV.mpvFormat.MPV_FORMAT_STRING)
        mpv.observeProperty("edition-list", MPV.mpvFormat.MPV_FORMAT_NODE)
        mpv.observeProperty("current-edition", MPV.mpvFormat.MPV_FORMAT_INT64)
        mpv.observeProperty("chapter-list", MPV.mpvFormat.MPV_FORMAT_NODE)
        mpv.observeProperty("chapter", MPV.mpvFormat.MPV_FORMAT_INT64)
        mpv.observeProperty("eof-reached", MPV.mpvFormat.MPV_FORMAT_FLAG)
        mpv.observeProperty("demuxer-cache-duration", MPV.mpvFormat.MPV_FORMAT_DOUBLE)
        mpv.observeProperty("paused-for-cache", MPV.mpvFormat.MPV_FORMAT_FLAG)
        mpv.observeProperty("seeking", MPV.mpvFormat.MPV_FORMAT_FLAG)
        mpv.observeProperty("hwdec", MPV.mpvFormat.MPV_FORMAT_STRING)
        mpv.observeProperty("hwdec-current", MPV.mpvFormat.MPV_FORMAT_STRING)
        mpv.observeProperty("cache-buffering-state", MPV.mpvFormat.MPV_FORMAT_INT64)
        mpv.observeProperty("core-idle", MPV.mpvFormat.MPV_FORMAT_FLAG)
        mpv.observeProperty("audio-channels", MPV.mpvFormat.MPV_FORMAT_STRING)
        mpv.observeProperty("audio-params", MPV.mpvFormat.MPV_FORMAT_NODE)
        mpv.observeProperty("audio-out-params", MPV.mpvFormat.MPV_FORMAT_NODE)
    }

    private fun setupObservers() {
        val mpv = player ?: return

        mpv.addObserver(object : MPV.EventObserver {
            override fun eventProperty(property: String) = handlePropertyChange(property)
            override fun eventProperty(property: String, value: Long) = handlePropertyChange(property)
            override fun eventProperty(property: String, value: Boolean) = handlePropertyChange(property)
            override fun eventProperty(property: String, value: String) = handlePropertyChange(property)
            override fun eventProperty(property: String, value: Double) = handlePropertyChange(property)
            override fun eventProperty(property: String, value: MPVNode) {
                handlePropertyChange(property)
                if (property == "audio-params" || property == "audio-out-params") {
                    detectAndUpdateAudioChannel()
                }
            }

            override fun event(eventId: Int, data: MPVNode) {
                Log.d(TAG, "MPV Event: $eventId")
                when (eventId) {
                    MPV.mpvEvent.MPV_EVENT_FILE_LOADED -> {
                        handleFileLoaded()
                        return
                    }
                    MPV.mpvEvent.MPV_EVENT_PLAYBACK_RESTART -> {
                        if (preparingPlayback) post { finishStartup() }
                    }
                    MPV.mpvEvent.MPV_EVENT_END_FILE -> {
                        handleEndFile()
                        return
                    }
                    MPV.mpvEvent.MPV_EVENT_SHUTDOWN -> {
                        handleShutdown()
                        return
                    }
                }
                refreshPlayerState()
            }
        })
    }

    private fun handleFileLoaded() {
        Log.d(TAG, "EVENT_FILE_LOADED")
        isShutdown.set(false)
        isFileLoaded = true
        initialBufferingDone = false
        _bufferingProgress.value = 0f

        _playbackState.value = PlaybackState.BUFFERING

        val currentPlayer = player ?: return

        pendingMediaState?.audioTracks?.forEach { audio ->
            if (audio.headers.isNotEmpty()) {
                val headerStr = audio.headers.entries.joinToString("\r\n") { "${it.key}: ${it.value}" } + "\r\n"
                currentPlayer.setPropertyString("http-header-fields", headerStr)
            }
            val cmd = mutableListOf("audio-add", audio.url, "auto")
            if (!audio.label.isNullOrBlank() || !audio.language.isNullOrBlank()) cmd.add(audio.label.orEmpty())
            if (!audio.language.isNullOrBlank()) cmd.add(audio.language)
            currentPlayer.command(*cmd.toTypedArray())
        }

        pendingMediaState?.subtitles?.forEach { sub ->
            if (sub.headers.isNotEmpty()) {
                val headerStr = sub.headers.entries.joinToString("\r\n") { "${it.key}: ${it.value}" } + "\r\n"
                currentPlayer.setPropertyString("http-header-fields", headerStr)
            }
            val cmd = mutableListOf("sub-add", sub.url, "auto")
            if (!sub.language.isNullOrBlank()) {
                cmd.add(sub.label ?: sub.language)
                cmd.add(TrackParser.language(sub.language)?.code ?: sub.language)
            } else if (!sub.label.isNullOrBlank()) cmd.add(sub.label)
            currentPlayer.command(*cmd.toTypedArray())
        }
        refreshTracks()
        forceUpdateDurationAndPosition()
        refreshChapters()
        if ((pendingMediaState?.startPositionMs ?: 0) > 0) {
            seekTo(pendingMediaState!!.startPositionMs)
        }

        pendingMediaState = null
        // Some outputs do not report PLAYBACK_RESTART while paused.
        if (preparingPlayback) postDelayed(startupTimeout, 5000L)
        updateBufferingProgress()
        refreshPlayerState()
        detectAndUpdateAudioChannel()
    }

    private fun finishStartup() {
        if (!preparingPlayback || !isFileLoaded || pendingMediaState != null || isShutdown.get()) return
        removeCallbacks(startupTimeout)
        preparingPlayback = false
        _mediaLoaded.value = true
        manualRetry = false
        if (playWhenReady && surfaceReady) play()
        refreshPlayerState()
    }

    private fun cancelStartup() {
        preparingPlayback = false
        removeCallbacks(startupTimeout)
    }

    private fun handleEndFile() {
        Log.d(TAG, "EVENT_END_FILE")
        if (pendingMediaState != null || !isFileLoaded) {
            Log.d(TAG, "Ignoring END_FILE because new media load is pending")
            return
        }
        cancelStartup()
        if (wasBackgrounded) {
            Log.d(TAG, "Ignoring END_FILE while recovering from background")
            return
        }
        if (streamInterrupted()) return
        if (_duration.value > 0L) {
            _playbackState.value = PlaybackState.ENDED
            _isPlaying.value = false
        }
    }

    private fun handleShutdown() {
        cancelStartup()
        Log.d(TAG, "EVENT_SHUTDOWN")
        _playbackState.value = PlaybackState.IDLE
        _isPlaying.value = false
        _showPausedScreen.value = false
        isFileLoaded = false
        initialBufferingDone = false
        _bufferingProgress.value = 0f
        _mediaLoaded.value = false
        _chapters.value = emptyList()
        _currentChapter.value = null
        editionMode = false
        isShutdown.set(true)

        val holder = currentSurfaceHolder
        if (pendingMediaState == null || holder == null) {
            Log.d(TAG, "Shutdown complete; nothing pending")
            return
        }

        Log.d(TAG, "Shutdown complete; scheduling rebuild on main thread")
        mainHandler.post {
            if (holder.surface?.isValid != true || !surfaceReady) {
                Log.d(TAG, "handleShutdown[main]: surface not ready, deferring to surfaceCreated")
                return@post
            }
            surfaceCreated(holder)
        }
    }

    private fun forceUpdateDurationAndPosition() {
        val mpv = player ?: return
        val durSeconds = mpv.getPropertyDouble("duration") ?: 0.0
        if (durSeconds > 0.0) {
            _duration.value = (durSeconds * 1000).toLong()
        }
        val posSeconds = mpv.getPropertyDouble("time-pos") ?: return
        _currentPosition.value = (posSeconds * 1000).toLong()
    }

    private fun handlePropertyChange(property: String) {
        val mpv = player ?: return

        when (property) {
            "time-pos" -> {
                if (interrupted || !isFileLoaded) return
                val posSeconds = mpv.getPropertyDouble("time-pos") ?: return
                _currentPosition.value = (posSeconds * 1000).toLong()
                if (_playbackState.value != PlaybackState.PLAYING) refreshPlayerState()
            }
            "duration" -> {
                val durSeconds = mpv.getPropertyDouble("duration")?.takeIf { it > 0.0 } ?: return
                _duration.value = (durSeconds * 1000).toLong()
                if (_chapters.value.isNotEmpty()) refreshChapters()
            }
            "volume" -> _volume.value = mpv.getPropertyInt("volume") ?: 100
            "speed" -> _playbackSpeed.value = (mpv.getPropertyDouble("speed") ?: 1.0).toFloat()
            "track-list", "edition-list", "current-edition" -> {
                removeCallbacks(refreshTracksRunnable)
                postDelayed(refreshTracksRunnable, 120L)
                if (property == "track-list") detectAndUpdateAudioChannel()
            }
            "chapter-list" -> refreshChapters()
            "chapter" -> updateCurrentChapter()
            "vid" -> {
                if (!editionMode) {
                    val activeId = mpv.getPropertyInt("vid") ?: 0
                    _currentVideoTrack.value =
                        _videoTracks.value.firstOrNull { it.id == activeId } ?: defaultVideoTrack
                }
            }
            "aid" -> {
                val activeId = mpv.getPropertyString("aid")?.toIntOrNull() ?: 0
                _currentAudioTrack.value = _audioTracks.value.firstOrNull { it.id == activeId } ?: defaultAudioTrack
                detectAndUpdateAudioChannel()
            }
            "sid" -> {
                val activeId = mpv.getPropertyString("sid")?.toIntOrNull() ?: -1
                _currentSubtitleTrack.value = _subtitleTracks.value.firstOrNull { it.id == activeId } ?: defaultSubtitleTrack
            }
            "demuxer-cache-duration" -> {
                val cacheSeconds = mpv.getPropertyDouble("demuxer-cache-duration") ?: 0.0
                _bufferCacheDuration.value = (cacheSeconds * 1000).toLong()
                if (!initialBufferingDone) updateBufferingProgress()
            }
            "hwdec-current", "hwdec" -> {
                val currentMpvValue = mpv.getPropertyString(property) ?: "no"
                val matchedDecoder = Decoder.entries.firstOrNull { it.value == currentMpvValue } ?: Decoder.Auto
                _currentDecoder.value = matchedDecoder
                Log.d(TAG, "Decoder changed ($property): $currentMpvValue -> $matchedDecoder")
            }
            "pause" -> {
                if (mpv.getPropertyBoolean("pause") == false) _showPausedScreen.value = false
                if (!initialBufferingDone) updateBufferingProgress()
                refreshPlayerState()
            }

            "cache-buffering-state", "paused-for-cache", "core-idle" -> {
                if (!initialBufferingDone) updateBufferingProgress()
                refreshPlayerState()
            }
            "seeking", "eof-reached" -> refreshPlayerState()
            "audio-channels", "audio-params", "audio-out-params" -> detectAndUpdateAudioChannel()
        }
    }

    private fun detectAndUpdateAudioChannel() {
        val mpv = player ?: return

        val audioOutParams = mpv.getPropertyNode("audio-out-params")
        val audioOutParamsMap = audioOutParams?.asMap()
        val outputChannelCount = audioOutParamsMap?.get("channel-count")?.asInt()?.toInt()

        val audioParams = mpv.getPropertyNode("audio-params")
        val audioParamsMap = audioParams?.asMap()
        val inputChannelCount = audioParamsMap?.get("channel-count")?.asInt()?.toInt()

        val selectedTrack = _currentAudioTrack.value
        val sourceChannels = selectedTrack.channels

        Log.d(TAG, "Audio detection - Source: $sourceChannels, Input: $inputChannelCount, Output: $outputChannelCount")

        if (outputChannelCount != null && outputChannelCount > 0) {
            val actualChannel = when (outputChannelCount) {
                1 -> AudioChannels.Mono
                2 -> AudioChannels.Stereo
                in 3..6 -> AudioChannels.Surround51
                else -> AudioChannels.Auto
            }
            if (_audioChannel.value != actualChannel) {
                Log.d(TAG, "Audio channel updated to actual output: $actualChannel ($outputChannelCount channels)")
                _audioChannel.value = actualChannel
            }
            return
        }

        if (inputChannelCount != null && inputChannelCount > 0) {
            val inputChannel = when (inputChannelCount) {
                1 -> AudioChannels.Mono
                2 -> AudioChannels.Stereo
                in 3..6 -> AudioChannels.Surround51
                else -> AudioChannels.Auto
            }
            if (_audioChannel.value != inputChannel) {
                Log.d(TAG, "Audio channel detected from input: $inputChannel ($inputChannelCount channels)")
                _audioChannel.value = inputChannel
            }
            return
        }

        if (sourceChannels != null && sourceChannels > 0) {
            val sourceChannel = when (sourceChannels) {
                1 -> AudioChannels.Mono
                2 -> AudioChannels.Stereo
                in 3..6 -> AudioChannels.Surround51
                else -> AudioChannels.Auto
            }
            if (_audioChannel.value == AudioChannels.Auto) {
                Log.d(TAG, "Audio channel detected from source: $sourceChannel ($sourceChannels channels)")
                _audioChannel.value = sourceChannel
            }
        }
    }

    private fun updateBufferingProgress() {
        val mpv = player ?: return
        if (initialBufferingDone || !isFileLoaded) return

        val isCoreIdle = mpv.getPropertyBoolean("core-idle") ?: true
        val cacheBufferingState = mpv.getPropertyInt("cache-buffering-state") ?: 0
        val cacheDur = mpv.getPropertyDouble("demuxer-cache-duration") ?: 0.0

        if (!isCoreIdle || cacheDur >= targetBufferSeconds || cacheBufferingState >= 100) {
            initialBufferingDone = true
            _bufferingProgress.value = 1f
            refreshPlayerState()
            return
        }

        if (isCoreIdle) {
            val progress = (cacheBufferingState / 100f).coerceIn(0f, 1f)
            if (progress > _bufferingProgress.value) {
                _bufferingProgress.value = progress
            }
        }
    }

    private fun refreshPlayerState() {
        val mpv = player ?: return
        if (isShutdown.get()) return

        val isPaused = mpv.getPropertyBoolean("pause") ?: true
        val isCoreIdle = mpv.getPropertyBoolean("core-idle") ?: true
        val filename = mpv.getPropertyString("filename")
        val eof = mpv.getPropertyBoolean("eof-reached") ?: false
        val seeking = mpv.getPropertyBoolean("seeking") ?: false
        val pausedForCache = mpv.getPropertyBoolean("paused-for-cache") ?: false

        if (manualRetry || interrupted) return
        if (isFileLoaded) {
            mpv.getPropertyDouble("time-pos")?.let { _currentPosition.value = (it * 1000).toLong() }
        }
        if (eof && !wasBackgrounded && streamInterrupted()) return

        val isActuallyPlaying = !isPaused && !isCoreIdle && !eof && filename != null

        _playbackState.value = when {
            eof && isFileLoaded && pendingMediaState == null && !wasBackgrounded -> PlaybackState.ENDED
            filename == null || !isFileLoaded -> {
                if (pendingMediaState != null) PlaybackState.BUFFERING else PlaybackState.IDLE
            }
            preparingPlayback || !initialBufferingDone -> PlaybackState.BUFFERING
            seeking || pausedForCache -> PlaybackState.BUFFERING
            isPaused -> PlaybackState.PAUSED
            isCoreIdle -> PlaybackState.BUFFERING
            else -> PlaybackState.PLAYING
        }

        if (_playbackState.value == PlaybackState.PLAYING) _recoveryFrame.value = null
        _isPlaying.value = isActuallyPlaying
    }

    @Volatile private var audioSelectedManually = false

    private val signsOnly = Regex("""\b(signs?|songs?|forced)\b""", RegexOption.IGNORE_CASE)
    @Volatile private var subtitleSelectedManually = false
    private var audioLanguage = MpvPreferences.language(context, TrackPreference.AUDIO)
    private var subtitleLanguage = MpvPreferences.language(context, TrackPreference.SUBTITLES)
    private val audioOrder get() = listOf(audioLanguage, "en", "ja").distinct()
    private val subtitleOrder get() = listOf(subtitleLanguage, "en").distinct()

    private val languageCode = Regex("[a-z]{2,3}")

    private fun mpvLanguages(order: List<String>) =
        order.filter { it != "off" && languageCode.matches(it) }.joinToString(",")

    private fun trackLanguage(language: String?, title: String): String {
        TrackParser.language(language)?.let { return it.code }
        val code = language?.trim()?.lowercase()?.substringBefore('-')?.substringBefore('_')
        if (code != null && code !in setOf("und", "mul", "zxx", "off") && languageCode.matches(code)) return code
        // Keep untagged choices by label. Numeric track IDs can change between episodes.
        return TrackParser.language(title)?.code ?: "label:" + title.trim().lowercase()
    }

    private fun languageRank(order: List<String>, language: String?, title: String): Int {
        val code = trackLanguage(language, title)
        return order.indexOf(code).takeIf { it >= 0 } ?: order.size
    }

    private fun refreshTracks() {
        if (!isFileLoaded || isShutdown.get()) return
        val mpv = player ?: return
        val trackListNode = mpv.getPropertyNode("track-list") ?: return
        val (audio, subtitle, parsedVideo) = TrackParser.parseTrackList(trackListNode)

        val currentEdition = mpv.getPropertyInt("current-edition")
        val editionTracks = TrackParser.parseEditionList(
            mpv.getPropertyNode("edition-list"),
            currentEdition
        )
        editionMode = editionTracks.size > 1
        val video = if (editionMode) editionTracks else parsedVideo

        _audioTracks.value = audio
        _subtitleTracks.value = subtitle
        _videoTracks.value = video

        if (audio.isNotEmpty() && (audioSelectedManually || audioLanguage != "off")) {
            val aidStr = mpv.getPropertyString("aid") ?: "no"
            val currentAid = aidStr.toIntOrNull() ?: 0

            if (!audioSelectedManually) {
                val order = audioOrder
                val selected = audio.minWith(compareBy<AudioTrack> {
                    languageRank(order, it.language, it.name)
                }.thenByDescending { it.isDefault })

                if (selected.id != currentAid && selected.id > 0) {
                    mpv.setPropertyInt("aid", selected.id)
                }
                _currentAudioTrack.value = selected
            } else if (currentAid > 0) {
                _currentAudioTrack.value = audio.firstOrNull { it.id == currentAid } ?: _currentAudioTrack.value
            }
        } else {
            _currentAudioTrack.value = defaultAudioTrack
        }

        val activeSid = mpv.getPropertyString("sid")?.toIntOrNull() ?: -1
        if (subtitleSelectedManually || subtitle.isEmpty()) {
            _currentSubtitleTrack.value = subtitle.firstOrNull { it.id == activeSid } ?: defaultSubtitleTrack
        } else {
            val order = subtitleOrder
            val selected = if (subtitleLanguage == "off") defaultSubtitleTrack else subtitle.minWith(
                compareBy<SubtitleTrack> { languageRank(order, it.language, it.name) }
                    .thenBy { it.isForced || signsOnly.containsMatchIn(it.name) }
                    .thenByDescending { it.isDefault }
            )
            if (selected.id != activeSid) {
                if (selected.id == -1) mpv.setPropertyString("sid", "no")
                else mpv.setPropertyInt("sid", selected.id)
            }
            _currentSubtitleTrack.value = selected
        }

        if (video.isNotEmpty()) {
            _currentVideoTrack.value = if (editionMode) {
                video.firstOrNull { it.isSelected } ?: video.first()
            } else {
                val currentVid = mpv.getPropertyInt("vid") ?: 0
                video.firstOrNull { it.id == currentVid } ?: video.first()
            }
        } else {
            _currentVideoTrack.value = defaultVideoTrack
        }

        refreshChapters()
    }
    private fun refreshChapters() {
        val mpv = player ?: return
        val node = mpv.getPropertyNode("chapter-list")
        val parsed = TrackParser.parseChapterList(node, _duration.value)
        _chapters.value = parsed

        if (parsed.isEmpty()) {
            Log.d(TAG, "Chapters: none")
        } else {
            Log.d(TAG, "Chapters: ${parsed.size} found (duration=${_duration.value}ms)")
            parsed.forEach { c ->
                Log.d(TAG, "  [${c.index}] \"${c.title}\" ${c.startMs}ms -> ${c.endMs ?: "?"}ms skippable=${c.isSkippable}")
            }
        }

        updateCurrentChapter()
    }

    private fun updateCurrentChapter() {
        val mpv = player ?: return
        val idx = mpv.getPropertyInt("chapter") ?: -1
        val chapter = _chapters.value.getOrNull(idx)
        _currentChapter.value = chapter

        Log.d(TAG, "Current chapter: idx=$idx -> ${chapter?.let { "\"${it.title}\" (${it.startMs}ms)" } ?: "none"}")
    }

    fun seekToChapter(index: Int) {
        if (!isInitialized || isShutdown.get()) return
        val chapter = _chapters.value.getOrNull(index) ?: return
        seekTo(chapter.startMs)
    }



    private fun releaseInternal() {
        cancelStartup()
        mpv?.close()
        mpv = null
    }

    fun release() {
        clearRecovery()
        if (!isInitialized) return

        Log.d(TAG, "release() called")

        removeCallbacks(refreshTracksRunnable)
        releaseInternal()

        isFileLoaded = false
        initialBufferingDone = false
        pendingMediaState = null
        currentMediaState = null
        wasBackgrounded = false
        lastGoodPositionMs = 0L
        editionMode = false

        _isPlaying.value = false
        _showPausedScreen.value = false
        _playbackState.value = PlaybackState.IDLE
        _currentPosition.value = 0L
        _duration.value = 0L
        _bufferCacheDuration.value = 0L
        _bufferingProgress.value = 0f
        _mediaLoaded.value = false
        _audioChannel.value = AudioChannels.Auto
        _chapters.value = emptyList()
        _currentChapter.value = null

        isInitialized = false
        surfaceReady = false
        isShutdown.set(false)
        currentSurfaceHolder = null
    }

    fun play() {
        playWhenReady = true
        if (manualRetry && surfaceReady) {
            val request = currentMediaState ?: return
            val monitor = StreamRecovery(_currentPosition.value, SystemClock.elapsedRealtime())
            recovery = monitor
            reopenStream(request, monitor)
            scheduleStreamCheck()
            return
        }
        scheduleStreamCheck()
        if (preparingPlayback || interrupted) return
        if (!isInitialized || isShutdown.get()) return
        player?.command("set", "pause", "no")
    }

    fun pause(showPausedScreen: Boolean = false) {
        playWhenReady = false
        mainHandler.removeCallbacks(checkStream)
        if (!isInitialized || isShutdown.get()) return
        if (showPausedScreen) _showPausedScreen.value = true
        player?.command("set", "pause", "yes")
    }

    fun seekTo(positionMs: Long) {
        if (!isInitialized || isShutdown.get()) return
        if (positionMs < 0) return
        val seconds = positionMs / 1000.0
        player?.command("seek", seconds.toString(), "absolute")
    }

    fun stop() {
        clearRecovery()
        currentMediaState = null
        pendingMediaState = null
        cancelStartup()
        Log.d(TAG, "stop() called")

        if (!isInitialized || isShutdown.get()) {
            isFileLoaded = false
            return
        }

        removeCallbacks(refreshTracksRunnable)

        isFileLoaded = false
        initialBufferingDone = false
        wasBackgrounded = false
        lastGoodPositionMs = 0L
        editionMode = false
        _isPlaying.value = false
        _showPausedScreen.value = false
        _mediaLoaded.value = false
        _bufferingProgress.value = 0f
        _playbackState.value = PlaybackState.IDLE
        _chapters.value = emptyList()
        _currentChapter.value = null
        player?.command("stop")
    }

    fun loadMedia(
        videoUrl: String,
        headers: Map<String, String> = emptyMap(),
        startPositionMs: Long = 0L,
        audioTracks: List<ExternalAudio> = emptyList(),
        subtitles: List<ExternalSubtitle> = emptyList(),
        perFileOptions: String? = null
    ): Boolean {
        val mediaState = PendingMediaState(videoUrl, headers, startPositionMs, audioTracks, subtitles, perFileOptions)

        clearRecovery()
        cancelStartup()
        playWhenReady = true
        currentMediaState = mediaState
        pendingMediaState = mediaState
        wasBackgrounded = false
        lastGoodPositionMs = 0L

        if (!isInitialized || isShutdown.get() || !surfaceReady) {
            Log.d(TAG, "Deferring media load - init:$isInitialized shutdown:${isShutdown.get()} surface:$surfaceReady")

            if (isShutdown.get() && surfaceReady && currentSurfaceHolder != null) {
                val holder = currentSurfaceHolder!!
                return if (Looper.myLooper() == Looper.getMainLooper()) {
                    reinitAndHandleReady(holder)
                } else {
                    post { surfaceCreated(holder) }
                    false
                }
            }
            return false
        }

        return loadMediaInternal(mediaState)
    }

    private fun loadMediaInternal(mediaState: PendingMediaState, recovering: Boolean = false): Boolean {
        val mpv = player ?: return false

        if (isShutdown.get()) {
            Log.d(TAG, "loadMediaInternal: shutdown already in flight, skipping loadfile for ${mediaState.videoUrl}")
            return false
        }

        if (recovery == null && (mediaState.videoUrl.startsWith("https://", true) ||
                mediaState.videoUrl.startsWith("http://", true))) {
            recovery = StreamRecovery(mediaState.startPositionMs, SystemClock.elapsedRealtime())
            scheduleStreamCheck()
        }
        if (!recovering) _mediaLoaded.value = false
        isFileLoaded = false
        removeCallbacks(refreshTracksRunnable)
        audioSelectedManually = false
        subtitleSelectedManually = false
        initialBufferingDone = false
        editionMode = false
        _bufferingProgress.value = 0f
        _playbackState.value = PlaybackState.BUFFERING

        _audioTracks.value = emptyList()
        _subtitleTracks.value = emptyList()
        _videoTracks.value = emptyList()
        _currentAudioTrack.value = defaultAudioTrack
        _currentSubtitleTrack.value = defaultSubtitleTrack
        _currentVideoTrack.value = defaultVideoTrack
        _chapters.value = emptyList()
        _currentChapter.value = null
        if (!recovering) _duration.value = 0L
        _bufferCacheDuration.value = 0L
        _currentPosition.value = mediaState.startPositionMs
        _isPlaying.value = false
        _audioChannel.value = AudioChannels.Auto

        mpv.setPropertyString("http-header-fields", "")

        if (mediaState.headers.isNotEmpty() &&
            (mediaState.videoUrl.startsWith("http") || mediaState.videoUrl.startsWith("https"))
        ) {
            val headerStr = mediaState.headers.entries.joinToString("\r\n") { "${it.key}: ${it.value}" } + "\r\n"
            mpv.setPropertyString("http-header-fields", headerStr)
        }

        if (isShutdown.get()) {
            Log.d(TAG, "loadMediaInternal: shutdown landed mid-setup, skipping loadfile for ${mediaState.videoUrl}")
            return false
        }

        // Keep both clocks stopped while libass initializes and external tracks are added.
        preparingPlayback = true
        mpv.command("set", "pause", "yes")
        // Track IDs are local to each file and may change between episodes.
        audioLanguage = MpvPreferences.language(context, TrackPreference.AUDIO)
        subtitleLanguage = MpvPreferences.language(context, TrackPreference.SUBTITLES)
        mpv.setPropertyString("alang", mpvLanguages(audioOrder))
        mpv.setPropertyString("slang", mpvLanguages(subtitleOrder))
        mpv.setPropertyString("aid", if (audioLanguage == "off") "no" else "auto")
        mpv.setPropertyString("sid", if (subtitleLanguage == "off") "no" else "auto")
        val options = mediaState.perFileOptions
        if (options.isNullOrBlank()) {
            mpv.command("loadfile", mediaState.videoUrl, "replace")
        } else {
            mpv.command("loadfile", mediaState.videoUrl, "replace", "-1", options)
        }
        return true
    }

    fun selectAudioTrack(trackId: Int) {
        if (!isInitialized || isShutdown.get()) return
        val mpv = player ?: return
        val preference = if (trackId == -1) "off" else {
            val track = _audioTracks.value.find { it.id == trackId } ?: return
            trackLanguage(track.language, track.name)
        }
        audioSelectedManually = true
        MpvPreferences.setLanguage(context, TrackPreference.AUDIO, preference)
        if (trackId == -1) mpv.setPropertyString("aid", "no")
        else mpv.setPropertyInt("aid", trackId)
    }

    fun setExternalAudioTrack(audioTracks: List<ExternalAudio> = emptyList(), headers: Map<String, String> = emptyMap()) {
        val mpv = player ?: return
        if (!isInitialized || isShutdown.get() || mpv.getPropertyString("filename").isNullOrBlank()) return
        audioTracks.forEach { audio ->
            if (audio.url.startsWith("http")) {
                val targetHeaders = audio.headers.ifEmpty { headers }
                val headerStr = if (targetHeaders.isNotEmpty()) {
                    targetHeaders.entries.joinToString("\r\n") { "${it.key}: ${it.value}" } + "\r\n"
                } else ""
                mpv.setPropertyString("http-header-fields", headerStr)
            }
            val cmd = mutableListOf("audio-add", audio.url, "select")
            if (!audio.label.isNullOrBlank() || !audio.language.isNullOrBlank()) cmd.add(audio.label.orEmpty())
            if (!audio.language.isNullOrBlank()) cmd.add(audio.language)
            mpv.command(*cmd.toTypedArray())
        }
        mpv.command("seek", "0", "relative", "exact")
    }

    fun selectSubtitleTrack(trackId: Int) {
        if (!isInitialized || isShutdown.get()) return
        val mpv = player ?: return
        val preference = if (trackId == -1) "off" else {
            val track = _subtitleTracks.value.find { it.id == trackId } ?: return
            trackLanguage(track.language, track.name)
        }
        subtitleSelectedManually = true
        MpvPreferences.setLanguage(context, TrackPreference.SUBTITLES, preference)
        if (trackId == -1) mpv.setPropertyString("sid", "no")
        else mpv.setPropertyInt("sid", trackId)
    }

    fun setExternalSubtitles(subtitles: List<ExternalSubtitle>) {
        if (!isInitialized || isShutdown.get()) return
        val mpv = player ?: return
        subtitles.forEach { sub ->
            if (sub.headers.isNotEmpty()) {
                val headerStr = sub.headers.entries.joinToString("\r\n") { "${it.key}: ${it.value}" } + "\r\n"
                mpv.setPropertyString("http-header-fields", headerStr)
            }
            val cmd = mutableListOf("sub-add", sub.url, "select")
            if (!sub.language.isNullOrBlank()) {
                cmd.add(sub.label ?: sub.language)
                cmd.add(TrackParser.language(sub.language)?.code ?: sub.language)
            } else if (!sub.label.isNullOrBlank()) cmd.add(sub.label)
            mpv.command(*cmd.toTypedArray())
        }
    }

    fun selectVideoTrack(trackId: Int) {
        if (!isInitialized || isShutdown.get()) return
        val mpv = player ?: return

        if (trackId == -1) {
            mpv.setPropertyString("vid", "no")
            return
        }

        if (editionMode) {
            selectEdition(trackId - 1)
            return
        }

        mpv.setPropertyInt("vid", trackId)
    }


    private fun selectEdition(editionId: Int) {
        val mpv = player ?: return
        if (mpv.getPropertyInt("current-edition") == editionId) return

        val resumeMs = _currentPosition.value
        Log.d(TAG, "Switching edition -> $editionId at ${resumeMs}ms")


        val updated = _videoTracks.value.map { it.copy(isSelected = it.id == editionId + 1) }
        _videoTracks.value = updated
        updated.firstOrNull { it.isSelected }?.let { _currentVideoTrack.value = it }

        mpv.setPropertyInt("edition", editionId)

        listOf(1000L, 3000L).forEach { delayMs ->
            postDelayed({
                if (isInitialized && !isShutdown.get() &&
                    resumeMs > 0L && _currentPosition.value < resumeMs - 3000L
                ) {
                    Log.d(TAG, "Edition switch restarted playback; restoring ${resumeMs}ms")
                    seekTo(resumeMs)
                }
            }, delayMs)
        }
    }

    fun setVolume(level: Int) {
        if (!isInitialized || isShutdown.get()) return
        val mpv = player ?: return
        val clamped = level.coerceIn(0, 200)
        mpv.setPropertyInt("volume", clamped)
        _volume.value = clamped
    }

    fun setAudioChannel(channel: AudioChannels) {
        if (!isInitialized || isShutdown.get()) return
        val mpv = player ?: return

        when (channel) {
            AudioChannels.Auto -> {
                mpv.setPropertyString("audio-channels", "auto-safe")
                mpv.setPropertyString("af", "")
            }
            AudioChannels.Mono -> {
                mpv.setPropertyString("af", "")
                mpv.setPropertyString("audio-channels", "mono")
            }
            AudioChannels.Stereo -> {
                mpv.setPropertyString("af", "")
                mpv.setPropertyString("audio-channels", "stereo")
            }
            AudioChannels.Surround51 -> {
                mpv.setPropertyString("af", "")
                mpv.setPropertyString("audio-channels", "5.1,stereo")
            }
        }

        _audioChannel.value = channel
        Log.d(TAG, "Audio channel requested: $channel")
        postDelayed({
            if (isInitialized && !isShutdown.get()) detectAndUpdateAudioChannel()
        }, 300L)
    }

    fun setVideoScaleMode(mode: VideoScaleMode) {
        if (!isInitialized || isShutdown.get()) return
        val mpv = player ?: return

        when (mode) {
            VideoScaleMode.FIT -> {
                mpv.setPropertyBoolean("keepaspect", true)
                mpv.setPropertyString("video-unscaled", "no")
                mpv.setPropertyDouble("panscan", 0.0)
            }
            VideoScaleMode.STRETCH -> {
                mpv.setPropertyBoolean("keepaspect", false)
                mpv.setPropertyString("video-unscaled", "no")
                mpv.setPropertyDouble("panscan", 0.0)
            }
            VideoScaleMode.CROP -> {
                mpv.setPropertyBoolean("keepaspect", true)
                mpv.setPropertyString("video-unscaled", "no")
                mpv.setPropertyDouble("panscan", 1.0)
            }
            VideoScaleMode.ZOOM -> {
                mpv.setPropertyBoolean("keepaspect", true)
                mpv.setPropertyString("video-unscaled", "no")
                mpv.setPropertyDouble("panscan", 0.2)
            }
            VideoScaleMode.ORIGINAL -> {
                mpv.setPropertyBoolean("keepaspect", true)
                mpv.setPropertyString("video-unscaled", "yes")
                mpv.setPropertyDouble("panscan", 0.0)
            }
        }

        _videoScaleMode.value = mode
    }

    fun setDecoder(decoder: Decoder) {
        if (!isInitialized || isShutdown.get()) return
        player?.setPropertyString("hwdec", decoder.value)
        _currentDecoder.value = decoder
        MpvPreferences.setDecoder(context, decoder)
    }

    fun setPlaybackSpeed(speed: Float) {
        if (!isInitialized || isShutdown.get()) return
        val clamped = speed.coerceIn(0.25f, 4.0f)
        player?.setPropertyDouble("speed", clamped.toDouble())
        _playbackSpeed.value = clamped
    }


    fun attachVideoOutput() {
        if (!isInitialized || isShutdown.get() || !isFileLoaded) return
        if (editionMode) return
        val vid = _currentVideoTrack.value.id
        if (vid != 0) {
            Log.d(TAG, "attachVideoOutput() - reconnecting vid=$vid")
            player?.setPropertyInt("vid", vid)
        }
    }

    fun detachVideoOutput() {
        if (!isInitialized || isShutdown.get()) return
        Log.d(TAG, "detachVideoOutput() - disabling video rendering")
    }

    override fun surfaceCreated(holder: SurfaceHolder) {
        Log.d(TAG, "surfaceCreated() called")
        currentSurfaceHolder = holder
        reinitAndHandleReady(holder)
    }

    private fun reinitAndHandleReady(holder: SurfaceHolder): Boolean {
        if (!isInitialized || isShutdown.get()) {
            init(holder)
        }

        super.surfaceCreated(holder)
        surfaceReady = true
        scheduleStreamCheck()

        val mpv = player ?: return false

        return when {
            isFileLoaded -> {
                Log.d(TAG, "surfaceCreated: file already loaded — reattaching video output only")
                attachVideoOutput()

                mpv.setOptionString("demuxer-readahead-secs", "240")
                mpv.setOptionString("cache-secs", "30")

                if (wasBackgrounded) {
                    wasBackgrounded = false
                    val target = lastGoodPositionMs.coerceAtLeast(0L)
                    Log.d(TAG, "surfaceCreated: soft-recover after background → seek to ${target}ms")
                    mpv.command("seek", (target / 1000.0).toString(), "absolute", "exact")
                }
                false
            }

            pendingMediaState != null -> {
                Log.d(TAG, "surfaceCreated: loading pending media: ${pendingMediaState!!.videoUrl}")
                if (isInitialized && !isShutdown.get()) {
                    loadMediaInternal(pendingMediaState!!)
                } else {
                    false
                }
            }

            else -> {
                Log.d(TAG, "surfaceCreated: no pending media and no file loaded, nothing to do")
                false
            }
        }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        Log.d(TAG, "surfaceDestroyed() called")

        lastGoodPositionMs = _currentPosition.value

        val mpv = player
        if (isFileLoaded && mpv != null) {
            mpv.command("set", "pause", "yes")
            mpv.setOptionString("demuxer-readahead-secs", "0")
            mpv.setOptionString("cache-secs", "0")
            wasBackgrounded = true
            Log.d(TAG, "surfaceDestroyed: demuxer readahead disabled, wasBackgrounded=true")
        }

        detachVideoOutput()
        surfaceReady = false
        mainHandler.removeCallbacks(checkStream)
        currentSurfaceHolder = null
        super.surfaceDestroyed(holder)
    }

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        surfaceReady = true
        super.surfaceChanged(holder, format, width, height)
    }
}
