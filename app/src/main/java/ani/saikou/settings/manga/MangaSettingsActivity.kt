package ani.saikou.settings.manga

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.*
import ani.saikou.R
import ani.saikou.settings.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import ani.saikou.loadData
import ani.saikou.saveData
import ani.saikou.parsers.MangaSources

class MangaSettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val key = "settings_def_manga_source"
        settingsPage(R.string.manga, R.drawable.ic_round_import_contacts_24) {
            var ui by remember { mutableStateOf(readUI()) }
            val sources = MangaSources.names
            var source by remember { mutableIntStateOf(loadData<Int>(key, this, false) ?: 0) }
            SettingsGroup(R.string.settings_defaults) {
                ChoiceRow(R.string.default_source, sources, source) {
                    source = it
                    saveData(key, it, this)
                }
                LayoutRow(R.string.settings_chapter_layout,
                    resources.getStringArray(R.array.settings_manga_layouts).toList(),
                    listOf(R.drawable.ic_round_view_list_24, R.drawable.ic_round_view_comfy_24),
                    ui.mangaDefaultView) { index ->
                    ui = updateUI { mangaDefaultView = index }
                }
            }
            SettingsGroup(R.string.settings_more) {
                Destination(Icons.Rounded.AutoStories, R.string.reader_settings) {
                    openSettingsPage(ReaderSettingsActivity::class.java)
                }
            }
        }
    }
}
