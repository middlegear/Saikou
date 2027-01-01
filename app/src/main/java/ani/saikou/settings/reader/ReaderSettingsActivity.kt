package ani.saikou.settings.reader

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.*
import ani.saikou.R
import ani.saikou.loadData
import ani.saikou.saveData
import ani.saikou.settings.CurrentReaderSettings
import ani.saikou.settings.ReaderSettings
import ani.saikou.settings.components.ChoiceRow
import ani.saikou.settings.components.SettingsGroup
import ani.saikou.settings.components.SettingsToggle
import ani.saikou.settings.components.settingsPage
import ani.saikou.snackString

class ReaderSettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settingsPage(R.string.reader_settings, R.drawable.ic_round_reader_settings) {
            var prefs by remember {
                mutableStateOf(loadData<ReaderSettings>("reader_settings", this, false) ?: ReaderSettings())
            }
            fun commit(next: ReaderSettings) {
                prefs = next
                saveData("reader_settings", next, this)
            }
            val defaults = prefs.default
            fun update(next: CurrentReaderSettings) = commit(prefs.copy(default = next))
            SettingsGroup(R.string.general) {
                SettingsToggle(R.string.source_info, prefs.showSource) { commit(prefs.copy(showSource = it)) }
                SettingsToggle(R.string.show_system_bars, prefs.showSystemBars) { commit(prefs.copy(showSystemBars = it)) }
            }
            SettingsGroup(R.string.default_settings) {
                SettingsToggle(R.string.auto_detect_webtoon, prefs.autoDetectWebtoon) { commit(prefs.copy(autoDetectWebtoon = it)) }
                ChoiceRow(R.string.layout, resources.getStringArray(R.array.manga_layouts).toList(),
                    defaults.layout.ordinal) { update(defaults.copy(layout = CurrentReaderSettings.Layouts.entries[it])) }
                ChoiceRow(R.string.direction, resources.getStringArray(R.array.manga_directions).toList(),
                    defaults.direction.ordinal) { update(defaults.copy(direction = CurrentReaderSettings.Directions.entries[it])) }
                val dual = CurrentReaderSettings.DualPageModes.entries
                ChoiceRow(R.string.dual_page, dual.map { it.name }, defaults.dualPageMode.ordinal) {
                    update(defaults.copy(dualPageMode = dual[it]))
                }
                SettingsToggle(R.string.over_scroll, defaults.overScrollMode) { update(defaults.copy(overScrollMode = it)) }
                SettingsToggle(R.string.true_colors, defaults.trueColors) { update(defaults.copy(trueColors = it)) }
                SettingsToggle(R.string.image_rotation, defaults.rotation) { update(defaults.copy(rotation = it)) }
                SettingsToggle(R.string.crop_borders, defaults.cropBorders) { update(defaults.copy(cropBorders = it)) }
                SettingsToggle(R.string.spaced_pages, defaults.padding) { update(defaults.copy(padding = it)) }
                SettingsToggle(R.string.hide_page_numbers, defaults.hidePageNumbers) { update(defaults.copy(hidePageNumbers = it)) }
                SettingsToggle(R.string.horizontal_scroll_bar, defaults.horizontalScrollBar) { update(defaults.copy(horizontalScrollBar = it)) }
                SettingsToggle(R.string.keep_screen_on, defaults.keepScreenOn) { update(defaults.copy(keepScreenOn = it)) }
                SettingsToggle(R.string.volume_buttons, defaults.volumeButtons) { update(defaults.copy(volumeButtons = it)) }
                SettingsToggle(R.string.wrap_images, defaults.wrapImages) { update(defaults.copy(wrapImages = it)) }
                SettingsToggle(R.string.image_long_clicking, defaults.longClickImage) { update(defaults.copy(longClickImage = it)) }
            }
            SettingsGroup(R.string.update_progress) {
                SettingsToggle(R.string.ask_update_progress_manga, prefs.askIndividual) { commit(prefs.copy(askIndividual = it)) }
                SettingsToggle(R.string.ask_update_progress_doujin, prefs.updateForH) {
                    if (it) snackString(getString(R.string.very_bold))
                    commit(prefs.copy(updateForH = it))
                }
            }
        }
    }
}
