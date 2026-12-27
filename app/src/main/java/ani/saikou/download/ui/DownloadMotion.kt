package ani.saikou.download.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier

internal val LocalDownloadMotion = staticCompositionLocalOf { DownloadMotion(1f) }

internal class DownloadMotion(speed: Float) {
    val short = (170 * speed).toInt()
    val normal = (300 * speed).toInt()

    fun page(forward: Boolean): ContentTransform {
        if (normal == 0) return EnterTransition.None togetherWith ExitTransition.None
        val direction = if (forward) 1 else -1
        return (fadeIn(tween(normal)) + slideInHorizontally(tween(normal)) { direction * it / 5 }) togetherWith
            (fadeOut(tween(short)) + slideOutHorizontally(tween(normal)) { -direction * it / 5 })
    }

}

internal fun LazyGridItemScope.itemMotion(motion: DownloadMotion): Modifier =
    if (motion.normal == 0) Modifier else Modifier.animateItem(
        fadeInSpec = tween(motion.short), placementSpec = tween(motion.normal), fadeOutSpec = tween(motion.short)
    )
