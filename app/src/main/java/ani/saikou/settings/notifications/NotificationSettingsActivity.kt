package ani.saikou.settings.notifications

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.runtime.*
import ani.saikou.R
import ani.saikou.loadData
import ani.saikou.saveData
import ani.saikou.settings.*
import ani.saikou.settings.components.Destination
import ani.saikou.settings.components.SettingsGroup
import ani.saikou.settings.components.SettingsToggle
import ani.saikou.settings.components.settingsPage
import ani.saikou.subcriptions.Notifications

class NotificationSettingsActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settingsPage(R.string.notifications, R.drawable.rounded_notifications_24) {
            var enabled by remember { mutableStateOf(loadData<Boolean>("subscription_checking_notifications", this, false) ?: true) }
            var anime by remember { mutableStateOf(loadData<Boolean>("anime_notifications", this, false) ?: true) }
            SettingsGroup(R.string.general) {
                SettingsToggle(R.string.settings_notifications_enabled, enabled) {
                    enabled = it
                    saveData("subscription_checking_notifications", it, this)
                    if (it) Notifications.createChannel(this, "subscription_checking",
                        getString(R.string.checking_subscriptions_title), silent = true)
                    else Notifications.deleteChannel(this, "subscription_checking")
                }
                SettingsToggle(R.string.settings_anime_releases, anime, enabled = enabled) {
                    anime = it
                    saveData("anime_notifications", it, this)
                }
                Destination(Icons.Rounded.Notifications, R.string.settings_notification_channels) {
                    Notifications.openSettings(this, null)
                }
            }
        }
    }
}
