package ani.saikou.download

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import ani.saikou.R
import ani.saikou.toast

internal object DownloadFailureNotifications {
    const val ITEM_ID = "failedDownloadId"
    private const val CHANNEL = "download-failures"
    private const val ID = 7242

    fun show(context: Context, item: Download) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val label = if (item.novel) item.number else item.label
        val title = context.getString(R.string.download_failed_title, label)
        val details = "${item.title}\n${item.state}"
        try {
            if (!manager.areNotificationsEnabled() || (Build.VERSION.SDK_INT >= 33 &&
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)) {
                toast("$title · ${item.state}")
                return
            }
            manager.createNotificationChannel(NotificationChannel(
                CHANNEL, context.getString(R.string.download_failures), NotificationManager.IMPORTANCE_DEFAULT
            ))
            if (manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE) {
                toast("$title · ${item.state}")
                return
            }

            val intent = Intent(context, DownloadsActivity::class.java)
                .setData(Uri.parse("saikou://downloads/failed/${item.id}"))
                .putExtra(ITEM_ID, item.id)
            val open = PendingIntent.getActivity(context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val notification = NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_round_download_24)
                .setContentTitle(title)
                .setContentText("${item.title} · ${item.state}")
                .setStyle(NotificationCompat.BigTextStyle().bigText(details))
                .setContentIntent(open)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setAutoCancel(true)
                .build()
            manager.notify(item.id, ID, notification)
        } catch (e: SecurityException) {
            Log.w("SaikouDownloads", "Download notification blocked", e)
            toast("$title · ${item.state}")
        }
    }

    fun clear(context: Context, item: Download) {
        context.getSystemService(NotificationManager::class.java).cancel(item.id, ID)
    }
}
