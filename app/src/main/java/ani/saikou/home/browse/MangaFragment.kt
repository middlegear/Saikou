package ani.saikou.home.browse

import android.annotation.SuppressLint
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.marginBottom
import androidx.core.view.updatePaddingRelative
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ConcatAdapter
import ani.saikou.R
import ani.saikou.Refresh
import ani.saikou.bottomBar
import ani.saikou.connections.anilist.Anilist
import ani.saikou.connections.anilist.AnilistMangaViewModel
import ani.saikou.connections.anilist.SearchResults
import ani.saikou.connections.anilist.getUserId
import ani.saikou.databinding.FragmentMangaBinding
import ani.saikou.loadData
import ani.saikou.media.components.MediaAdaptor
import ani.saikou.media.components.ProgressAdapter
import ani.saikou.navBarHeight
import ani.saikou.px
import ani.saikou.settings.UserInterfaceSettings
import ani.saikou.snackString
import ani.saikou.statusBarHeight
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

class MangaFragment : Fragment() {
    private var _binding: FragmentMangaBinding? = null
    private val binding get() = _binding!!

    private var uiSettings: UserInterfaceSettings = loadData("ui_settings") ?: UserInterfaceSettings()

    val model: AnilistMangaViewModel by activityViewModels()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentMangaBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onDestroyView() {
        _binding?.mangaPageRecyclerView?.adapter = null
        super.onDestroyView()
        _binding = null
    }

    @SuppressLint("NotifyDataSetChanged")
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val scope = viewLifecycleOwner.lifecycleScope

