package ani.saikou

import android.animation.ValueAnimator
import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import androidx.cardview.widget.CardView
import androidx.core.view.doOnPreDraw
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.RecyclerView
import ani.saikou.media.components.MediaAdaptor
import ani.saikou.settings.UserInterfaceSettings

/** One entrance per tab selection. Data binding never hides an entire page. */
internal class TabAnimations(private val settings: () -> UserInterfaceSettings) {
    private val visited = mutableSetOf<Int>()
    private var pending = true
    private var generation = 0
    private val bounds = Rect()
    var covered = false
        private set

    fun select() {
        generation++
        pending = true
    }

    fun cover() {
        covered = true
        select()
    }

    fun uncover() {
        covered = false
    }

    fun onResume(fragment: Fragment, index: Int) {
        if (!pending) return
        onNextDraw(fragment) { page ->
            if (!pending) return@onNextDraw
            pending = false
            if (visited.add(index)) slide(page) else animatePageBounce(page, settings())
        }
    }

    fun refresh(fragment: Fragment) {
        if (!pending) onNextDraw(fragment, ::slide)
    }

    private fun onNextDraw(fragment: Fragment, action: (View) -> Unit) {
        if (covered || !fragment.isResumed) return
        val page = fragment.view ?: return
        val selection = generation
        page.doOnPreDraw {
            if (!covered && selection == generation && fragment.isResumed && fragment.view === page) {
                action(page)
            }
        }
        page.invalidate()
    }

    // A late shelf can attach after the page pass. Never restart an existing entrance.
    fun cardAttached(card: View, firstBatch: Boolean) {
        if (covered) return
        val selection = generation
        card.doOnPreDraw {
            if (covered || pending || generation != selection || card.animation != null ||
                !card.getGlobalVisibleRect(bounds)
            ) return@doOnPreDraw
            val parent = card.parent as? RecyclerView ?: return@doOnPreDraw
            slideInCard(card, settings(), if (firstBatch) parent.indexOfChild(card) else 0)
        }
    }

    private fun slide(page: View) {
        val ui = settings()
        if (!ui.layoutAnimations || ui.animationSpeed <= 0f || !ValueAnimator.areAnimatorsEnabled()) return
        fun visit(view: View) {
            if (view.visibility != View.VISIBLE) return
            val parent = view.parent as? ViewGroup
            val order = when (view.id) {
                // Keep the search controls visible while the banner slides underneath.
                R.id.animeTitleContainer, R.id.mangaTitleContainer -> return
                R.id.animeTrendingViewPager, R.id.mangaTrendingViewPager,
                R.id.animeRecently, R.id.mangaNovel, R.id.animePopular, R.id.mangaPopular -> 0
                else -> when {
                    view is CardView || parent?.id == R.id.animeSeasonsCont ||
                        (parent is RecyclerView && parent.getChildViewHolder(view).bindingAdapter is MediaAdaptor) ->
                        parent?.indexOfChild(view) ?: 0
                    else -> {
                        if (view is ViewGroup) {
                            for (i in 0 until view.childCount) visit(view.getChildAt(i))
                        }
                        return
                    }
                }
            }
            if (view.getGlobalVisibleRect(bounds)) slideInCard(view, ui, order)
        }
        visit(page)
    }
}
