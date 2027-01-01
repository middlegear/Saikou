package ani.saikou.settings.common

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.runtime.*
import ani.saikou.R
import ani.saikou.initializeNetwork
import ani.saikou.loadData
import ani.saikou.saveData
import ani.saikou.settings.*
import ani.saikou.settings.appearance.UserInterfaceSettingsActivity
import ani.saikou.settings.components.ChoiceRow
import ani.saikou.settings.components.Destination
import ani.saikou.settings.components.LayoutRow
import ani.saikou.settings.components.SettingsGroup
import ani.saikou.settings.components.SettingsToggle
import ani.saikou.settings.components.openSettingsPage
import ani.saikou.settings.components.readUI
import ani.saikou.settings.components.settingsPage
import ani.saikou.settings.components.updateUI

class CommonSettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settingsPage(R.string.common, R.drawable.ic_round_auto_awesome_24) {
            var ui by remember { mutableStateOf(readUI()) }
            var dns by remember { mutableIntStateOf(loadData<Int>("settings_dns", this, false) ?: 0) }
            var resume by remember { mutableStateOf(loadData<Boolean>("continue_media", this, false) ?: true) }
            var onlyMine by remember { mutableStateOf(loadData<Boolean>("recently_list_only", this, false) ?: false) }
            SettingsGroup(R.string.settings_defaults) {
                LayoutRow(R.string.settings_start_tab, listOf(getString(R.string.anime),
                    getString(R.string.home), getString(R.string.manga)),
                    listOf(R.drawable.ic_round_movie_filter_24, R.drawable.ic_round_home_24,
                        R.drawable.ic_round_import_contacts_24), ui.defaultStartUpTab) { index ->
                    ui = updateUI { defaultStartUpTab = index }
                }
                Destination(Icons.Rounded.Palette, R.string.ui_settings) {
                    openSettingsPage(UserInterfaceSettingsActivity::class.java)
                }
            }
            SettingsGroup(R.string.settings_network) {
                ChoiceRow(R.string.selected_dns, listOf(getString(R.string.none), "Google", "Cloudflare", "AdGuard"), dns) {
                    dns = it
                    saveData("settings_dns", it, this)
                    initializeNetwork(this)
                }
            }
            SettingsGroup(R.string.general) {
                SettingsToggle(R.string.always_continue_shows, resume) {
                    resume = it
                    saveData("continue_media", it, this)
                }
                SettingsToggle(R.string.recentlyListOnly, onlyMine) {
                    onlyMine = it
                    saveData("recently_list_only", it, this)
                }
            }
        }
    }
}
