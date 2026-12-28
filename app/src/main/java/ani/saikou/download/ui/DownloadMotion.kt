package ani.saikou.download.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.runtime.staticCompositionLocalOf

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
