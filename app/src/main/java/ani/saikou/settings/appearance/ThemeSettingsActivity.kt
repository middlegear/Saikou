package ani.saikou.settings.appearance

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ani.saikou.R
import ani.saikou.settings.components.*

class ThemeSettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settingsPage(R.string.theme, R.drawable.ic_round_brightness_4_24) {
            var mode by remember { mutableStateOf(readUI().darkMode) }
            val palette = MaterialPalette.current
            ThemePicker(mode) { selected ->
                if (mode != selected) {
                    mode = selected
                    updateUI { darkMode = selected }
                    AppCompatDelegate.setDefaultNightMode(when (selected) {
                        true -> AppCompatDelegate.MODE_NIGHT_YES
                        false -> AppCompatDelegate.MODE_NIGHT_NO
                        null -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
                    })
                }
            }
            SettingsGroup(R.string.theme_colors) {
                SettingsToggle(R.string.theme_amoled, palette.amoled, enabled = mode != false) {
                    MaterialPalette.switchAmoled(this@ThemeSettingsActivity, it)
                    recreate()
                }
                SettingsToggle(R.string.material_theme, palette.material) {
                    MaterialPalette.switchMaterial(this@ThemeSettingsActivity, it)
                    recreate()
                }
            }
            SettingsGroup(R.string.theme_accent) {
                Column(Modifier.fillMaxWidth().selectableGroup().padding(vertical = 8.dp)) {
                    Accent.entries.chunked(5).forEach { row ->
                        Row(Modifier.fillMaxWidth()) {
                            row.forEach { accent ->
                                val label = stringResource(accent.label)
                                val selected = !palette.material && palette.accent == accent
                                Box(Modifier.weight(1f).height(52.dp)
                                    .semantics { contentDescription = label }
                                    .selectable(selected, role = Role.RadioButton) {
                                        if (!selected) {
                                            MaterialPalette.selectAccent(this@ThemeSettingsActivity, accent)
                                            recreate()
                                        }
                                    }, contentAlignment = Alignment.Center) {
                                    val ring = if (selected) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                                        else Modifier
                                    Box(Modifier.size(40.dp).then(ring).padding(5.dp)
                                        .background(colorResource(accent.color), CircleShape))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