        var height = statusBarHeight
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val displayCutout = activity?.window?.decorView?.rootWindowInsets?.displayCutout
            if (displayCutout != null) {
                if (displayCutout.boundingRects.size > 0) {
                    height = max(
                        statusBarHeight,
                        min(
                            displayCutout.boundingRects[0].width(),
                            displayCutout.boundingRects[0].height()
                        )
                    )
                }
            }
        }
        binding.mangaRefresh.setColorSchemeResources(R.color.violet_400)
        binding.mangaRefresh.setSlingshotDistance(height + 128)
        binding.mangaRefresh.setProgressViewEndTarget(false, height + 128)
        val updates = BrowseUpdates()
        binding.mangaRefresh.setOnRefreshListener {
            val refresh = Refresh.activity[this.hashCode()] ?: return@setOnRefreshListener
            updates.beginRefresh()
            Anilist.logSwipe("Manga")
            refresh.postValue(true)
        }

        binding.mangaPageRecyclerView.updatePaddingRelative(bottom = navBarHeight + 160f.px)

        val mangaPageAdapter = MangaPageAdapter(viewLifecycleOwner, uiSettings)
        var loading = true
        if (model.notSet) {
            model.notSet = false
            model.searchResults = SearchResults(
                "MANGA",
                isAdult = false,
                onList = null,
                results = arrayListOf(),
                hasNextPage = true,
                sort = Anilist.sortBy[1]
            )
        }
        mangaPageAdapter.includeList = model.searchResults.onList != false
        val popularAdaptor = MediaAdaptor(1, model.searchResults.results, requireActivity(), uiSettings = uiSettings)
        val progressAdaptor = ProgressAdapter(searched = model.searched)
        binding.mangaPageRecyclerView.adapter = ConcatAdapter(mangaPageAdapter, popularAdaptor, progressAdaptor)
        binding.mangaPageRecyclerView.bindBrowseScroll(binding.mangaPageScrollTop, uiSettings) {
            val results = model.searchResults
            if (!loading && results.hasNextPage && results.results.isNotEmpty()) {
                loading = true
                scope.launch { model.loadNextPage(results) }
            }
        }

        mangaPageAdapter.ready.observe(viewLifecycleOwner) { i ->
            if (i == true) {
                model.getTopRatedManga().observe(viewLifecycleOwner) {
                    if (it != null) {
                        val shelf = MediaAdaptor(0, it, requireActivity(), uiSettings = uiSettings)
                        updates.shelf { mangaPageAdapter.updateNovel(shelf) }
                    }
                }
                if (mangaPageAdapter.trendingViewPager != null) {
                    mangaPageAdapter.updateHeight()
                    model.getTrending().observe(viewLifecycleOwner) {
                        if (it != null) {
                            val trending = MediaAdaptor(
                                if (uiSettings.smallView) 3 else 2,
                                it,
                                requireActivity(),
                                carousel = true,
                                uiSettings = uiSettings
                            )
                            updates.trending {
                                mangaPageAdapter.updateTrending(trending)
                                mangaPageAdapter.updateAvatar()
                            }
                        }
                    }
                }
                binding.mangaPageScrollTop.translationY = -(navBarHeight + bottomBar.height + bottomBar.marginBottom).toFloat()
            }
        }

        mangaPageAdapter.onIncludeListClick = { checked ->
            mangaPageAdapter.includeList = checked
            model.searchResults.page = 1
            model.searchResults.onList = if (checked) null else false
            loading = true
            val previous = model.searchResults.results.size
            model.searchResults.results.clear()
            if (previous > 0) popularAdaptor.notifyItemRangeRemoved(0, previous)
            scope.launch(Dispatchers.IO) {
                model.loadPopular("MANGA", sort = Anilist.sortBy[1], onList = checked)
            }
        }

        model.getPopular().observe(viewLifecycleOwner) {
            if (it == null) loading = false
            else {
                if ((it.onList != false) != (model.searchResults.onList != false)) return@observe
                if (it.page > 1 && it.page < model.searchResults.page) return@observe
                model.searchResults.mergePopular(it, popularAdaptor)
                model.searchResults.onList = it.onList
                model.searchResults.hasNextPage = it.hasNextPage
                model.searchResults.page = it.page
                if (it.hasNextPage)
                    progressAdaptor.bar?.visibility = View.VISIBLE
                else {
                    snackString(getString(R.string.jobless_message))
                    progressAdaptor.bar?.visibility = View.GONE
                }
                loading = false
            }
        }

        updates.prepare(this) {
            if (!model.loaded) coroutineScope {
                launch { model.loadTrending() }
                launch { model.loadTopRatedManga() }
            }
        }

        val live = Refresh.activity.getOrPut(this.hashCode()) { MutableLiveData(false) }
        live.observe(viewLifecycleOwner) { isRefreshing ->
            if (isRefreshing) {
                scope.launch {
                    try {
                        updates.awaitPreparation()
                        val fetchTrending = model.loaded || model.getTrending().value.isNullOrEmpty()
                        val fetchShelf = model.loaded || model.getTopRatedManga().value.isNullOrEmpty()
                        val includeList = model.searchResults.onList != false
                        val context = requireContext()
                        withContext(Dispatchers.IO) {
                            if (getUserId(context)) {
                                withContext(Dispatchers.Main) {
                                    mangaPageAdapter.updateAvatar()
                                }
                            }
                            model.loaded = true

                            listOf(
                                async { if (fetchTrending) model.loadTrending() },
                                async { if (fetchShelf) model.loadTopRatedManga() },
                                async { model.loadPopular("MANGA", sort = Anilist.sortBy[1], onList = includeList) }
                            ).awaitAll()
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                        withContext(Dispatchers.Main) {
                            snackString("Failed to load Manga data.")
                        }
                    } finally {
                        live.value = false
                        updates.waitForSpinner()
                        if (live.value != true && _binding != null) {
                            binding.mangaRefresh.isRefreshing = false
                            if (updates.commit()) {
                                (activity as? ani.saikou.MainActivity)?.tabAnimations?.refresh(this@MangaFragment)
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        if (!model.loaded) Refresh.activity[this.hashCode()]!!.postValue(true)
        super.onResume()
    }
}
