package ani.saikou.media.anime.mpv

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.database.ContentObserver
import android.media.AudioManager
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.util.Log
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ani.saikou.connections.anilist.Anilist
import ani.saikou.connections.discord.Discord
import ani.saikou.connections.discord.WebSocketRPC
import ani.saikou.connections.updateProgress
import ani.saikou.download.downloadedCopy
import ani.saikou.download.offline
import ani.saikou.loadData
import ani.saikou.media.Media
import ani.saikou.media.anime.Episode
import ani.saikou.media.details.MediaDetailsViewModel
import ani.saikou.others.TheMovieDatabase
import ani.saikou.parsers.AnimeSources
import ani.saikou.parsers.HAnimeSources
import ani.saikou.parsers.Subtitle
import ani.saikou.parsers.Video
import ani.saikou.parsers.VideoExtractor
import ani.saikou.saveData
import ani.saikou.settings.player.PlayerSettings
import ani.saikou.snackString
import ani.saikou.toast
import ani.saikou.torrserver.TorrServerService
import ani.saikou.torrserver.models.TorrentStats
import ani.saikou.torrserver.utils.TorrentSettings
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private var strongPlayer: MpvVideoPlayer? = null
    private var _playerRef: WeakReference<MpvVideoPlayer>? = null
    val player: MpvVideoPlayer?
        get() = _playerRef?.get() ?: strongPlayer

    val isPlayerAttached: Boolean
        get() = player?.isReady ?: false

    private val repository = PlayerRepository()
    private val stateJobs = mutableListOf<Job>()
    private var timestampCollectionJob: Job? = null

    private val _playbackState = MutableStateFlow(PlaybackState.IDLE)
    val playbackState: StateFlow<PlaybackState> = _playbackState.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _currentPosition = MutableStateFlow(0L)
    val currentPosition: StateFlow<Long> = _currentPosition.asStateFlow()

    private val _duration = MutableStateFlow(0L)
    val duration: StateFlow<Long> = _duration.asStateFlow()


    private val _showPausedScreen = MutableStateFlow(false)
    val showPausedScreen: StateFlow<Boolean> = _showPausedScreen.asStateFlow()

    private val _volume = MutableStateFlow(readSystemVolumePercent(application))
    val volume: StateFlow<Int> = _volume.asStateFlow()

    private val _volumeChangeEvent = MutableSharedFlow<Int>(extraBufferCapacity = 1)

    val volumeChangeEvent: SharedFlow<Int> = _volumeChangeEvent.asSharedFlow()

    // Headset / Bluetooth / notification remote control events
    private val _remoteControlEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val remoteControlEvent: SharedFlow<Unit> = _remoteControlEvent.asSharedFlow()

    private val _remoteNextEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val remoteNextEvent: SharedFlow<Unit> = _remoteNextEvent.asSharedFlow()

    private val _remotePreviousEvent = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val remotePreviousEvent: SharedFlow<Unit> = _remotePreviousEvent.asSharedFlow()

    private val _playbackSpeed = MutableStateFlow(1.0f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _audioTracks = MutableStateFlow<List<AudioTrack>>(emptyList())
    val audioTracks: StateFlow<List<AudioTrack>> = _audioTracks.asStateFlow()

    private val _subtitleTracks = MutableStateFlow<List<SubtitleTrack>>(emptyList())
    val subtitleTracks: StateFlow<List<SubtitleTrack>> = _subtitleTracks.asStateFlow()

    private val _videoTracks = MutableStateFlow<List<VideoTrack>>(emptyList())
    val videoTracks: StateFlow<List<VideoTrack>> = _videoTracks.asStateFlow()

    private val loadingAudioTrack =
        AudioTrack(id = 0, name = "Loading Audio...", language = "unknown")
    private val loadingVideoTrack = VideoTrack(id = 0, name = "Loading Video", resolution = null)

    private val _currentAudioTrack = MutableStateFlow(loadingAudioTrack)
    val currentAudioTrack: StateFlow<AudioTrack> = _currentAudioTrack.asStateFlow()

    private val _chapters = MutableStateFlow<List<Chapter>>(emptyList())
    val chapters: StateFlow<List<Chapter>> = _chapters.asStateFlow()

    private val _currentChapter = MutableStateFlow<Chapter?>(null)
    val currentChapter: StateFlow<Chapter?> = _currentChapter.asStateFlow()
    private val defaultSubtitleTrack = SubtitleTrack(id = -1, name = "None/Off", language = "")
    private val _currentSubtitleTrack = MutableStateFlow(defaultSubtitleTrack)
    val currentSubtitleTrack: StateFlow<SubtitleTrack> = _currentSubtitleTrack.asStateFlow()

    private val _currentVideoTrack = MutableStateFlow(loadingVideoTrack)
    val currentVideoTrack: StateFlow<VideoTrack> = _currentVideoTrack.asStateFlow()

    private val _videoScaleMode = MutableStateFlow(VideoScaleMode.FIT)
    val videoScaleMode: StateFlow<VideoScaleMode> = _videoScaleMode.asStateFlow()

    private val _currentDecoder = MutableStateFlow(Decoder.Auto)
    val currentDecoder: StateFlow<Decoder> = _currentDecoder.asStateFlow()

    private val _audioChannel = MutableStateFlow(AudioChannels.Auto)
    val audioChannel: StateFlow<AudioChannels> = _audioChannel.asStateFlow()

    private val _bufferCacheDuration = MutableStateFlow(0L)
    val bufferCacheDuration: StateFlow<Long> = _bufferCacheDuration.asStateFlow()
    private val _mediaLoaded = MutableStateFlow(false)
    val mediaLoaded: StateFlow<Boolean> = _mediaLoaded.asStateFlow()
    private val _uiState = MutableStateFlow(PlayerEpisodeUiState())
    val uiState: StateFlow<PlayerEpisodeUiState> = _uiState.asStateFlow()

    private val _skipStamps = MutableStateFlow<List<PlayerRepository.SkipInterval>>(emptyList())
    val skipStamps: StateFlow<List<PlayerRepository.SkipInterval>> = _skipStamps.asStateFlow()

    private val _torrentStats = MutableStateFlow<TorrentStats?>(null)
    val torrentStats: StateFlow<TorrentStats?> = _torrentStats.asStateFlow()

    private var torrentStatsJob: Job? = null

    val torrentSettings: TorrentSettings =
        loadData<TorrentSettings>("torrent_settings") ?: TorrentSettings()

    var isTimeStampsLoaded = false
        private set

    var currentEpisodeIndex = 0
        private set

    private var media: Media? = null
    private var currentEpisode: Episode? = null

    private var episodeArr: List<String> = emptyList()
    private var episodes: Map<String, Episode> = emptyMap()

    private var extractor: VideoExtractor? = null

    private val sourceMpvOptions: Map<String, String> = mapOf(
//        "anikoto" to "demuxer-lavf-o=force_mpegts=1,stream-lavf-o=force_mpegts=1"
    )
    private var video: Video? = null

    private var subtitleOverride: Subtitle? = null
    private var loadedMediaKey: String? = null

    var settings = PlayerSettings()
        private set

    private var pendingStartPositionMs: Long = 0L

    private val _isDialogShowing = MutableStateFlow(false)

    val isDialogShowing: StateFlow<Boolean> = _isDialogShowing.asStateFlow()

    private val discordRPC: WebSocketRPC by lazy {
        WebSocketRPC(getApplication())
    }

    private val _attachedPlayerView = MutableStateFlow<MpvVideoPlayer?>(null)

    val attachedPlayerView: StateFlow<MpvVideoPlayer?> = _attachedPlayerView.asStateFlow()

    private var _playbackServiceRef: WeakReference<PlaybackService>? = null

    private val playbackService: PlaybackService?
        get() = _playbackServiceRef?.get()

    private val _bufferingProgress = MutableStateFlow(0f)

    val bufferingProgress: StateFlow<Float> = _bufferingProgress.asStateFlow()

    private var _torrServerServiceRef: WeakReference<TorrServerService>? = null

    private val torrServerService: TorrServerService?
        get() = _torrServerServiceRef?.get()

    private var torrServerBound = false

    private var boundMediaDetailsModel: WeakReference<MediaDetailsViewModel>? = null

    private val loadGuard = AtomicBoolean(false)

    private var pendingEpisode: Episode? = null
    private var currentLoadJob: Job? = null
    private var loadingEpisodeKey: String? = null

    private var pendingMediaSessionActive: Boolean? = null

    private var volumeContentObserver: ContentObserver? = null
    private var volumeObserverThread: HandlerThread? = null

    @Volatile
    private var cachedMaxVolumeSteps = 15

    @Volatile
    private var lastKnownVolumeStep = -1

    private val playbackConnection = object : ServiceConnection {

        override fun onServiceConnected(
            name: ComponentName?, binder: IBinder?
        ) {
            val service = (binder as PlaybackService.LocalBinder).service
            _playbackServiceRef = WeakReference(service)
            cachedMaxVolumeSteps = service.getMaxVolumeStep().coerceAtLeast(1)

            val mediaDetailsModel = boundMediaDetailsModel?.get()
            if (mediaDetailsModel == null) {
                Log.w(
                    "mpv", "Service requested mediaDetailsModel is null"
                )
                return
            }
            setPlayerInstance(service.player)

            service.onNext = { _remoteNextEvent.tryEmit(Unit) }
            service.onPrev = { _remotePreviousEvent.tryEmit(Unit) }
            service.onRemoteControl = { _remoteControlEvent.tryEmit(Unit) }

            pendingMediaSessionActive?.let { active ->
                pendingMediaSessionActive = null
                setMediaSessionActive(active)
            }
        }

        override fun onServiceDisconnected(
            name: ComponentName?
        ) {
            _playbackServiceRef?.clear()
            _playbackServiceRef = null
        }
    }

    private val torrServerConnection = object : ServiceConnection {

        override fun onServiceConnected(
            name: ComponentName?, binder: IBinder?
        ) {
            val service = (binder as TorrServerService.LocalBinder).service

            _torrServerServiceRef = WeakReference(service)

            Log.d(
                "mpv", "Bound to TorrServerService in ViewModel"
            )
        }

        override fun onServiceDisconnected(
            name: ComponentName?
        ) {
            _torrServerServiceRef?.clear()
            _torrServerServiceRef = null

            Log.d(
                "mpv", "TorrServerService disconnected in ViewModel"
            )
        }
    }


    private fun isMagnet(url: String): Boolean =
        url.startsWith("magnet:", ignoreCase = true)

    private fun ensureTorrServer(context: Context) {
        TorrServerService.startOrStop(context, torrentSettings)

        if (!torrServerBound) {
            torrServerBound = context.bindService(
                Intent(context, TorrServerService::class.java),
                torrServerConnection,
                Context.BIND_AUTO_CREATE
            )
        }

        Log.d("mpv", "[PlayerViewModel] TorrServer ensured, bound=$torrServerBound")
    }

    private var windowFocused = true

    fun onWindowFocusChanged(focused: Boolean) {
        windowFocused = focused
        playbackService?.setWindowFocused(focused || !settings.focusPause)
    }

    fun setMediaSessionActive(active: Boolean) {
        val service = playbackService

        if (service != null) {
            Log.d(
                "mpv", "Setting media session active state to: $active"
            )

            service.setSessionActive(active)
            if (active) service.setWindowFocused(windowFocused || !settings.focusPause)
        } else {
            Log.w(
                "mpv", "Cannot toggle media session state; service not bound yet. Queuing request."
            )

            pendingMediaSessionActive = active
        }
    }


    fun bindService(activity: AppCompatActivity, mediaDetailsModel: MediaDetailsViewModel) {
        boundMediaDetailsModel = WeakReference(mediaDetailsModel)

        val playbackIntent = Intent(activity, PlaybackService::class.java)
        activity.bindService(playbackIntent, playbackConnection, Context.BIND_AUTO_CREATE)
    }


    fun unbindService(context: Context) {
        playbackService?.apply {
            onNext = null
            onPrev = null
            onRemoteControl = null
        }

        try {
            context.unbindService(playbackConnection)
        } catch (_: IllegalArgumentException) {
        }

        if (torrServerBound) {
            try {
                context.unbindService(torrServerConnection)
            } catch (_: IllegalArgumentException) {
            }
            torrServerBound = false
            _torrServerServiceRef?.clear()
            _torrServerServiceRef = null
        }

        boundMediaDetailsModel?.clear()
        boundMediaDetailsModel = null
    }

    private fun buildRPCConfig(): WebSocketRPC.RPCConfig {
        val currentMedia = media
        val ep = currentEpisode

        if (currentMedia == null || ep == null) {
            return WebSocketRPC.RPCConfig(
                title = "Saikou",
                episode = "?",
                episodeTitle = "loading peak",
                totalEpisodes = "searching",
                coverUrl = null,
                shareLink = "https://anilist.co/anime/116674"
            )
        }

        return WebSocketRPC.RPCConfig(
            title = currentMedia.userPreferredName,
            episode = ep.number,
            episodeTitle = ep.title?.takeIf { it.isNotBlank() && it != "null" },
            totalEpisodes = currentMedia.anime?.totalEpisodes?.toString(),
            coverUrl = currentMedia.banner ?: currentMedia.cover,
            shareLink = currentMedia.shareLink?.takeIf { it.isNotBlank() } ?: "https://anilist.co/anime/${currentMedia.id}",
            episodeThumbnail = ep.thumb?.url ?: currentMedia.cover ?: currentMedia.banner,
        )
    }

    fun setDialogShowing(showing: Boolean) {
        _isDialogShowing.value = showing
    }

    fun setPlayerInstance(playerInstance: MpvVideoPlayer) {
        clearStateJobs()
        strongPlayer = playerInstance
        _playerRef = WeakReference(playerInstance)
        _attachedPlayerView.value = playerInstance

        stateJobs += viewModelScope.launch {
            Discord.state.collect { settings ->
                if (settings.canShare) discordRPC.ensureConnected() else discordRPC.close()
            }
        }

        setupSystemVolumeSync(playerInstance)

        stateJobs += viewModelScope.launch {
            playerInstance.playbackState.collect { state ->
                _playbackState.value = state

                if (state == PlaybackState.BUFFERING || state == PlaybackState.IDLE || state == PlaybackState.ENDED) {
                    return@collect
                }
                val playingNow = state == PlaybackState.PLAYING
                discordRPC.onPlaybackChanged(playingNow, playerInstance.currentPosition.value)
            }
        }

        stateJobs += viewModelScope.launch {
            playerInstance.isPlaying.collect { isPlaying ->

                _isPlaying.value = isPlaying

                playbackService?.publishState(
                    if (isPlaying) {
                        android.support.v4.media.session.PlaybackStateCompat.STATE_PLAYING
                    } else {
                        android.support.v4.media.session.PlaybackStateCompat.STATE_PAUSED
                    }
                )
            }
        }

        stateJobs += viewModelScope.launch {
            playerInstance.showPausedScreen.collect {
                _showPausedScreen.value = it
            }
        }

        stateJobs += viewModelScope.launch {
            playerInstance.currentPosition.collect {
                _currentPosition.value = it
            }
        }
        stateJobs += viewModelScope.launch {
            playerInstance.mediaLoaded.collect { loaded ->
                _mediaLoaded.value = loaded
            }
        }

        stateJobs += viewModelScope.launch {
            playerInstance.duration.collect {
                _duration.value = it
            }
        }

        stateJobs += viewModelScope.launch {
            playerInstance.playbackSpeed.collect {
                _playbackSpeed.value = it
            }
        }

        stateJobs += viewModelScope.launch {
            playerInstance.audioTracks.collect {
                _audioTracks.value = it
            }
        }

        stateJobs += viewModelScope.launch {
            playerInstance.currentAudioTrack.collect {
                _currentAudioTrack.value = it
            }
        }
        stateJobs += viewModelScope.launch {
            playerInstance.currentChapter.collect {
                _currentChapter.value = it
            }
        }
        stateJobs += viewModelScope.launch {
            playerInstance.chapters.collect {
                _chapters.value = it
            }
        }

        stateJobs += viewModelScope.launch {
            playerInstance.subtitleTracks.collect {
                _subtitleTracks.value = it
            }
        }

        stateJobs += viewModelScope.launch {
            playerInstance.currentSubtitleTrack.collect {
                _currentSubtitleTrack.value = it
            }
        }

        stateJobs += viewModelScope.launch {
            playerInstance.videoTracks.collect {
                _videoTracks.value = it
            }
        }

        stateJobs += viewModelScope.launch {
            playerInstance.currentVideoTrack.collect {
                _currentVideoTrack.value = it
            }
        }

        stateJobs += viewModelScope.launch {
            playerInstance.videoScaleMode.collect {
                _videoScaleMode.value = it
            }
        }

        stateJobs += viewModelScope.launch {
            playerInstance.currentDecoder.collect {
                _currentDecoder.value = it
            }
        }

        stateJobs += viewModelScope.launch {
            playerInstance.audioChannel.collect {
                _audioChannel.value = it
            }
        }

        stateJobs += viewModelScope.launch {
            playerInstance.bufferCacheDuration.collect {
                _bufferCacheDuration.value = it
            }
        }

        stateJobs += viewModelScope.launch {
            playerInstance.bufferingProgress.collect {
                _bufferingProgress.value = it
            }
        }

        stateJobs += viewModelScope.launch {
            playerInstance.duration.collect { dur ->

                if (dur <= 0L) return@collect

                var resolvedPosition = currentPosition.value

                if (pendingStartPositionMs > 0L) {

                    val safeTarget = pendingStartPositionMs

                    pendingStartPositionMs = 0L

                    val remainingMs = dur - safeTarget

                    if (remainingMs >= 60_000L) {
                        resolvedPosition = safeTarget
                        seekTo(safeTarget)
                    } else {
                        seekTo(0L)
                        resolvedPosition = 0L
                    }
                }

                withContext(Dispatchers.Main) {
                    publishUi()
                    playbackService?.updateMetadata(
                        title = media?.userPreferredName ?: media?.nameRomaji ?: media?.name
                        ?: "Unknown",
                        subtitle = "Episode ${currentEpisode?.number ?: ""}",
                        durationMs = dur
                    )
                }

                if (!isTimeStampsLoaded && settings.timeStampsEnabled) {
                    val ep = currentEpisode
                    val currentMedia = media

                    if (ep != null && currentMedia != null) {
                        isTimeStampsLoaded = true
                        loadSkipTimes(
                            currentMedia, ep, dur
                        )
                    }
                }

                discordRPC.onDurationReady(
                    buildRPCConfig(), dur, resolvedPosition
                )
            }
        }
    }


    private fun maxVolumeSteps(): Int {
        return cachedMaxVolumeSteps.coerceAtLeast(1)
    }


    private fun setupSystemVolumeSync(playerInstance: MpvVideoPlayer) {
        val service = playbackService ?: return

        removeVolumeObserver()

        cachedMaxVolumeSteps = service.getMaxVolumeStep().coerceAtLeast(1)

        val thread = HandlerThread("VolumeObserver").apply {
            start()
        }

        volumeObserverThread = thread

        val observer = object : ContentObserver(Handler(thread.looper)) {
            override fun onChange(selfChange: Boolean) {
                syncVolumeFromSystem()
            }
        }

        volumeContentObserver = observer
        service.contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, observer)

        playerInstance.setVolume(100)

        lastKnownVolumeStep = -1
        syncVolumeFromSystem()
    }

    private fun removeVolumeObserver() {
        volumeContentObserver?.let { observer ->

            try {
                playbackService?.contentResolver?.unregisterContentObserver(observer)
            } catch (_: IllegalArgumentException) {
                // Observer wasn't registered.
            }
        }

        volumeContentObserver = null

        volumeObserverThread?.let { thread ->
            thread.quitSafely()
        }

        volumeObserverThread = null
    }

    private fun syncVolumeFromSystem() {
        val service = playbackService ?: return

        val maxSteps = cachedMaxVolumeSteps.coerceAtLeast(1)

        val currentStep = service.getCurrentVolumeStep()

        if (currentStep == lastKnownVolumeStep) {
            return
        }

        lastKnownVolumeStep = currentStep

        val percent = ((currentStep.toFloat() / maxSteps) * 100f).roundToInt()
        _volume.value = percent
    }


    fun systemVolumePercent(): Int = readSystemVolumePercent(getApplication())


    private fun currentSystemStep(): Int =
        playbackService?.getCurrentVolumeStep() ?: lastKnownVolumeStep.coerceAtLeast(0)


    private fun applyStep(step: Int, maxSteps: Int) {
        lastKnownVolumeStep = step
        playbackService?.setVolumeStep(step)

        val percent = ((step.toFloat() / maxSteps) * 100f).roundToInt()
        _volume.value = percent
        _volumeChangeEvent.tryEmit(percent)
    }


    fun setVolume(level: Int) {
        val maxSteps = maxVolumeSteps()
        val step = ((level.coerceIn(0, 100) / 100f) * maxSteps).roundToInt().coerceIn(0, maxSteps)
        if (step == currentSystemStep()) {
            return
        }
        applyStep(step, maxSteps)
    }


    fun adjustVolumeStep(deltaSteps: Int) {
        val maxSteps = maxVolumeSteps()
        val current = currentSystemStep()
        val newStep = (current + deltaSteps).coerceIn(0, maxSteps)

        if (newStep == current) {
            // Still show the slider when the user hits the min/max limit.
            _volumeChangeEvent.tryEmit(((current.toFloat() / maxSteps) * 100f).roundToInt())
            return
        }

        applyStep(newStep, maxSteps)
    }

    fun onSurfaceReady(activity: AppCompatActivity, mediaDetailsModel: MediaDetailsViewModel) {
        if (isDialogShowing.value) {
            Log.d("mpv", "onSurfaceReady: dialog is showing, deferring episode load")
            return
        }

        val targetEpisode =
            mediaDetailsModel.getEpisode().value ?: currentEpisode ?: MediaBridge.initialEpisode ?: episodeArr.getOrNull(currentEpisodeIndex)
                ?.let { episodes[it] }

        if (targetEpisode != null) {
            loadResolvedEpisode(
                targetEpisode, activity, mediaDetailsModel
            )
        }
    }

    fun initializeManager(
        extractedMedia: Media,
        initialSubtitle: Subtitle? = null,
        mediaDetailsModel: MediaDetailsViewModel
    ) {
        media = extractedMedia
        subtitleOverride = initialSubtitle

        settings = loadData("player_settings") ?: PlayerSettings()

        mediaDetailsModel.watchSources = if (extractedMedia.isAdult) {
            HAnimeSources
        } else {
            AnimeSources
        }

        episodes = extractedMedia.anime?.episodes ?: emptyMap()
        episodeArr = episodes.keys.toList()
        currentEpisodeIndex = episodeArr.indexOf(extractedMedia.anime?.selectedEpisode).coerceAtLeast(0)

        mediaDetailsModel.setMedia(
            extractedMedia
        )

        publishUi()
    }

    fun setInitialEpisode(mediaDetailsModel: MediaDetailsViewModel) {
        (MediaBridge.initialEpisode ?: episodeArr.getOrNull(currentEpisodeIndex)?.let { episodes[it] })?.let {
            mediaDetailsModel.setEpisode(
                it, "mpv-init"
            )
        }
    }

    fun handleNextEpisodeClick(activity: AppCompatActivity, mediaDetailsModel: MediaDetailsViewModel): Boolean {
        if (currentEpisodeIndex + 1 < episodeArr.size) {
            updateAnimeProgress()
            openEpisodeSelector(
                currentEpisodeIndex + 1,
                activity,
                mediaDetailsModel
            )
            return true
        } else {
            toast("This is the last Episode!")
            return false
        }
    }

    fun previousEpisode(activity: AppCompatActivity, mediaDetailsModel: MediaDetailsViewModel) {
        if (currentEpisodeIndex > 0) {
            openEpisodeSelector(currentEpisodeIndex - 1, activity, mediaDetailsModel)
        } else {
            toast("This is the first Episode!")
        }
    }

    fun handleSourceClick(activity: AppCompatActivity, mediaDetailsModel: MediaDetailsViewModel) {
        val currentMedia = media ?: return
        val episodeNumber = episodeArr.getOrNull(currentEpisodeIndex) ?: return
        pause(showPausedScreen = false)
        mediaDetailsModel.onEpisodeClick(currentMedia, episodeNumber, activity.supportFragmentManager,
            launch = false, chooseServer = true)
    }


    fun loadResolvedEpisode(
        ep: Episode,
        activity: AppCompatActivity,
        mediaDetailsModel: MediaDetailsViewModel
    ) {
        val currentMedia = media ?: return

        if (!loadGuard.compareAndSet(false, true)) {
            Log.d("mpv", "[PlayerViewModel] Load already in progress - queueing episode ${ep.number}")
            pendingEpisode = ep
            return
        }

        var coroutineStarted = false

        try {
            val targetIndex = episodeArr.indexOf(ep.number)
            if (targetIndex == -1) {
                Log.w("mpv", "[PlayerViewModel] Episode ${ep.number} not found in episodeArr")
                return
            }

            val preferredServer = mediaDetailsModel.loadSelected(currentMedia).server

            val resolvedExtractor = ep.extractors?.find {
                it.server.name == ep.selectedExtractor
            } ?: ep.extractors?.find {
                it.server.name == preferredServer
            }

            if (resolvedExtractor == null) {
                Log.e("mpv", "[PlayerViewModel] No extractor found for episode ${ep.number}")
                return
            }

            val resolvedVideo = resolvedExtractor.videos.getOrNull(ep.selectedVideo)
            if (resolvedVideo == null) {
                Log.e("mpv", "[PlayerViewModel] No video found for episode ${ep.number}")
                return
            }

            val newMediaKey =
                "${ep.number}|${resolvedExtractor.server.name}|" +
                        "${ep.selectedVideo}|${resolvedVideo.file.url}|" +
                        "${ep.selectedSubtitle}"

            if (newMediaKey == loadedMediaKey) {
                Log.d("mpv", "[PlayerViewModel] Episode ${ep.number} is already loaded")
                publishUi()
                return
            }

            if (newMediaKey == loadingEpisodeKey) {
                Log.d("mpv", "[PlayerViewModel] Episode ${ep.number} is already loading")
                return
            }

            if (loadingEpisodeKey != null && loadingEpisodeKey != newMediaKey) {
                Log.d("mpv", "[PlayerViewModel] Another episode is loading - queueing ${ep.number}")
                pendingEpisode = ep
                return
            }

            loadingEpisodeKey = newMediaKey
            loadedMediaKey = null

            _playbackState.value = PlaybackState.BUFFERING
            _isPlaying.value = false
            _currentPosition.value = 0L
            _duration.value = 0L
            _bufferingProgress.value = 0f

            _audioTracks.value = emptyList()
            _subtitleTracks.value = emptyList()
            _videoTracks.value = emptyList()
            _chapters.value = emptyList()
            _currentChapter.value = null

            _audioTracks.value = emptyList()
            _subtitleTracks.value = emptyList()
            _videoTracks.value = emptyList()
            _currentAudioTrack.value = loadingAudioTrack
            _currentSubtitleTrack.value = defaultSubtitleTrack
            _currentVideoTrack.value = loadingVideoTrack
            _skipStamps.value = emptyList()

            isTimeStampsLoaded = false
            _mediaLoaded.value = false

            currentEpisodeIndex = targetIndex
            currentEpisode = ep

            discordRPC.updateEpisode(buildRPCConfig(), isCurrentlyPlaying = false)
            currentMedia.anime?.selectedEpisode = ep.number
            mediaDetailsModel.setMedia(currentMedia)

            Log.d("mpv", "[PlayerViewModel] Stopping previous playback before loading episode ${ep.number}")
            playbackService?.cancelFocusResume()
            player?.stop()

            val isTorrent = isMagnet(resolvedVideo.file.url)
            if (isTorrent) {
                ensureTorrServer(activity)
            }

            coroutineStarted = true
            currentLoadJob = viewModelScope.launch(Dispatchers.IO) {
                var stillDeferred = false

                try {
                    Log.d("mpv", "[PlayerViewModel] Starting load coroutine for episode ${ep.number}, key=$newMediaKey")

                    extractor?.onVideoStopped(video)
                    extractor = resolvedExtractor
                    video = resolvedVideo
                    resolvedExtractor.onVideoPlayed(resolvedVideo)
                    if (!currentMedia.offline) saveContinueState(currentMedia, ep)

                    val startPosition = loadData<Long>("${currentMedia.id}_${ep.number}", activity) ?: 0L
                    val headers = resolvedVideo.file.headers

                    val externalAudio = resolvedExtractor.audioTracks.map {
                        ExternalAudio(it.url, language = it.language, headers = headers)
                    }
                    val externalSubs = resolvedExtractor.subtitles.map { sub ->
                        ExternalSubtitle(
                            url = sub.file.url,
                            headers = sub.headers ?: sub.file.headers,
                            language = sub.language
                        )
                    }

                    val playbackUrl: String
                    if (isTorrent) {
                        val service = withTimeoutOrNull(5000L) {
                            while (torrServerService == null) delay(50)
                            torrServerService
                        }
                        if (service == null) {
                            Log.e("TorrServer", "[PlayerViewModel] TorrServerService not bound")
                            withContext(Dispatchers.Main) { snackString("Torrent service failed to start") }
                            return@launch
                        }

                        startTorrentStatsMonitoring()
                        val showTitle = currentMedia.userPreferredName

                        val streamUrl = service.resolveStreamUrl(
                            magnetOrUrl = resolvedVideo.file.url,
                            title = showTitle
                        )
                        if (streamUrl == null) {
                            Log.e("TorrServer", "[PlayerViewModel] Failed to resolve torrent for episode ${ep.number}")
                            stopTorrentStatsMonitoring()
                            withContext(Dispatchers.Main) { snackString(service.getLastStartError() ?: "Failed to resolve torrent") }
                            return@launch
                        }
                        playbackUrl = streamUrl
                    } else {
                        playbackUrl = resolvedVideo.file.url
                    }

                    if (loadingEpisodeKey != newMediaKey) {
                        Log.d("mpv", "[PlayerViewModel] Load became stale before loadMedia: $newMediaKey")
                        return@launch
                    }

                    val perFileOptions = perFileOptionsFor(currentMedia, mediaDetailsModel)
                    pendingStartPositionMs = startPosition

                    Log.d("mpv", "[PlayerViewModel] Calling loadMedia for episode ${ep.number}")

                    val loadSucceeded = loadMedia(
                        playbackUrl,
                        headers,
                        startPosition,
                        externalAudio,
                        externalSubs,
                        perFileOptions
                    )

                    Log.d("mpv", "[PlayerViewModel] loadMedia returned $loadSucceeded for episode ${ep.number}")

                    if (loadSucceeded) {
                        loadedMediaKey = newMediaKey
                        loadingEpisodeKey = null
                    } else if (player?.isShutdownInFlight == true) {
                        Log.d(
                            "mpv",
                            "[PlayerViewModel] loadMedia for episode ${ep.number} continues via async player reinit"
                        )
                        loadedMediaKey = newMediaKey
                        loadingEpisodeKey = null
                    } else if (!isPlayerAttached) {
                        Log.d("mpv", "[PlayerViewModel] Load deferred for episode ${ep.number}; holding key")
                        stillDeferred = true
                    } else {
                        pendingStartPositionMs = 0L
                        loadingEpisodeKey = null
                        Log.e("mpv", "[PlayerViewModel] Failed to load media for episode ${ep.number}")
                    }

                    withContext(Dispatchers.Main) {
                        publishUi()

                        if (loadSucceeded) {
                            playbackService?.updateMetadata(
                                title = currentMedia.userPreferredName,
                                subtitle = "Episode ${ep.number}",
                                durationMs = _duration.value
                            )
                        }
                    }


                } catch (e: Exception) {
                    Log.e("mpv", "[PlayerViewModel] Error loading episode ${ep.number}", e)
                    withContext(Dispatchers.Main) {
                        snackString("Error loading episode: ${e.message}")
                    }
                } finally {
                    currentLoadJob = null

                    if (stillDeferred) {
                        Log.d("mpv", "[PlayerViewModel] Guard held for deferred load of episode ${ep.number}")
                    } else {
                        if (loadingEpisodeKey == newMediaKey) {
                            loadingEpisodeKey = null
                        }

                        val nextEp = pendingEpisode
                        pendingEpisode = null
                        loadGuard.set(false)

                        if (nextEp != null) {
                            Log.d("mpv", "[PlayerViewModel] Queued episode ${nextEp.number} will be loaded next")
                            loadResolvedEpisode(nextEp, activity, mediaDetailsModel)
                        } else {
                            Log.d("mpv", "[PlayerViewModel] Episode ${ep.number} load complete")
                        }
                    }
                }
            }

        } finally {
            if (!coroutineStarted) {
                val nextEp = pendingEpisode
                pendingEpisode = null
                loadGuard.set(false)

                if (nextEp != null) {
                    Log.d("mpv", "[PlayerViewModel] Queued episode ${nextEp.number} will be loaded next")
                    loadResolvedEpisode(nextEp, activity, mediaDetailsModel)
                }
            }
        }
    }


    fun loadSkipTimes(media: Media, episode: Episode, durationMs: Long) {
        if (media.offline) return
        viewModelScope.launch(Dispatchers.IO) {

            if (chapters.value.size > 1) {
                Log.d("SkipTimes", "Found ${chapters.value.size} chapters, skipping skip-time fetch")
                return@launch
            }

            val episodeNumber = episode.number.trim().toIntOrNull()
            val isMovie = media.format == "MOVIE"

            var result: List<PlayerRepository.SkipInterval>? = null

            val malId = media.idMAL

            if (malId != null && episodeNumber != null) {
                Log.d(
                    "SkipTimes",
                    "Fetching from AniSkip (primary): malId=$malId, episode=$episodeNumber, durationSec=${durationMs / 1000}"
                )

                result = repository.fetchAniSkipTimes(
                    malId, episodeNumber, durationMs / 1000
                ).also { res ->
                    Log.d("SkipTimes", "AniSkip result: $res")
                }
            }

            if (result.isNullOrEmpty() && settings.useAlternativeTimestampProvider) {
                val tmdbId = media.idTMDB?.toIntOrNull()

                if (tmdbId != null) {
                    val seasonParam = if (isMovie) null else episode.seasonNumber
                    val episodeParam = if (isMovie) null else episode.seasonEpisodeNumber

                    Log.d(
                        "SkipTimes",
                        "Fetching from TheIntroDB (fallback): tmdbId=$tmdbId, isMovie=$isMovie, season=$seasonParam, episode=$episodeParam, durationMs=$durationMs"
                    )

                    result = TheMovieDatabase.fetchSkipTimes(
                        tmdbId = tmdbId,
                        season = seasonParam,
                        episode = episodeParam,
                        durationMs = durationMs
                    ).also {
                        Log.d("SkipTimes", "TheIntroDB fallback result: $it")
                    }
                }
            }

            if (!result.isNullOrEmpty()) {
                Log.d("SkipTimes", "Final skip stamps applied: $result")
                _skipStamps.value = result
            } else {
                Log.d(
                    "SkipTimes",
                    "No skip times found from any source, resetting isTimeStampsLoaded"
                )
                isTimeStampsLoaded = false
            }
        }
    }

    fun startTorrentStatsMonitoring() {
        val service = torrServerService ?: return
        torrentStatsJob?.cancel()
        _torrentStats.value = service.getStats()
        torrentStatsJob = viewModelScope.launch {
            service.controller?.stats?.collect { stats ->
                _torrentStats.value = stats
            }
        }
    }

    fun stopTorrentStatsMonitoring() {
        torrentStatsJob?.cancel()
        torrentStatsJob = null
        _torrentStats.value = null
    }

    fun saveCurrentPosition() {
        val currentMedia = media ?: return
        val episodeNumber = currentEpisode?.number ?: currentMedia.anime?.selectedEpisode ?: return

        val key = "${currentMedia.id}_$episodeNumber"
        saveData(key, currentPosition.value, getApplication())
        if (duration.value > 0L) saveData("${key}_max", duration.value, getApplication())
    }

    fun release(mediaDetailsModel: MediaDetailsViewModel) {
        stopTorrentStatsMonitoring()
        val currentMedia = media
        val fallbackEpisode = currentEpisode?.number ?: currentMedia?.anime?.selectedEpisode
        if (currentMedia != null && fallbackEpisode != null) {
            currentMedia.anime?.selectedEpisode = fallbackEpisode

            mediaDetailsModel.setMedia(
                currentMedia
            )
        }

        viewModelScope.launch(Dispatchers.IO) {
            extractor?.onVideoStopped(video)
        }
    }

    private fun openEpisodeSelector(
        index: Int, activity: AppCompatActivity, mediaDetailsModel: MediaDetailsViewModel
    ) {
        val currentMedia = media ?: return
        if (index !in episodeArr.indices) {
            return
        }

        saveCurrentPosition()
        val targetEpisodeNumber = episodeArr[index]

        if (currentMedia.offline) {
            currentMedia.anime?.selectedEpisode = targetEpisodeNumber
            mediaDetailsModel.setEpisode(episodes[targetEpisodeNumber], "offline")
            return
        }
        episodes[targetEpisodeNumber]?.downloadedCopy(currentMedia.id)?.let { local ->
            currentMedia.anime?.selectedEpisode = targetEpisodeNumber
            mediaDetailsModel.setEpisode(local, "download")
            return
        }
        mediaDetailsModel.epChanged.postValue(false)

        mediaDetailsModel.onEpisodeClick(
            currentMedia, targetEpisodeNumber, activity.supportFragmentManager, launch = false
        )

        pause(showPausedScreen = false)
    }

    private fun saveContinueState(currentMedia: Media, ep: Episode) {
        saveData("${currentMedia.id}_current_ep", ep.number, getApplication())
        val continueSet =
            loadData<MutableSet<Int>>("continue_ANIME", getApplication()) ?: mutableSetOf()

        continueSet.remove(currentMedia.id)
        continueSet.add(currentMedia.id)
        saveData(
            "continue_ANIME", continueSet
        )
    }

    private fun publishUi() {
        val current =
            episodeArr.getOrNull(currentEpisodeIndex)?.let { episodes[it] } ?: currentEpisode

        val builtEpisodeTitle = current?.let { ep ->

            val title = ep.title?.takeIf {
                it.isNotBlank() && it != "null"
            }
            val number = ep.number
            when {
                title == null -> "Episode $number"
                title.contains(
                    "episode", ignoreCase = true
                ) -> title

                else -> "Episode $number: $title"
            }
        } ?: ""

        val state = PlayerEpisodeUiState(
            mainTitle = media?.let { it.userPreferredName }
                ?: "Unknown",
            episodeTitle = builtEpisodeTitle,
            description = currentEpisode?.desc,
            episodeTitles = episodeArr.mapNotNull { episodes[it]?.number },
            currentEpisodeIndex = currentEpisodeIndex,
            hasNextEpisode = currentEpisodeIndex + 1 < episodeArr.size,
            hasPreviousEpisode = currentEpisodeIndex > 0,
            backdropUrl = media?.anime?.tmdbBackdrop,
            logo = media?.anime?.tmdbLogo
        )
        if (Looper.myLooper() == Looper.getMainLooper()) {
            _uiState.value = state
        } else {
            viewModelScope.launch(Dispatchers.Main) {
                _uiState.value = state
            }
        }
    }

    /**
     * Returns the per-file mpv loadfile options for the source the current media
     * was launched from, or null if that source has no special options.
     */
    private fun perFileOptionsFor(
        media: Media?,
        mediaDetailsModel: MediaDetailsViewModel
    ): String? {
        val index = media?.selected?.source ?: return null
        val sources = mediaDetailsModel.watchSources ?: return null

        val parser = try {
            sources[index]
        } catch (_: Exception) {
            return null
        }

        return sourceMpvOptions[parser.saveName]
    }


    fun loadMedia(
        videoUrl: String,
        headers: Map<String, String> = emptyMap(),
        startPositionMs: Long = 0L,
        audioTracks: List<ExternalAudio> = emptyList(),
        subtitles: List<ExternalSubtitle> = emptyList(),
        perFileOptions: String? = null
    ): Boolean {
        val playerInstance = player
        if (playerInstance == null) {
            Log.w("mpv", "[PlayerViewModel] loadMedia failed – player is null")
            return false
        }

        return playerInstance.loadMedia(videoUrl, headers, startPositionMs, audioTracks, subtitles, perFileOptions)
    }


    fun pause(showPausedScreen: Boolean = false) {
        saveCurrentPosition()
        playbackService?.cancelFocusResume()
        player?.pause(showPausedScreen)
    }

    fun play() {
        playbackService?.cancelFocusResume()
        player?.play()
    }

    fun stop() {
        saveCurrentPosition()
        playbackService?.cancelFocusResume()
        player?.stop()
    }

    fun seekToChapter(index: Int) {
        player?.seekToChapter(index)
    }

    fun seekTo(positionMs: Long) {
        player?.seekTo(positionMs)
    }

    fun selectSubtitleTrack(trackId: Int) {
        player?.selectSubtitleTrack(trackId)
    }

    fun selectAudioTrack(trackId: Int) {
        player?.selectAudioTrack(trackId)
    }

    fun selectVideoTrack(trackId: Int) {
        player?.selectVideoTrack(trackId)
    }

    fun setDecoder(decoder: Decoder) {
        player?.setDecoder(decoder)
    }

    fun setAudioChannel(channel: AudioChannels) {
        player?.setAudioChannel(channel)
    }

    fun setVideoScaleMode(mode: VideoScaleMode) {
        player?.setVideoScaleMode(mode)
        _videoScaleMode.value = mode
    }

    fun setPlaybackSpeed(speed: Float) {
        player?.setPlaybackSpeed(speed)
    }

    fun setExternalSubtitles(subs: List<ExternalSubtitle>) {
        player?.setExternalSubtitles(subs)
    }

    fun detachPlayerState() {
        clearStateJobs()
        timestampCollectionJob?.cancel()
        removeVolumeObserver()
        strongPlayer = null
        _playerRef?.clear()
        _playerRef = null
        _attachedPlayerView.value = null
    }

    fun exitPlayback() {
        saveCurrentPosition()
        updateAnimeProgress()
        torrServerService?.releaseStream()
        stopTorrentStatsMonitoring()
        playbackService?.teardown()
        _playbackServiceRef?.clear()
        _playbackServiceRef = null
    }

    fun releasePlayer(mediaDetailsModel: MediaDetailsViewModel) {
        clearStateJobs()
        timestampCollectionJob?.cancel()
        removeVolumeObserver()
        release(mediaDetailsModel)
        discordRPC.close()
        torrServerService?.releaseStream()
        stopTorrentStatsMonitoring()
        player?.release()
        _playbackState.value = PlaybackState.ENDED
        _isPlaying.value = false
        _showPausedScreen.value = false
        _currentPosition.value = 0L
        _duration.value = 0L
        _audioTracks.value = emptyList()
        _subtitleTracks.value = emptyList()
        _videoTracks.value = emptyList()
        _currentAudioTrack.value = loadingAudioTrack
        _currentVideoTrack.value = loadingVideoTrack
        _currentSubtitleTrack.value = defaultSubtitleTrack
        _skipStamps.value = emptyList()
        isTimeStampsLoaded = false
        pendingStartPositionMs = 0L
        strongPlayer = null
        _playerRef?.clear()
        _playerRef = null
        _attachedPlayerView.value = null
        _mediaLoaded.value = false

        _videoTracks.value = emptyList()
        _chapters.value = emptyList()
        _currentChapter.value = null
    }

    override fun onCleared() {
        discordRPC.close()
        torrServerService?.releaseStream()
        removeVolumeObserver()
        super.onCleared()
    }

    private fun clearStateJobs() {
        stateJobs.forEach { it.cancel() }
        stateJobs.clear()
    }

    private fun updateAnimeProgress() {
        val dur = duration.value
        if (dur <= 0L) {
            return
        }

        val ratio = currentPosition.value.toDouble() / dur.toDouble()
        if (ratio <= settings.watchPercentage || Anilist.userid == null) {
            return
        }

        val currentMedia = media ?: return
        val epNumber = (currentEpisode ?: episodeArr.getOrNull(currentEpisodeIndex)
            ?.let { episodes[it] })?.number ?: return

        if (loadData<Boolean>("${media?.id}_save_progress") != false && if (media?.isAdult == true) {
                settings.updateForH
            } else {
                true
            }
        ) {
            if (!currentMedia.offline) updateProgress(currentMedia, epNumber)
        }
    }

    fun destroyViewModel(mediaDetailsModel: MediaDetailsViewModel) {
        release(mediaDetailsModel)
        discordRPC.close()
        detachPlayerState()
    }

    fun onActivityResumed() {
        discordRPC.ensureConnected()
        lastKnownVolumeStep = -1
        syncVolumeFromSystem()
    }


    private fun readSystemVolumePercent(context: Context): Int {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        return ((cur.toFloat() / max) * 100f).roundToInt()
    }
}
