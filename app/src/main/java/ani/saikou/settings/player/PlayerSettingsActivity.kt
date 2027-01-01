package ani.saikou.settings.player

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.*
import androidx.compose.ui.text.input.KeyboardType
import ani.saikou.R
import ani.saikou.loadData
import ani.saikou.saveData
import ani.saikou.settings.*
import ani.saikou.settings.components.EditSetting
import ani.saikou.settings.components.SettingsGroup
import ani.saikou.settings.components.SettingsSlider
import ani.saikou.settings.components.SettingsToggle
import ani.saikou.settings.components.settingsPage
import ani.saikou.snackString
import kotlin.math.roundToInt

class PlayerSettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settingsPage(R.string.player_settings, R.drawable.ic_round_video_settings_24) {
            var prefs by remember {
                mutableStateOf(loadData<PlayerSettings>("player_settings", this, false) ?: PlayerSettings())
            }
            fun commit(next: PlayerSettings) {
                prefs = next
                saveData("player_settings", next, this)
            }
            SettingsGroup(R.string.timestamps) {
                SettingsToggle(R.string.always_load_time_stamps, prefs.timeStampsEnabled) { commit(prefs.copy(timeStampsEnabled = it)) }
                SettingsToggle(R.string.timestamp_provider, prefs.useAlternativeTimestampProvider) { commit(prefs.copy(useAlternativeTimestampProvider = it)) }
                SettingsToggle(R.string.show_skip_time_stamp_button, prefs.showTimeStampButton) { commit(prefs.copy(showTimeStampButton = it)) }
            }
            SettingsGroup(R.string.auto) {
                SettingsToggle(R.string.auto_skip_op_ed, prefs.autoSkipOPED) { commit(prefs.copy(autoSkipOPED = it)) }
                SettingsToggle(R.string.auto_play_next_episode, prefs.autoPlay) { commit(prefs.copy(autoPlay = it)) }
                SettingsToggle(R.string.auto_skip_fillers, prefs.autoSkipFiller) { commit(prefs.copy(autoSkipFiller = it)) }
            }
            SettingsGroup(R.string.update_progress) {
                SettingsToggle(R.string.ask_update_progress_anime, prefs.askIndividual) { commit(prefs.copy(askIndividual = it)) }
                SettingsToggle(R.string.ask_update_progress_hentai, prefs.updateForH) {
                    if (it) snackString(getString(R.string.very_bold))
                    commit(prefs.copy(updateForH = it))
                }
                SettingsSlider(R.string.watch_complete_percentage, prefs.watchPercentage * 100,
                    0f..100f, 99, { "${it.roundToInt()}%" }) {
                    commit(prefs.copy(watchPercentage = it.roundToInt() / 100f))
                }
            }
            SettingsGroup(R.string.behaviour) {
                SettingsToggle(R.string.always_continue, prefs.alwaysContinue) { commit(prefs.copy(alwaysContinue = it)) }
                SettingsToggle(R.string.settings_loading, prefs.customLoadingScreen) { commit(prefs.copy(customLoadingScreen = it)) }
                SettingsToggle(R.string.pause_video_focus, prefs.focusPause) { commit(prefs.copy(focusPause = it)) }
                EditSetting(R.string.skip_time, prefs.skipTime.toString(), KeyboardType.Number,
                    getString(R.string.skip_time_info), { it.toIntOrNull() in 0..999 }) {
                    commit(prefs.copy(skipTime = it.toInt()))
                }
            }
            SettingsGroup(R.string.settings_gestures) {
                SettingsToggle(R.string.gestures_vertical, prefs.verticalSwipe) { commit(prefs.copy(verticalSwipe = it)) }
                SettingsToggle(R.string.double_tap, prefs.doubleTap) { commit(prefs.copy(doubleTap = it)) }
                SettingsSlider(R.string.seek_time, prefs.seekTime.toFloat(), 5f..45f, 7,
                    { "${it.roundToInt()} s" }) {
                    commit(prefs.copy(seekTime = it.roundToInt()))
                }
                SettingsToggle(R.string.settings_hold, prefs.holdToFastForward) {
                    commit(prefs.copy(holdToFastForward = it))
                }
            }
        }
    }
}
