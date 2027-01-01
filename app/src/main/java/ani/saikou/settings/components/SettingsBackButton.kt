package ani.saikou.settings.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ani.saikou.R
import ani.saikou.settings.appearance.MaterialPalette

@Composable
internal fun SettingsBackButton(onBack: () -> Unit) {
    IconButton(onClick = onBack) {
        Icon(
            painterResource(R.drawable.ic_round_arrow_back_ios_new_24),
            contentDescription = stringResource(R.string.settings_back),
            tint = settingsAccent
        )
    }
}

@Composable
internal fun SettingsPageIcon(@DrawableRes icon: Int) {
    val material = MaterialPalette.current.material
    val colors = MaterialTheme.colorScheme
    val tile = if (material) colors.primaryContainer else settingsAccent.copy(alpha = .12f)
    Icon(
        painterResource(icon), contentDescription = null,
        modifier = Modifier.size(68.dp).background(tile, CircleShape).padding(15.dp),
        tint = if (material) colors.onPrimaryContainer else settingsAccent
    )
}
