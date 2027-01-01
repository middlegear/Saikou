package ani.saikou.settings.components

import android.content.Intent
import androidx.activity.compose.setContent
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import com.google.android.material.color.MaterialColors
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import ani.saikou.R
import ani.saikou.compose.*
import ani.saikou.initActivity
import ani.saikou.loadData
import ani.saikou.saveData
import ani.saikou.settings.UserInterfaceSettings

internal fun AppCompatActivity.settingsPage(
    title: Int, artwork: Int, content: @Composable () -> Unit
) {
    initActivity(this)
    setContent {
        SaikouTheme {
            SettingsFrame(title, { onBackPressedDispatcher.onBackPressed() },
                { SettingsPageIcon(artwork) }, content)
        }
    }
}

internal fun AppCompatActivity.openSettingsPage(activity: Class<*>) {
    startActivity(Intent(this, activity))
}

internal val settingsAccent: Color
    @Composable get() {
        val colors = MaterialTheme.colorScheme
        return if (LocalCustomPalette.current) colors.primary else if (colors.background == BgBlack) Pink200 else Pink700
    }

internal val settingsBackground: Color
    @Composable get() = Color(MaterialColors.getColor(
        LocalContext.current, android.R.attr.colorBackground, MaterialTheme.colorScheme.background.toArgb()
    ))

internal val settingsCard: Color
    @Composable get() = if (LocalCustomPalette.current) MaterialTheme.colorScheme.surfaceContainer else if (MaterialTheme.colorScheme.background == BgBlack) surfaceVariantDark else Color(0xFFFAFAFC)

@Composable
internal fun SettingsFrame(
    title: Int, back: () -> Unit, artwork: @Composable () -> Unit,
    content: @Composable () -> Unit
) {
    Surface(Modifier.fillMaxSize(), color = settingsBackground, contentColor = MaterialTheme.colorScheme.onBackground) {
        Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 680.dp).fillMaxWidth()
                .verticalScroll(rememberScrollState()).padding(bottom = 30.dp)) {
                SettingsHeader(title, back, artwork = artwork)
                Column(Modifier.padding(horizontal = 18.dp)) { content() }
            }
        }
    }
}

@Composable
internal fun SettingsHeader(title: Int, back: () -> Unit, inset: androidx.compose.ui.unit.Dp = 0.dp, artwork: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().offset(x = 6.dp - inset).padding(top = 6.dp)) {
        SettingsBackButton(back)
    }
    Row(Modifier.fillMaxWidth().padding(start = 22.dp - inset, end = 18.dp - inset, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(title), Modifier.weight(1f).padding(end = 12.dp).semantics { heading() },
            style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        artwork()
    }
}

@Composable
internal fun Modifier.settingsRow() = fillMaxWidth().clip(RoundedCornerShape(4.dp))
    .background(settingsCard)

@Composable
internal fun SettingsLabel(label: Int, detail: String? = null, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(stringResource(label), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        if (!detail.isNullOrBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(detail, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .76f))
        }
    }
}

@Composable
internal fun SettingsToggle(
    title: Int, checked: Boolean, enabled: Boolean = true,
    onChange: (Boolean) -> Unit
) {
    Row(Modifier.settingsRow().toggleable(checked, enabled, Role.Switch, onValueChange = onChange)
        .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        SettingsLabel(title, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Switch(
            checked = checked, enabled = enabled, onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedTrackColor = settingsAccent,
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                uncheckedThumbColor = MaterialTheme.colorScheme.outline
            )
        )
    }
}

@Composable
internal fun ValueRow(title: Int, value: String, onClick: () -> Unit) {
    Row(Modifier.settingsRow().clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        SettingsLabel(title, value, Modifier.weight(1f).padding(end = 12.dp))
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = .6f))
    }
}

@Composable
internal fun ChoiceRow(title: Int, options: List<String>, selected: Int, choose: (Int) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    var width by remember { mutableIntStateOf(0) }
    val menuWidth = with(LocalDensity.current) { width.toDp() }
    Box(Modifier.onSizeChanged { width = it.width }) {
        Row(Modifier.settingsRow().clickable(enabled = options.isNotEmpty(), role = Role.Button) { open = true }
            .padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            SettingsLabel(title, options.getOrNull(selected) ?: options.firstOrNull().orEmpty(), Modifier.weight(1f))
            Icon(Icons.Rounded.KeyboardArrowDown, null, tint = colors.onSurface.copy(alpha = .76f))
        }
        DropdownMenu(expanded = open, modifier = Modifier.width(menuWidth), onDismissRequest = { open = false },
            shape = RoundedCornerShape(16.dp),
            containerColor = settingsCard) {
            options.forEachIndexed { index, label ->
                DropdownMenuItem(
                    text = { Text(label, color = colors.onSurface,
                        fontWeight = if (index == selected) FontWeight.Bold else FontWeight.Normal) },
                    modifier = if (index == selected) Modifier.background(colors.primary.copy(alpha = .16f)) else Modifier,
                    onClick = { open = false; choose(index) }
                )
            }
        }
    }
}

