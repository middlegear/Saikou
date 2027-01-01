package ani.saikou.settings.components

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.saikou.R
import ani.saikou.compose.*

@Composable
private fun SectionTitle(label: Int) {
    Text(
        stringResource(label),
        Modifier
            .padding(start = 12.dp, bottom = 8.dp)
            .semantics { heading() },
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = if (LocalCustomPalette.current) MaterialTheme.colorScheme.primary else if (MaterialTheme.colorScheme.background == BgBlack) Violet400 else Pink700
    )
}

@Composable
internal fun SettingsGroup(label: Int, content: @Composable () -> Unit) {
    Spacer(Modifier.height(18.dp))
    SectionTitle(label)
    Column(
        Modifier.clip(RoundedCornerShape(22.dp)),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        content = { content() }
    )
}

@Composable
internal fun Destination(icon: ImageVector, title: Int, enabled: Boolean = true, click: () -> Unit) =
    Destination(rememberVectorPainter(icon), title, enabled, click)

@Composable
internal fun Destination(icon: Painter, title: Int, enabled: Boolean = true, click: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .settingsRow()
            .alpha(if (enabled) 1f else 0.38f)
            .clickable(enabled = enabled, role = Role.Button, onClick = click)
            .padding(horizontal = 16.dp, vertical = 17.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            icon,
            null,
            Modifier.size(24.dp),
            tint = settingsAccent
        )
        Text(
            stringResource(title),
            Modifier
                .weight(1f)
                .padding(horizontal = 14.dp),
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold
        )
        Icon(
            Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            null,
            tint = colors.onSurface.copy(alpha = 0.55f)
        )
    }
}

@Composable
internal fun ThemePicker(mode: Boolean?, onTheme: (Boolean?) -> Unit) {
    Surface(color = settingsBackground, contentColor = MaterialTheme.colorScheme.onBackground) {
        Column(Modifier.padding(top = 14.dp)) {
            SectionTitle(R.string.theme)
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max)
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ThemeChoice(null, R.string.pref_appearance_darkmode_system, mode == null, onTheme)
                ThemeChoice(false, R.string.pref_appearance_darkmode_light, mode == false, onTheme)
                ThemeChoice(true, R.string.pref_appearance_darkmode_dark, mode == true, onTheme)
            }
        }
    }
}

@Composable
private fun RowScope.ThemeChoice(
    mode: Boolean?,
    label: Int,
    selected: Boolean,
    choose: (Boolean?) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    val accent = settingsAccent
    Column(
        Modifier
            .weight(1f)
            .fillMaxHeight()
            .clip(shape)
            .background(if (selected) accent.copy(alpha = 0.12f) else colors.onSurface.copy(alpha = 0.05f))
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) accent else colors.onSurface.copy(alpha = 0.12f),
                shape
            )
            .selectable(selected, role = Role.RadioButton, onClick = { choose(mode) })
            .padding(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(62.dp)
                .clip(RoundedCornerShape(11.dp))
                .border(1.dp, colors.onSurface.copy(alpha = 0.08f), RoundedCornerShape(11.dp))
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                // One miniature screen, split down the middle for the system option.
                fun preview(dark: Boolean) {
                    val ink = if (dark) Color.White else BgBlack
                    val pink = accent
                    drawRect(if (dark) Color(0xFF28232A) else Color.White)
                    drawCircle(pink, h * .07f, Offset(w * .15f, h * .21f))
                    drawRoundRect(
                        ink.copy(.7f),
                        Offset(w * .27f, h * .18f),
                        Size(w * .34f, h * .06f),
                        CornerRadius(4.dp.toPx())
                    )
                    for (index in 0..2) {
                        val x = w * (.09f + index * .285f)
                        drawRoundRect(
                            if (index == 0) pink.copy(.7f) else ink.copy(.16f),
                            Offset(x, h * .37f),
                            Size(w * .245f, h * .43f),
                            CornerRadius(4.dp.toPx())
                        )
                        drawRoundRect(
                            ink.copy(.4f),
                            Offset(x, h * .86f),
                            Size(w * .18f, h * .035f),
                            CornerRadius(2.dp.toPx())
                        )
                    }
                }
                preview(mode == true)
                if (mode == null) clipRect(left = w / 2) { preview(true) }
            }
            if (selected) {
                Icon(
                    Icons.Rounded.Check,
                    null,
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .background(accent, CircleShape)
                        .padding(3.dp)
                        .size(14.dp),
                    tint = if (LocalCustomPalette.current) MaterialTheme.colorScheme.onPrimary else if (accent == Pink700) Color.White else BgBlack
                )
            }
        }
        Text(
            stringResource(label),
            Modifier.padding(top = 7.dp),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) accent else colors.onSurface,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
