package ani.saikou.media.collections


import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import ani.saikou.connections.anilist.Anilist
import ani.saikou.media.Media
import kotlinx.coroutines.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class ListViewModel : ViewModel() {
    var sections by mutableStateOf<Map<String, List<Media>>>(emptyMap(), neverEqualPolicy())
        private set
    var loading by mutableStateOf(false)
        private set
    var failed by mutableStateOf(false)
        private set
    private var request: Job? = null

    fun load(calendar: Boolean, anime: Boolean, userId: Int) {
        if (request?.isActive == true) return
        request = viewModelScope.launch {
            loading = true
            failed = false
            try {
                sections = withContext(Dispatchers.IO) {
                    if (calendar) schedule() else Anilist.query.getMediaLists(anime, userId)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                failed = true
            } finally {
                loading = false
            }
        }
    }

    private suspend fun schedule(): Map<String, List<Media>> {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val first = today.minusDays(1)
        val end = today.plusDays(6)
        val days = (0L..6L).associate { first.plusDays(it).toString() to mutableListOf<Media>() }
        val shows = Anilist.query.airingCalendar(first.atStartOfDay(zone).toEpochSecond() - 1,
            end.atStartOfDay(zone).toEpochSecond())
        shows.mapNotNull { media ->
            val fields = media.relation?.split(',') ?: return@mapNotNull null
            val number = fields.firstOrNull()?.toIntOrNull() ?: return@mapNotNull null
            val time = fields.getOrNull(1)?.toLongOrNull() ?: return@mapNotNull null
            time to media.copy(relation = number.toString())
        }.sortedBy { it.first }.forEach { (time, media) ->
            val date = Instant.ofEpochSecond(time).atZone(zone).toLocalDate()
            val day = days[date.toString()] ?: return@forEach
            if (day.none { it.id == media.id }) day.add(media)
        }
        return days
    }
}
