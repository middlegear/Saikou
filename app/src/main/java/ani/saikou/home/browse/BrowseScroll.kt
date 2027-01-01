package ani.saikou.home.browse

import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.saikou.settings.UserInterfaceSettings

internal fun RecyclerView.bindBrowseScroll(
    button: View,
    settings: UserInterfaceSettings,
    loadMore: () -> Unit
) {
    val layout = LinearLayoutManager(context)
    layoutManager = layout
    val animated = settings.layoutAnimations && settings.animationSpeed > 0f
    val duration = (190 * settings.animationSpeed).toLong()
    val easing = DecelerateInterpolator()
    var shown = false
    button.visibility = View.GONE
    button.alpha = 0f
    button.scaleX = .8f
    button.scaleY = .8f
    button.setOnClickListener {
        stopScroll()
        if (!animated) scrollToPosition(0)
        else {
            if (layout.findFirstVisibleItemPosition() > 5) layout.scrollToPositionWithOffset(4, 0)
            smoothScrollToPosition(0)
        }
    }
    addOnScrollListener(object : RecyclerView.OnScrollListener() {
        override fun onScrolled(view: RecyclerView, dx: Int, dy: Int) {
            if (dy >= 0 && layout.findLastVisibleItemPosition() >= layout.itemCount - 3) loadMore()
            val show = view.canScrollVertically(-1)
            if (shown == show) return
            shown = show
            button.animate().cancel()
            button.isClickable = show
            val scale = if (show) 1f else .8f
            if (show) button.visibility = View.VISIBLE
            button.animate().alpha(if (show) 1f else 0f).scaleX(scale).scaleY(scale)
                .setInterpolator(easing).setDuration(if (animated) duration else 0L)
                .withEndAction { if (!shown) button.visibility = View.GONE }
                .start()
        }
    })
}
