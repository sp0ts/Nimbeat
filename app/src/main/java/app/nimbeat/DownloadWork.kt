package app.nimbeat

import app.nimbeat.R

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.nimbeat.library.DownloadState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Descargas sin conexión en segundo plano (D-141). Las descargas las hace la biblioteca ([app.nimbeat.library.Downloads]);
 * este trabajo de WorkManager solo mantiene viva la app mientras queden, con una notificación de progreso y un botón
 * Detener. Si Android cierra el proceso, WorkManager lo vuelve a lanzar y la cola (guardada en un archivo) sigue.
 */
class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val downloads = (applicationContext as NimbeatApp).library.downloads
        // En un proceso nuevo, la cola guardada se carga en un momento.
        withTimeoutOrNull(5000) { downloads.state.first { it.active } } ?: return Result.success()
        runCatching { setForeground(info(downloads.state.value)) }   // Android puede no dejarlo desde segundo plano: sigue igual
        var last = 0L
        downloads.state.takeWhile { it.active }.collect { st ->
            val now = System.currentTimeMillis()
            if (now - last >= 1000) { last = now; runCatching { setForeground(info(st)) } }
        }
        delay(300)
        return Result.success()
    }

    override suspend fun getForegroundInfo(): ForegroundInfo =
        info((applicationContext as NimbeatApp).library.downloads.state.value)

    private fun info(st: DownloadState): ForegroundInfo {
        val n = notification(applicationContext, st)
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(NOTIFICATION_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(NOTIFICATION_ID, n)
    }

    companion object {
        private const val WORK = "offline-downloads"
        private const val CHANNEL = "downloads"
        private const val NOTIFICATION_ID = 4101

        /** Lanza el trabajo si no está corriendo (lo llama la app cuando la cola tiene algo). */
        fun start(context: Context) {
            runCatching {
                val req = OneTimeWorkRequestBuilder<DownloadWorker>()
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .build()
                WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.KEEP, req)
            }
        }

        internal fun notification(context: Context, st: DownloadState): android.app.Notification {
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.dlw_channel), NotificationManager.IMPORTANCE_LOW).apply {
                    description = context.getString(R.string.dlw_channel_desc)
                })
            }
            val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
            val stop = PendingIntent.getBroadcast(context, 1, Intent(context, DownloadStopReceiver::class.java), PendingIntent.FLAG_IMMUTABLE)
            val total = st.queued + st.done
            return NotificationCompat.Builder(context, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(context.resources.getQuantityString(R.plurals.dlw_downloading, st.queued, st.queued))
                .setContentText(st.current.ifEmpty { context.getString(R.string.dlw_offline) })
                .setProgress(total.coerceAtLeast(1), st.done, total == 0)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setContentIntent(open)
                .addAction(0, context.getString(R.string.dp_stop), stop)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .build()
        }
    }
}

/** El botón Detener de la notificación: vacía la cola (lo ya descargado queda). */
class DownloadStopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        (context.applicationContext as NimbeatApp).library.downloads.cancelAll()
    }
}
