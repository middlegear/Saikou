package ani.saikou.home.browse

import android.view.View
import androidx.core.view.doOnPreDraw
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import ani.saikou.R
import com.flaviofaria.kenburnsview.KenBurnsView
import ani.saikou.MediaPageTransformer
import ani.saikou.setAnimation
import ani.saikou.media.components.MediaAdaptor
import ani.saikou.settings.UserInterfaceSettings

/** Only the visible, idle pager owns a pending advance. */
internal class TrendingCarousel(
    private val owner: LifecycleOwner,
    private val settings: UserInterfaceSettings
) : ViewPager2.OnPageChangeCallback(), DefaultLifecycleObserver, View.OnAttachStateChangeListener {
    private var pager: ViewPager2? = null
    private var resumed = false
    private val advance = Runnable {
        val view = pager ?: return@Runnable
        if (resumed && view.isShown && view.scrollState == ViewPager2.SCROLL_STATE_IDLE) {
            view.setCurrentItem(view.currentItem + 1, true)
        }
    }
    private val settle = Runnable {
        val view = pager ?: return@Runnable
        if (view.scrollState != ViewPager2.SCROLL_STATE_IDLE) return@Runnable
        updateBanners(view)
        val count = (view.adapter?.itemCount ?: 0) / 3
        if (count < 2) return@Runnable
        // Return to the identical middle copy after a swipe into either outer copy.
        val center = count + view.currentItem % count
        if (view.currentItem != center) view.setCurrentItem(center, false)
        if (resumed && settings.bannerAnimations && settings.animationSpeed > 0f) {
            view.removeCallbacks(advance)
            view.postDelayed(advance, 4000)
        }
    }

    fun bind(view: ViewPager2, adapter: MediaAdaptor) {
        if (pager !== view) {
            release()
            pager = view
            view.getChildAt(0).overScrollMode = View.OVER_SCROLL_NEVER
            view.offscreenPageLimit = 1
            if (settings.layoutAnimations && settings.animationSpeed > 0f) view.setPageTransformer(MediaPageTransformer())
            view.registerOnPageChangeCallback(this)
            view.addOnAttachStateChangeListener(this)
            owner.lifecycle.addObserver(this)
        }
        view.adapter = adapter
        view.setCurrentItem(adapter.itemCount / 3, false)
        // The first trending result can arrive after the tab's entrance has finished.
        view.doOnPreDraw {
            if (!resumed || view.adapter !== adapter || !android.animation.ValueAnimator.areAnimatorsEnabled()) return@doOnPreDraw
            val pages = view.getChildAt(0) as? RecyclerView ?: return@doOnPreDraw
            val card = pages.findViewHolderForAdapterPosition(view.currentItem)?.itemView ?: return@doOnPreDraw
            if (card.animation == null) setAnimation(card, settings, duration = 260)
        }
        schedule()
    }

    private fun updateBanners(view: ViewPager2) {
        if (!settings.bannerAnimations) return
        val pages = view.getChildAt(0) as? RecyclerView ?: return
        for (index in 0 until pages.childCount) {
            val page = pages.getChildAt(index)
            val banner = page.findViewById<KenBurnsView>(R.id.itemCompactBanner) ?: continue
            if (resumed && view.isShown && settings.animationSpeed > 0f &&
                pages.getChildAdapterPosition(page) == view.currentItem) banner.resume()
            else banner.pause()
        }
    }

    private fun schedule() {
        val view = pager ?: return
        view.removeCallbacks(advance)
        view.removeCallbacks(settle)
        if (view.isAttachedToWindow && view.scrollState == ViewPager2.SCROLL_STATE_IDLE) view.post(settle)
    }

    override fun onPageScrollStateChanged(state: Int) = schedule()
    override fun onViewAttachedToWindow(v: View) = schedule()
    override fun onViewDetachedFromWindow(v: View) {
        v.removeCallbacks(advance)
        v.removeCallbacks(settle)
    }

    override fun onResume(owner: LifecycleOwner) {
        resumed = true
        schedule()
    }

    override fun onPause(owner: LifecycleOwner) {
        resumed = false
        pager?.removeCallbacks(advance)
        pager?.let(::updateBanners)
    }

    override fun onDestroy(owner: LifecycleOwner) = release()

    private fun release() {
        val view = pager ?: return
        onViewDetachedFromWindow(view)
        view.unregisterOnPageChangeCallback(this)
        view.removeOnAttachStateChangeListener(this)
        owner.lifecycle.removeObserver(this)
        pager = null
    }
}