@Composable
internal fun LayoutRow(title: Int, labels: List<String>, icons: List<Int>, selected: Int, choose: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val accent = settingsAccent
    Row(Modifier.settingsRow().padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        SettingsLabel(title, labels.getOrNull(selected), Modifier.weight(1f))
        Row(Modifier.selectableGroup()) {
            icons.forEachIndexed { index, icon ->
                val active = selected == index
                Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp))
                    .background(if (active) accent.copy(alpha = .16f) else Color.Transparent)
                    .selectable(active, role = Role.RadioButton) { choose(index) },
                    contentAlignment = Alignment.Center) {
                    Icon(painterResource(icon), labels[index], Modifier.size(26.dp),
                        tint = if (active) accent else colors.onSurface.copy(alpha = .72f))
                }
            }
        }
    }
}

@Composable
internal fun ChoiceDialog(title: Int, options: List<String>, selected: Int, close: () -> Unit, choose: (Int) -> Unit) {
    SettingsDialog(title, close) {
        options.forEachIndexed { index, label ->
            Row(Modifier.fillMaxWidth().clickable { close(); choose(index) }.heightIn(min = 50.dp),
                verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected == index, onClick = null)
                Text(label, Modifier.padding(start = 14.dp))
            }
        }
    }
}

@Composable
internal fun SettingsDialog(
    title: Int, close: () -> Unit, save: (() -> Unit)? = null, valid: Boolean = true,
    content: @Composable ColumnScope.() -> Unit
) {
    AlertDialog(onDismissRequest = close, title = { Text(stringResource(title)) },
        containerColor = settingsCard,
        tonalElevation = 0.dp,
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                    content()
                }
            }
        },
        confirmButton = {
            if (save != null) TextButton(onClick = { save(); close() }, enabled = valid) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = { TextButton(onClick = close) { Text(stringResource(android.R.string.cancel)) } })
}

@Composable
internal fun MultiChoiceRow(
    title: Int, options: List<String>, selected: List<Int>,
    summary: String, save: (List<Int>) -> Unit
) {
    var open by rememberSaveable { mutableStateOf(false) }
    ValueRow(title, summary) { open = true }
    if (open) {
        val draft = remember { mutableStateListOf<Int>().apply { addAll(selected) } }
        SettingsDialog(title, { open = false }, { save(draft.sorted()) }) {
            options.forEachIndexed { index, label ->
                Row(Modifier.fillMaxWidth().toggleable(index in draft, role = Role.Checkbox) {
                    if (it) draft.add(index) else draft.remove(index)
                }.heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(index in draft, onCheckedChange = null)
                    Text(label, Modifier.padding(start = 12.dp))
                }
            }
        }
    }
}

@Composable
internal fun EditSetting(
    title: Int, value: String, type: KeyboardType, hint: String = "",
    valid: (String) -> Boolean, save: (String) -> Unit
) {
    var open by rememberSaveable { mutableStateOf(false) }
    ValueRow(title, value.ifBlank { hint }) { open = true }
    if (open) {
        var draft by remember { mutableStateOf(value) }
        SettingsDialog(title, { open = false }, { save(draft.trim()) }, valid(draft.trim())) {
            OutlinedTextField(draft, { draft = it }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = type),
                isError = !valid(draft.trim()), placeholder = { Text(hint) })
        }
    }
}

@Composable
internal fun SettingsSlider(
    title: Int, value: Float, range: ClosedFloatingPointRange<Float>, steps: Int,
    label: (Float) -> String, save: (Float) -> Unit
) {
    var draft by remember(value) { mutableFloatStateOf(value.coerceIn(range)) }
    Column(Modifier.settingsRow().padding(horizontal = 16.dp, vertical = 12.dp)) {
        SettingsLabel(title, label(draft))
        Slider(draft, { draft = it }, valueRange = range, steps = steps, onValueChangeFinished = { save(draft) })
    }
}

internal fun AppCompatActivity.readUI() =
    loadData<UserInterfaceSettings>("ui_settings", this, false) ?: UserInterfaceSettings()

internal fun AppCompatActivity.updateUI(change: UserInterfaceSettings.() -> Unit): UserInterfaceSettings {
    val updated = readUI().apply(change)
    saveData("ui_settings", updated, this)
    return updated
}
