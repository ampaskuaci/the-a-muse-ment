package id.nanda.musehub

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/** Notifikasi Android untuk pesan baru di Muse Talk. */
object Notifier {
    const val CHANNEL = "musetalk"
    const val EXTRA_OPEN = "open"

    fun createChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Muse Talk", NotificationManager.IMPORTANCE_HIGH)
        )
    }

    fun canPost(ctx: Context): Boolean = NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    @SuppressLint("MissingPermission")
    fun show(ctx: Context, title: String, body: String, tag: String) {
        if (!canPost(ctx)) return
        val intent = Intent(ctx, MainActivity::class.java)
            .putExtra(EXTRA_OPEN, "talk")
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(
            ctx, 1, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(tag.ifEmpty { title }.hashCode(), notification)
        } catch (_: SecurityException) {
        }
    }
}
