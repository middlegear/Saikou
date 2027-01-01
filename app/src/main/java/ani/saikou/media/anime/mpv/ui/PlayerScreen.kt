package ani.saikou.media.anime.mpv.ui

import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import ani.saikou.media.anime.mpv.PlaybackState
import ani.saikou.media.anime.mpv.PlayerEpisodeUiState
import ani.saikou.media.anime.mpv.PlayerScreenActions
import ani.saikou.media.anime.mpv.PlayerViewModel
import ani.saikou.media.anime.mpv.ui.components.PlayerControlsLayout
import ani.saikou.media.anime.mpv.ui.components.backdrops.LoadingScreen
import ani.saikou.media.anime.mpv.ui.components.backdrops.PausedScreen
import ani.saikou.media.details.MediaDetailsViewModel
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

private const val TAG = "mpv_ui"

private tailrec fun Context.findActivity(): AppCompatActivity? = when (this) {
    is AppCompatActivity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    episodeUiState: PlayerEpisodeUiState,
    mediaDetailsModel: MediaDetailsViewModel,
    actions: PlayerScreenActions
) {
    var isControlsLocked by remember { mutableStateOf(false) }
    val isDialogShowing by viewModel.isDialogShowing.collectAsState()
    val attachedPlayer by viewModel.attachedPlayerView.collectAsState()
    val bufferProgress by viewModel.bufferingProgress.collectAsState()
    val torrentStats by viewModel.torrentStats.collectAsState()
    val isMediaLoaded by viewModel.mediaLoaded.collectAsState()

    val isPaused by viewModel.showPausedScreen.collectAsState()


    var shouldShowPausedScreen by remember { mutableStateOf(false) }
    var pauseDismissCount by remember { mutableIntStateOf(0) }

    LaunchedEffect(isPaused, pauseDismissCount) {
        if (isPaused) {
            shouldShowPausedScreen = false
            delay(40.seconds)
            shouldShowPausedScreen = true
        } else {
            shouldShowPausedScreen = false
            pauseDismissCount = 0
        }
    }

    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }

    val showCustomLoadingScreen = viewModel.settings.customLoadingScreen

    val playbackState by viewModel.playbackState.collectAsState()
    val isPlayerReady = isMediaLoaded || playbackState == PlaybackState.RETRY

    val hasArtwork = !episodeUiState.backdropUrl.isNullOrEmpty() &&
            !episodeUiState.logo.isNullOrEmpty()

    val showArtworkLoadingScreen = showCustomLoadingScreen && hasArtwork && !isPlayerReady

    val logoUrl = episodeUiState.logo
    val title = episodeUiState.episodeTitle
    val description = episodeUiState.description

    val hasAllPausedParams = !logoUrl.isNullOrEmpty() &&
            title.isNotEmpty() &&
            !description.isNullOrEmpty()

    val showPausedScreen = shouldShowPausedScreen && showCustomLoadingScreen && hasAllPausedParams

    Box(
        modifier = Modifier
            .fillMaxSize()
            .consumeWindowInsets(WindowInsets.navigationBars)
            .consumeWindowInsets(WindowInsets.statusBars)
    ) {

        val playerView = attachedPlayer
        if (playerView != null) {

            val ready by playerView.playerReady.collectAsState()

            LaunchedEffect(playerView, ready) {
                if (ready && activity != null) {
                    Log.d(TAG, "Player ready, calling onSurfaceReady")
                    viewModel.onSurfaceReady(activity, mediaDetailsModel)
                }
            }

            AndroidView(
                factory = {
                    (playerView.parent as? ViewGroup)?.removeView(playerView)
                    playerView
                },
                update = { _ -> },
                modifier = Modifier.fillMaxSize()
            )
            val frame by playerView.recoveryFrame.collectAsState()
            frame?.let {
                Image(it.asImageBitmap(), contentDescription = null,
                    modifier = Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
            }
        }

        // 1. Artwork Backdrop Overlay Layer (Loading)
        AnimatedVisibility(
            visible = showArtworkLoadingScreen,
            enter = fadeIn(animationSpec = tween(200)),
            exit = fadeOut(animationSpec = tween(200)),
            modifier = Modifier.fillMaxSize()
        ) {
            LoadingScreen(
                backdropUrl = episodeUiState.backdropUrl,
                progress = bufferProgress,
                stats = torrentStats,
                logoUrl = episodeUiState.logo,
                isTorrentEnabled = viewModel.torrentSettings.enableTorrentServer,
                metricsEnabled = viewModel.torrentSettings.enableStatics
            )
        }

        // 2. UI Controls Layer (Hidden when PausedScreen is active)
        if (!isDialogShowing) {
            AnimatedVisibility(
                visible = (isPlayerReady || !showCustomLoadingScreen || !hasArtwork) && !showPausedScreen,
                enter = fadeIn(animationSpec = tween(250)),
                exit = fadeOut(animationSpec = tween(250))
            ) {
                Box(modifier = Modifier.fillMaxSize()) {

                    PlayerControlsLayout(
                        viewModel = viewModel,
                        episodeUi = episodeUiState,
                        isControlsLocked = isControlsLocked,
                        onLockChanged = { isControlsLocked = it },
                        actions = actions,
                        activity = activity
                    )

                    AnimatedVisibility(
                        visible = isControlsLocked,
                        enter = fadeIn(animationSpec = tween(durationMillis = 350)),
                        exit = fadeOut(animationSpec = tween(durationMillis = 350))
                    ) {
                        var isUnlockButtonVisible by remember { mutableStateOf(true) }

                        LaunchedEffect(isUnlockButtonVisible) {
                            if (isUnlockButtonVisible) {
                                delay(4000.milliseconds)
                                isUnlockButtonVisible = false
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    isUnlockButtonVisible = !isUnlockButtonVisible
                                }
                        ) {
                            AnimatedVisibility(
                                visible = isUnlockButtonVisible,
                                enter = fadeIn(),
                                exit = fadeOut(),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 24.dp, end = 24.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = Color.Black.copy(alpha = 0.5f),
                                    modifier = Modifier.size(56.dp)
                                ) {
                                    IconButton(
                                        onClick = { isControlsLocked = false },
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Lock,
                                            contentDescription = "Toggle Screen Lock",
                                            tint = Color.White
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. Paused Screen Overlay Layer (Clicking dismisses controls & restarts timer if still paused)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (showPausedScreen) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            // Dismisses paused screen and restarts the 20s pause countdown timer
                            pauseDismissCount++
                        }
                    } else {
                        Modifier
                    }
                )
        ) {
            PausedScreen(
                isVisible = showPausedScreen,
                logoUrl = logoUrl,
                title = title,
                description = description
            )
        }
    }
}
