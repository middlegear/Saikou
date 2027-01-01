package ani.saikou.compose

import android.animation.ValueAnimator
import android.view.animation.OvershootInterpolator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import ani.saikou.settings.UserInterfaceSettings

private val cardOvershoot = Easing(OvershootInterpolator(1.4f)::getInterpolation)

/** Start at the viewport edge, not when a lazy list precomposes a future row. */
@Composable
internal fun Modifier.mediaEntrance(
    settings: UserInterfaceSettings,
    id: Int,
    inViewport: () -> Boolean
): Modifier {
    if (!settings.layoutAnimations || settings.animationSpeed <= 0f ||
        !ValueAnimator.areAnimatorsEnabled()
    ) return this
    val visible by remember(id) { derivedStateOf(inViewport) }
    val scale = remember(id) { Animatable(0f) }
    LaunchedEffect(visible, scale) {
        if (visible) {
            scale.animateTo(1f, tween((150 * settings.animationSpeed).toInt(), easing = cardOvershoot))
        } else {
            scale.snapTo(0f)
        }
    }
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }
}
