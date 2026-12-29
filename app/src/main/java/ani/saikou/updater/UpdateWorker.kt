package ani.saikou.updater

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.*
import ani.saikou.R
import ani.saikou.loadData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    companion object {
        private const val CHANNEL = "app_releases"
        private const val VERSION = "release_version"

        @Synchronized
        fun automatic(context: Context) = loadData<Boolean>("check_update", context, toast = false) != false

        @Synchronized
        fun setAutomatic(context: Context, enabled: Boolean) {
            ani.saikou.saveData("check_update", enabled, context)
            schedule(context)
        }

        fun schedule(context: Context) {
            if (!automatic(context)) {
                WorkManager.getInstance(context).cancelUniqueWork(CHANNEL)
                clear(context)
                return
            }
            val request = PeriodicWorkRequestBuilder<UpdateWorker>(6, TimeUnit.HOURS)
                .setInitialDelay(6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(CHANNEL, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun clear(context: Context) {
            context.getSystemService(NotificationManager::class.java)?.cancel(CHANNEL, 0)
        }
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val context = applicationContext
        val manager = context.getSystemService(NotificationManager::class.java) ?: return@withContext Result.success()
        if (!automatic(context)) {
            clear(context)
            return@withContext Result.success()
        }
        if (!manager.areNotificationsEnabled() ||
            manager.getNotificationChannel(CHANNEL)?.importance == NotificationManager.IMPORTANCE_NONE
        ) return@withContext Result.success()

        val version = try {
            AppUpdater.findUpdate(context)?.version
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("UpdateWorker", "Release lookup failed", e)
            return@withContext if (runAttemptCount < 2) Result.retry() else Result.success()
        }
        if (version == null) {
            clear(context)
            return@withContext Result.success()
        }

        // Remember delivery even after the user taps or dismisses the notification.
        val prefs = context.getSharedPreferences(CHANNEL, Context.MODE_PRIVATE)
        if (prefs.getString(VERSION, null) == version) return@withContext Result.success()
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return@withContext Result.success()

        manager.createNotificationChannel(NotificationChannel(
            CHANNEL, context.getString(R.string.release_channel), NotificationManager.IMPORTANCE_DEFAULT
        ))
        val open = PendingIntent.getActivity(context, 0, Intent(context, UpdateActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.baseline_system_update_24)
            .setContentTitle(context.getString(R.string.release_title, version))
            .setContentText(context.getString(R.string.release_message))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        synchronized(Companion) {
            if (!isStopped && automatic(context)) {
                manager.notify(CHANNEL, 0, notification)
                prefs.edit().putString(VERSION, version).apply()
            }
        }
        Result.success()
    }
}
