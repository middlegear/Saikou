package ani.saikou.compose

import android.animation.ValueAnimator
import android.view.animation.OvershootInterpolator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import ani.saikou.settings.UserInterfaceSettings

private val cardOvershoot = Easing(OvershootInterpolator(1.4f)::getInterpolation)

@Composable
internal fun LazyGridState.visibleRows(): State<IntRange> = remember(this) {
    derivedStateOf(structuralEqualityPolicy()) {
        val items = layoutInfo.visibleItemsInfo
        if (items.isEmpty()) IntRange.EMPTY else items.first().index..items.last().index
    }
}

@Composable
internal fun LazyListState.visibleRows(): State<IntRange> = remember(this) {
    derivedStateOf(structuralEqualityPolicy()) {
        val items = layoutInfo.visibleItemsInfo
        if (items.isEmpty()) IntRange.EMPTY else items.first().index..items.last().index
    }
}

/** Start at the viewport edge, not when a lazy list precomposes a future row. */
@Composable
internal fun Modifier.mediaEntrance(
    settings: UserInterfaceSettings,
    id: Int,
    index: Int,
    rows: State<IntRange>
): Modifier {
    if (!settings.layoutAnimations || settings.animationSpeed <= 0f ||
        !ValueAnimator.areAnimatorsEnabled()
    ) return this
    val visible by remember(rows, index) {
        derivedStateOf(structuralEqualityPolicy()) { index in rows.value }
    }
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
