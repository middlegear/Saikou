package ani.saikou.home.browse

import android.net.ConnectivityManager
import android.os.SystemClock
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Keep old cards bound during a swipe. Apply the latest results in one UI turn. */
internal class BrowseUpdates {
    private var preparing: Job? = null

    // Let startup settle before preparing an offscreen tab. Tapping early skips the delay.
    fun prepare(fragment: Fragment, load: suspend () -> Unit) {
        val owner = fragment.viewLifecycleOwner
        owner.lifecycleScope.launch {
            delay(1500)
            if (fragment.isResumed || !owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) return@launch
            val network = fragment.context?.getSystemService(ConnectivityManager::class.java)
            if (network == null || network.activeNetwork == null || network.isActiveNetworkMetered) return@launch
            preparing = launch {
                try {
                    load()
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    // The normal first visit retries any missing rows.
                }
            }
        }
    }

    suspend fun awaitPreparation() {
        preparing?.join()
    }

    private var spinnerUntil = 0L
    private var shelfUpdate: (() -> Unit)? = null
    private var trendingUpdate: (() -> Unit)? = null

    fun beginRefresh() {
        spinnerUntil = SystemClock.uptimeMillis() + 650L
    }

    fun shelf(update: () -> Unit) {
        if (spinnerUntil == 0L) update() else shelfUpdate = update
    }

    fun trending(update: () -> Unit) {
        if (spinnerUntil == 0L) update() else trendingUpdate = update
    }

    suspend fun waitForSpinner() {
        delay(spinnerUntil - SystemClock.uptimeMillis())
    }

    fun commit(): Boolean {
        if (spinnerUntil == 0L) return false
        spinnerUntil = 0L
        shelfUpdate?.invoke()
        trendingUpdate?.invoke()
        shelfUpdate = null
        trendingUpdate = null
        return true
    }
}
