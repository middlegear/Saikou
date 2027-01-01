package ani.saikou.settings.manga

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import ani.saikou.R
import ani.saikou.loadData
import ani.saikou.parsers.BaseSources
import ani.saikou.parsers.MangaSources
import ani.saikou.saveData
import ani.saikou.settings.*
import ani.saikou.settings.components.ChoiceRow
import ani.saikou.settings.components.Destination
import ani.saikou.settings.components.LayoutRow
import ani.saikou.settings.components.SettingsGroup
import ani.saikou.settings.components.openSettingsPage
import ani.saikou.settings.components.readUI
import ani.saikou.settings.components.settingsPage
import ani.saikou.settings.components.updateUI
import ani.saikou.settings.reader.ReaderSettingsActivity

class MangaSettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val key = "settings_def_manga_source"
        settingsPage(R.string.manga, R.drawable.ic_round_import_contacts_24) {
            var ui by remember { mutableStateOf(readUI()) }
            val sources = MangaSources.list
            var source by remember { mutableIntStateOf(loadData<Int>(key, this, false) ?: sources.firstOrNull()?.sourceId ?: BaseSources.NONE) }
            SettingsGroup(R.string.settings_defaults) {
                ChoiceRow(R.string.default_source, listOf(getString(R.string.none)) + sources.map { it.name },
                    sources.indexOfFirst { it.sourceId == source } + 1) {
                    source = sources.getOrNull(it - 1)?.sourceId ?: BaseSources.NONE
                    saveData(key, source, this)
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
