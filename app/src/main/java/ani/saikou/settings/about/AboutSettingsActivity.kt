package ani.saikou.settings.about

import androidx.compose.material.icons.automirrored.rounded.Send

import android.os.Build.BRAND
import android.os.Build.DEVICE
import android.os.Build.SUPPORTED_ABIS
import android.os.Build.VERSION.CODENAME
import android.os.Build.VERSION.RELEASE
import android.os.Build.VERSION.SDK_INT
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ani.saikou.BuildConfig
import ani.saikou.R
import ani.saikou.copyToClipboard
import ani.saikou.openLinkInBrowser
import ani.saikou.settings.*
import ani.saikou.settings.components.Destination
import ani.saikou.settings.components.SettingsDialog
import ani.saikou.settings.components.SettingsGroup
import ani.saikou.settings.components.settingsPage
import ani.saikou.toast

class AboutSettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settingsPage(R.string.about, R.drawable.ic_round_info_24) {
            var dialog by rememberSaveable { mutableIntStateOf(0) }
            SettingsGroup(R.string.settings_help) {
                Destination(Icons.Rounded.Group, R.string.settings_developers) { dialog = R.string.settings_developers }
                Destination(Icons.Rounded.Code, R.string.settings_credits) { dialog = R.string.settings_credits }
                Destination(Icons.Rounded.Info, R.string.disclaimer) { dialog = R.string.disclaimer }
            }
            SettingsGroup(R.string.settings_support) {
                Destination(Icons.Rounded.Favorite, R.string.settings_coffee) {
                    openLinkInBrowser("https://www.buymeacoffee.com/brahmkshatriya")
                }
                Destination(painterResource(R.drawable.ic_discord), R.string.settings_discord_label) { openLinkInBrowser(getString(R.string.discord)) }
                Destination(painterResource(R.drawable.ic_github), R.string.settings_github) { openLinkInBrowser(getString(R.string.github)) }
                Destination(Icons.AutoMirrored.Rounded.Send, R.string.settings_telegram) { openLinkInBrowser(getString(R.string.telegram)) }
            }
            Text(getString(R.string.version_current, BuildConfig.VERSION_NAME),
                Modifier.fillMaxWidth().combinedClickable(onClick = { copyInfo() }, onLongClick = { copyInfo() })
                    .padding(vertical = 20.dp), textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = .78f))
            if (dialog != 0) {
                SettingsDialog(dialog, { dialog = 0 }) {
                    when (dialog) {
                        R.string.disclaimer -> Text(getString(R.string.full_disclaimer))
                        R.string.settings_developers -> Contributors(developers)
                        R.string.settings_credits -> Contributors(forks)
                    }
                }
            }
        }
    }

    private fun copyInfo() {
        fun getArch(): String {
            SUPPORTED_ABIS.forEach {
                when (it) {
                    "arm64-v8a" -> return "aarch64"
                    "armeabi-v7a" -> return "arm"
                    "x86_64" -> return "x86_64"
                    "x86" -> return "i686"
                }
            }
            return System.getProperty("os.arch") ?: System.getProperty("os.product.cpu.abi")
            ?: "Unknown Architecture"
        }

        val info = """
            Saikou Version: ${BuildConfig.VERSION_NAME}
            Device: $BRAND $DEVICE
            Architecture: ${getArch()}
            OS Version: $CODENAME $RELEASE ($SDK_INT)
        """.trimIndent()

        copyToClipboard(info, false)
        toast(getString(R.string.copied_device_info))
    }
}
