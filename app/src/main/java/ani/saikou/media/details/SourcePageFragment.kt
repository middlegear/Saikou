package ani.saikou.media.details

import android.os.Bundle
import android.os.Parcelable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import ani.saikou.databinding.FragmentAnimeWatchBinding
import ani.saikou.navBarHeight

abstract class SourcePageFragment : Fragment() {
    private var binding: FragmentAnimeWatchBinding? = null
    protected val sourceList get() = requireNotNull(binding).animeSourceRecycler
    protected var loading: Boolean
        get() = binding?.mediaInfoProgressBar?.isVisible == true
        set(value) { binding?.mediaInfoProgressBar?.isVisible = value }
    protected var unavailable: String?
        get() = binding?.animeNotSupported?.text?.toString()
        set(value) {
            binding?.animeNotSupported?.apply {
                text = value
                isVisible = value != null
            }
        }
    var loaded = false
    private var scrollState: Parcelable? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val page = FragmentAnimeWatchBinding.inflate(inflater, container, false)
        binding = page
        loaded = false
        loading = true
        with(sourceList) {
            setPadding(paddingLeft, paddingTop, paddingRight, paddingBottom + navBarHeight)
        }
        return page.root
    }

    override fun onResume() {
        super.onResume()
        scrollState?.let { sourceList.layoutManager?.onRestoreInstanceState(it) }
    }

    override fun onPause() {
        scrollState = sourceList.layoutManager?.onSaveInstanceState()
        super.onPause()
    }

    override fun onDestroyView() {
        binding?.animeSourceRecycler?.adapter = null
        binding = null
        super.onDestroyView()
    }
}
