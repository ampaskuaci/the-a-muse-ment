package id.nanda.musehub

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat

/**
 * Layanan latar ringan. Tidak menjalankan apa pun sendiri; keberadaannya
 * membuat Android tidak mudah menutup Muse Hub sehingga slot dan Muse Talk
 * tetap hidup dan notifikasi tetap jalan.
 */
class KeepAliveService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Notifier.createChannel(this)
        val notification = Notifier.keepAlive(this)
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(Notifier.KEEP_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(Notifier.KEEP_ID, notification)
        }
        return START_STICKY
    }

    companion object {
        fun start(ctx: Context) {
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, KeepAliveService::class.java))
            } catch (_: Exception) {
            }
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, KeepAliveService::class.java))
        }
    }
}
