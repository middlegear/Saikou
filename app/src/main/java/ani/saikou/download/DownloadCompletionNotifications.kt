package ani.saikou.download

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import ani.saikou.R

internal object DownloadCompletionNotifications {
    private const val LEGACY_CHANNEL = "download-completions"
    private const val CHANNEL = "download-completions-alerts"
    private const val ID = 7243

    fun show(context: Context, item: Download) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (!manager.areNotificationsEnabled() || (Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
        ) return

        try {
            // Android fixes alert behavior at channel creation. Preserve explicit user choices.
            val legacy = manager.getNotificationChannel(LEGACY_CHANNEL)
            val channel = if (legacy != null && (legacy.importance != NotificationManager.IMPORTANCE_LOW ||
                    (Build.VERSION.SDK_INT >= 29 && legacy.hasUserSetImportance()))) {
                LEGACY_CHANNEL
            } else {
                val alerts = NotificationChannel(
                    CHANNEL, context.getString(R.string.download_completions), NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    enableVibration(true)
                    setSound(Settings.System.DEFAULT_NOTIFICATION_URI, AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION).build())
                }
                manager.createNotificationChannel(alerts)
                if (legacy != null) manager.deleteNotificationChannel(LEGACY_CHANNEL)
                CHANNEL
            }
            val intent = Intent(context, DownloadsActivity::class.java).putExtra("manga", item.manga)
            val open = PendingIntent.getActivity(context, item.tab.ordinal, intent, PendingIntent.FLAG_IMMUTABLE)
            val notification = NotificationCompat.Builder(context, channel)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(item.title)
                .setContentText(context.getString(R.string.download_saved_label, item.label))
                .setContentIntent(open)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setAutoCancel(true)
                .build()
            manager.notify(item.id, ID, notification)
        } catch (e: SecurityException) {
            Log.w("SaikouDownloads", "Completion notification blocked", e)
        }
    }
}
