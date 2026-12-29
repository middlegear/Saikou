package ani.saikou.settings

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import ani.saikou.R

@Composable
internal fun SettingsBackButton(onBack: () -> Unit) {
    IconButton(onClick = onBack) {
        Icon(
            painterResource(R.drawable.ic_round_arrow_back_ios_new_24),
            contentDescription = stringResource(R.string.settings_back)
        )
    }
}

@Composable
internal fun SettingsPageIcon(@DrawableRes icon: Int) {
    Icon(
        painterResource(icon), contentDescription = null,
        modifier = Modifier.size(68.dp).background(colorResource(R.color.settings_tile), CircleShape).padding(15.dp),
        tint = colorResource(R.color.settings_accent)
    )
}
