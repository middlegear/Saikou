package ani.saikou.torrserver

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.*
import androidx.compose.ui.text.input.KeyboardType
import ani.saikou.R
import ani.saikou.loadData
import ani.saikou.saveData
import ani.saikou.settings.*
import ani.saikou.settings.components.ChoiceRow
import ani.saikou.settings.components.EditSetting
import ani.saikou.settings.components.MultiChoiceRow
import ani.saikou.settings.components.SettingsGroup
import ani.saikou.settings.components.SettingsToggle
import ani.saikou.settings.components.settingsPage
import ani.saikou.torrserver.utils.*

class TorrServerActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val key = TorrServerService.TORRENT_SETTINGS_KEY
        val initial = loadData<TorrentSettings>(key, this, false) ?: TorrentSettings()
        if (!initial.enableTorrentServer || !initial.enableDHT) {
            initial.enableTorrentServer = true
            initial.enableDHT = true
            saveData(key, initial, this)
        }
        settingsPage(R.string.settings_torrserver, R.drawable.ic_magnet) {
            var settings by remember { mutableStateOf(initial) }
            var config by remember { mutableStateOf(TorrentioConfig.load()) }
            fun commit(next: TorrentSettings) {
                settings = next
                saveData(key, next, this)
                TorrServerService.startOrStop(this, next)
            }
            fun custom(next: TorrentSettings) = commit(next.copy(profile = TorrentProfile.BALANCED, enableDHT = true))
            fun configure(next: TorrentioConfig) {
                config = next
                saveData(TorrentioConfig.KEY, next, this)
            }

            SettingsGroup(R.string.torrent_profile_title) {
                val profiles = TorrentProfile.entries
                ChoiceRow(R.string.torrent_profile, profiles.map { it.displayName }, settings.profile.ordinal) {
                    commit(profiles[it].applyTo(settings).copy(enableDHT = true))
                }
            }
            SettingsGroup(R.string.torrent_network_title) {
                EditSetting(R.string.torrent_server_port, settings.serverPort.toString(), KeyboardType.Number,
                    "1024–65535", { it.toIntOrNull() in 1024..65535 }) {
                    custom(settings.copy(serverPort = it.toInt()))
                }
                EditSetting(R.string.torrent_proxy_url, settings.proxyUrl, KeyboardType.Uri,
                    getString(R.string.torrent_proxy_url_default), { true }) {
                    custom(settings.copy(proxyUrl = it))
                }
                SettingsToggle(R.string.torrent_enable_encryption, settings.enableEncryption) {
                    custom(settings.copy(enableEncryption = it))
                }
            }
            SettingsGroup(R.string.torrent_stats_title) {
                SettingsToggle(R.string.torrent_enable_stats, settings.enableStatics) {
                    commit(settings.copy(enableStatics = it))
                }
            }
            SettingsGroup(R.string.torrentio_config_title) {
                Options(R.string.torrentio_providers, TorrentioOptions.providers, config.providers) {
                    configure(config.copy(providers = it))
                }
                Options(R.string.torrentio_exclude_quality, TorrentioOptions.qualities, config.excludedQualities) {
                    configure(config.copy(excludedQualities = it))
                }
                Options(R.string.torrentio_languages, TorrentioOptions.languages, config.languages) {
                    configure(config.copy(languages = it))
                }
                val sorts = TorrentioOptions.sorts
                ChoiceRow(R.string.torrentio_sorting, sorts.map { it.first },
                    sorts.indexOfFirst { it.second == config.getNormalizedSort() }) {
                    configure(config.copy(sort = sorts[it].second))
                }
            }
        }
    }

    @Composable
    private fun Options(title: Int, entries: List<Pair<String, String>>, values: List<String>, save: (List<String>) -> Unit) {
        val selected = entries.indices.filter { entries[it].second in values }
        val summary = if (selected.isEmpty()) getString(R.string.torrentio_none)
            else getString(R.string.torrentio_selected_count, selected.size)
        MultiChoiceRow(title, entries.map { it.first }, selected, summary) { indices ->
            save(indices.map { entries[it].second })
        }
    }
}
