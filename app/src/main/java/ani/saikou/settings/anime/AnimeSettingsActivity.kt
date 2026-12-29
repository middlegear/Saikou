package ani.saikou.settings.anime

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.*
import ani.saikou.R
import ani.saikou.settings.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import ani.saikou.loadData
import ani.saikou.saveData
import ani.saikou.parsers.AnimeSources
import ani.saikou.settings.player.PlayerSettingsActivity
import ani.saikou.torrserver.TorrServerActivity

class AnimeSettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val key = "settings_def_anime_source"
        settingsPage(R.string.anime, R.drawable.ic_round_movie_filter_24) {
            var ui by remember { mutableStateOf(readUI()) }
            val sources = AnimeSources.names
            var source by remember { mutableIntStateOf(loadData<Int>(key, this, false) ?: 0) }
            SettingsGroup(R.string.settings_defaults) {
                ChoiceRow(R.string.default_source, sources, source) {
                    source = it
                    saveData(key, it, this)
                }
                SettingsToggle(R.string.settings_youtube, ui.showYtButton) { checked ->
                    ui = updateUI { showYtButton = checked }
                }
                LayoutRow(R.string.settings_episode_layout,
                    resources.getStringArray(R.array.settings_anime_layouts).toList(),
                    listOf(R.drawable.ic_round_view_list_24, R.drawable.ic_round_grid_view_24, R.drawable.ic_round_view_comfy_24),
                    ui.animeDefaultView) { index ->
                    ui = updateUI { animeDefaultView = index }
                }
            }
            SettingsGroup(R.string.settings_more) {
                Destination(Icons.Rounded.PlayCircle, R.string.player_settings) {
                    openSettingsPage(PlayerSettingsActivity::class.java)
                }
                Destination(Icons.Rounded.Hub, R.string.torrent_settings_title) {
                    openSettingsPage(TorrServerActivity::class.java)
                }
            }
        }
    }
}
