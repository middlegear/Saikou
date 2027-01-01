package ani.saikou.media.genres

import android.os.Bundle
import android.util.Log
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import ani.saikou.connections.anilist.Anilist
import ani.saikou.databinding.ActivityGenreBinding
import ani.saikou.initActivity
import ani.saikou.loadData
import ani.saikou.media.details.GenreAdapter
import ani.saikou.navBarHeight
import ani.saikou.statusBarHeight
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class GenreActivity : AppCompatActivity() {
    private lateinit var binding: ActivityGenreBinding

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityGenreBinding.inflate(layoutInflater)
        setContentView(binding.root)
        initActivity(this)
        binding.root.updatePadding(top = statusBarHeight, bottom = navBarHeight)
        val columns = (resources.configuration.screenWidthDp / 156).coerceAtLeast(1)
        binding.mediaInfoGenresRecyclerView.apply {
            layoutManager = GridLayoutManager(this@GenreActivity, columns)
            itemAnimator = null
        }
        binding.genreRetry.setOnClickListener { loadGenres() }
        loadGenres()
    }

    private fun loadGenres() = lifecycleScope.launch {
        binding.genreRetry.isVisible = false
        binding.mediaInfoGenresProgressBar.isVisible = true
        val adapter = GenreAdapter(intent.getStringExtra("type") ?: "ANIME", big = true)
        try {
            val names = withContext(Dispatchers.IO) {
                val cached = Anilist.genres ?: loadData<ArrayList<String>>("genres_list")
                if (cached.isNullOrEmpty()) {
                    Anilist.query.getGenresAndTags(this@GenreActivity)
                    Anilist.genres.orEmpty()
                } else cached
            }.distinct()
            // Allow opening a genre even when its thumbnail is unavailable.
            adapter.pos.addAll(names)
            names.forEach { adapter.genres[it] = "" }
            binding.mediaInfoGenresRecyclerView.adapter = adapter
            withContext(Dispatchers.IO) {
                Anilist.query.getGenres(ArrayList(names)) { (name, url) ->
                    launch(Dispatchers.Main) {
                        val index = adapter.pos.indexOf(name)
                        if (index >= 0) {
                            adapter.genres[name] = url
                            adapter.notifyItemChanged(index)
                        }
                    }
                }
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            Log.w("GenreActivity", "Could not load genres", error)
        } finally {
            binding.mediaInfoGenresProgressBar.isVisible = false
            binding.genreRetry.isVisible = adapter.itemCount == 0
        }
    }
}
