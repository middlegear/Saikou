package ani.saikou.media.details

import androidx.lifecycle.ViewModel
import ani.saikou.connections.anilist.Anilist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class GenresViewModel : ViewModel() {
    var genres: MutableMap<String, String>? = null
    var done = false
    var doneListener: (() -> Unit)? = null
    suspend fun loadGenres(genre: ArrayList<String>, listener: (Pair<String, String>) -> Unit) =
        withContext(Dispatchers.IO) {
            if (genres == null) {
                genres = mutableMapOf()
                Anilist.query.getGenres(genre) {
                    genres!![it.first] = it.second
                    listener.invoke(it)
                    if (genres!!.size == genre.size) {
                        done = true
                        doneListener?.invoke()
                    }
                }
            }
        }
}
