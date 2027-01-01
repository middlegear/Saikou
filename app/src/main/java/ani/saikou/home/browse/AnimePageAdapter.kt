package ani.saikou.home.browse

import android.content.Intent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.LayoutAnimationController
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.lifecycle.MutableLiveData
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import ani.saikou.media.genres.GenreActivity
import ani.saikou.connections.anilist.Anilist
import ani.saikou.databinding.ItemAnimePageBinding
import ani.saikou.loadImage
import ani.saikou.media.calendar.CalendarActivity
import ani.saikou.media.components.MediaAdaptor
import ani.saikou.media.search.SearchActivity
import ani.saikou.px
import ani.saikou.setSafeOnClickListener
import ani.saikou.setSlideIn
import ani.saikou.setSlideUp
import ani.saikou.settings.main.SettingsDialogFragment
import ani.saikou.settings.UserInterfaceSettings
import ani.saikou.statusBarHeight

class AnimePageAdapter(owner: androidx.lifecycle.LifecycleOwner, private val uiSettings: UserInterfaceSettings) : RecyclerView.Adapter<AnimePageAdapter.AnimePageViewHolder>() {
    var includeList = true
    val ready = MutableLiveData(false)
    lateinit var binding: ItemAnimePageBinding
    private val carousel = TrendingCarousel(owner, uiSettings)
    var trendingViewPager: ViewPager2? = null

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AnimePageViewHolder {
        val binding = ItemAnimePageBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return AnimePageViewHolder(binding)
    }

    override fun onBindViewHolder(holder: AnimePageViewHolder, position: Int) {
        binding = holder.binding
        trendingViewPager = binding.animeTrendingViewPager

        binding.animeTitleContainer.updatePadding(top = statusBarHeight)

        if (uiSettings.smallView) binding.animeTrendingContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            bottomMargin = (-108f).px
        }

        updateAvatar()

        binding.animeSearchBar.hint = "ANIME"
        binding.animeSearchBarText.setOnClickListener {
            it.context.startActivity(Intent(it.context, SearchActivity::class.java).putExtra("type", "ANIME"),
                null
            )
        }

        binding.animeSearchBar.setEndIconOnClickListener {
            binding.animeSearchBarText.performClick()
        }

        binding.animeUserAvatar.setSafeOnClickListener {
            SettingsDialogFragment().show((it.context as AppCompatActivity).supportFragmentManager, "dialog")
        }

        listOf(
            binding.animePreviousSeason,
            binding.animeThisSeason,
            binding.animeNextSeason
        ).forEachIndexed { i, it ->
            it.setSafeOnClickListener { onSeasonClick.invoke(i) }
            it.setOnLongClickListener { onSeasonLongClick.invoke(i) }
        }

        binding.animeGenreImage.loadImage("https://s4.anilist.co/file/anilistcdn/media/anime/banner/16498-8jpFCOcDmneX.jpg")
        binding.animeCalendarImage.loadImage("https://s4.anilist.co/file/anilistcdn/media/anime/banner/125367-hGPJLSNfprO3.jpg")

        binding.animeGenre.setOnClickListener {
            it.context.startActivity(Intent(it.context, GenreActivity::class.java).putExtra("type", "ANIME"),
                null
            )
        }
        binding.animeCalendar.setOnClickListener {
            it.context.startActivity(Intent(it.context, CalendarActivity::class.java),
                null
            )
        }

        binding.animeIncludeList.visibility = if(Anilist.userid!=null) View.VISIBLE else View.GONE
        binding.animeIncludeList.setOnCheckedChangeListener(null)
        binding.animeIncludeList.isChecked = includeList
        binding.animeIncludeList.setOnCheckedChangeListener { _, isChecked ->
            onIncludeListClick.invoke(isChecked)
        }
        if (ready.value == false)
            ready.postValue(true)
    }

    lateinit var onSeasonClick : ((Int)->Unit)
    lateinit var onSeasonLongClick : ((Int)->Boolean)
    lateinit var onIncludeListClick : ((Boolean)->Unit)

    override fun getItemCount(): Int = 1

    fun updateHeight() {
        trendingViewPager!!.updateLayoutParams { height += statusBarHeight }
    }

    fun updateTrending(adaptor: MediaAdaptor) {
        binding.animeTrendingProgressBar.visibility = View.GONE
        carousel.bind(binding.animeTrendingViewPager, adaptor)

        binding.animeTitleContainer.startAnimation(setSlideUp(uiSettings))
        binding.animeSeasonsCont.layoutAnimation = LayoutAnimationController(setSlideIn(uiSettings), 0.25f)
    }

    fun updateRecent(adaptor: MediaAdaptor) {
        binding.animeUpdatedProgressBar.visibility = View.GONE
        binding.animeUpdatedRecyclerView.adapter = adaptor
        binding.animeUpdatedRecyclerView.layoutManager =
            LinearLayoutManager(binding.animeUpdatedRecyclerView.context, LinearLayoutManager.HORIZONTAL, false)
        binding.animeUpdatedRecyclerView.visibility = View.VISIBLE

        binding.animeRecently.visibility = View.VISIBLE
        binding.animeRecently.startAnimation(setSlideUp(uiSettings))
        binding.animePopular.visibility = View.VISIBLE
        binding.animePopular.startAnimation(setSlideUp(uiSettings))
    }

    fun updateAvatar() {
        if (Anilist.avatar != null && ready.value == true) {
            binding.animeUserAvatar.loadImage(Anilist.avatar)
        }
    }

    inner class AnimePageViewHolder(val binding: ItemAnimePageBinding) : RecyclerView.ViewHolder(binding.root)
}
