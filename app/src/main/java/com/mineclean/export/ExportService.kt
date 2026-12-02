package com.mineclean.export

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.mineclean.MainActivity
import com.mineclean.R
import com.mineclean.data.RecentProject
import com.mineclean.data.RecentStore
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

/** Process-wide export state shared by the service and the UI. */
object ExportCoordinator {
    data class State(
        val active: Boolean = false, val stage: ExportStage = ExportStage.PREPARING,
        val progress: Float = 0f, val etaMs: Long? = null,
        val resultUri: Uri? = null, val error: String? = null, val cancelled: Boolean = false
    )

    val state = MutableStateFlow(State())
    @Volatile var cancelRequested = false
    @Volatile var pending: ExportRequest? = null

    fun start(ctx: Context, req: ExportRequest) {
        pending = req; cancelRequested = false
        state.value = State(active = true)
        ContextCompat.startForegroundService(ctx, Intent(ctx, ExportService::class.java))
    }

    fun cancel() { cancelRequested = true }
}

/** Foreground service so long exports survive the app going to background. */
class ExportService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val channel = "mineclean_export"

    override fun onBind(intent: Intent?): IBinder? = null

    private fun notif(pct: Int, text: String): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val cancel = PendingIntent.getService(this, 1, Intent(this, ExportService::class.java).setAction("cancel"), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, channel)
            .setSmallIcon(R.drawable.ic_eraser).setContentTitle("MINECLEAN").setContentText(text)
            .setProgress(100, pct, pct == 0).setOngoing(true).setOnlyAlertOnce(true)
            .setContentIntent(open).addAction(0, "Cancel", cancel).build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "cancel") { ExportCoordinator.cancel(); return START_NOT_STICKY }
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(channel, "Export", NotificationManager.IMPORTANCE_LOW))
        startForeground(1, notif(0, "Preparing"), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        val req = ExportCoordinator.pending
        if (req == null) { stopSelf(); return START_NOT_STICKY }
        ExportCoordinator.pending = null
        scope.launch {
            val st = ExportCoordinator.state
            try {
                val uri = VideoExporter(applicationContext).export(req, { p ->
                    st.value = ExportCoordinator.State(active = true, stage = p.stage, progress = p.fraction, etaMs = p.etaMs)
                    nm.notify(1, notif((p.fraction * 100).toInt(), "Removing controls"))
                }, { ExportCoordinator.cancelRequested })
                RecentStore(applicationContext).add(RecentProject(req.info.name, uri.toString(), System.currentTimeMillis(), req.info.displayWidth, req.info.displayHeight))
                st.value = ExportCoordinator.State(resultUri = uri, progress = 1f)
            } catch (e: ExportCancelled) {
                st.value = ExportCoordinator.State(cancelled = true)
            } catch (e: Throwable) {
                st.value = ExportCoordinator.State(error = e.message ?: e.javaClass.simpleName)
            } finally {
                req.release()
                stopForeground(STOP_FOREGROUND_REMOVE); stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
