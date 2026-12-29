package ani.saikou.settings

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.*
import ani.saikou.R
import android.content.Intent
import androidx.appcompat.app.AppCompatDelegate
import ani.saikou.Refresh
import com.google.android.material.snackbar.Snackbar
import kotlin.math.roundToInt

class UserInterfaceSettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settingsPage(R.string.ui_settings, R.drawable.ic_round_brightness_4_24) {
            var ui by remember { mutableStateOf(readUI()) }
            fun update(change: UserInterfaceSettings.() -> Unit) {
                ui = updateUI(change)
                restartApp()
            }
            ThemePicker(ui.darkMode) { mode ->
                if (mode != ui.darkMode) {
                    ui = updateUI { darkMode = mode }
                    AppCompatDelegate.setDefaultNightMode(when (mode) {
                        true -> AppCompatDelegate.MODE_NIGHT_YES
                        false -> AppCompatDelegate.MODE_NIGHT_NO
                        null -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                    })
                }
            }
            SettingsGroup(R.string.app) {
                SettingsToggle(R.string.immersive_mode, ui.immersiveMode) { checked ->
                    update { immersiveMode = checked }
                }
                val labels = resources.getStringArray(R.array.home_layouts).toList()
                val visible = labels.indices.filter { ui.homeLayoutShow.getOrNull(it) == true }
                MultiChoiceRow(R.string.home_layout_show, labels, visible,
                    getString(R.string.torrentio_selected_count, visible.size)) { selected ->
                    ui = updateUI { homeLayoutShow = MutableList(labels.size) { it in selected } }
                    Refresh.activity[1]?.postValue(true)
                }
                SettingsToggle(R.string.small_view, ui.smallView) { checked -> update { smallView = checked } }
            }
            SettingsGroup(R.string.animations) {
                SettingsToggle(R.string.banner_animations, ui.bannerAnimations) { checked ->
                    update { bannerAnimations = checked }
                }
                SettingsToggle(R.string.layout_animations, ui.layoutAnimations) { checked ->
                    update { layoutAnimations = checked }
                }
                val speeds = listOf(0f, 1.75f, 1.5f, 1.25f, 1f, .875f, .75f, .625f, .5f)
                val position = speeds.indexOf(ui.animationSpeed).takeIf { it >= 0 } ?: 4
                SettingsSlider(R.string.animation_speed, position.toFloat(), 0f..8f, 7,
                    label = { if (it == 0f) getString(R.string.settings_off) else "${it / 4f}×" }) { step ->
                    update { animationSpeed = speeds[step.roundToInt()] }
                }
            }
        }
    }

    private fun restartApp() {
        Snackbar.make(findViewById(android.R.id.content), R.string.restart_app, Snackbar.LENGTH_SHORT)
            .setAction(R.string.settings_restart) {
                packageManager.getLaunchIntentForPackage(packageName)?.component?.let {
                    startActivity(Intent.makeRestartActivityTask(it))
                }
            }.show()
    }
}
