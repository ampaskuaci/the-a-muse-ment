package id.nanda.musehub

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/** Notifikasi Android: Muse Talk dan kejadian di slot akun. */
object Notifier {
    const val CH_TALK = "musetalk"
    const val CH_SLOT = "muse_slot"
    const val EXTRA_OPEN = "open"
    const val EXTRA_SLOT = "slot_id"

    const val KIND_MESSAGE = 1
    const val KIND_APPROVAL = 2
    const val KIND_IDLE = 3
    const val KIND_EXPIRED = 4

    fun createChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_TALK, "Muse Talk", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CH_SLOT, "Aktivitas akun Muse", NotificationManager.IMPORTANCE_HIGH))
    }

    fun canPost(ctx: Context): Boolean = NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    /** Pesan baru di Muse Talk. */
    fun show(ctx: Context, title: String, body: String, tag: String) {
        val intent = Intent(ctx, MainActivity::class.java).putExtra(EXTRA_OPEN, "talk")
        post(ctx, CH_TALK, tag.ifEmpty { title }.hashCode(), 1, intent, title, body)
    }

    /** Kejadian di slot: pesan masuk, approval, agen diam, sesi habis. */
    fun showSlot(ctx: Context, slotId: Int, kind: Int, title: String, body: String) {
        val intent = Intent(ctx, MainActivity::class.java)
            .putExtra(EXTRA_OPEN, "slot")
            .putExtra(EXTRA_SLOT, slotId)
        val code = 1000 + slotId * 10 + kind
        post(ctx, CH_SLOT, code, code, intent, title, body)
    }

    @SuppressLint("MissingPermission")
    private fun post(ctx: Context, channel: String, id: Int, requestCode: Int, intent: Intent, title: String, body: String) {
        if (!canPost(ctx)) return
        intent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pending = PendingIntent.getActivity(
            ctx, requestCode, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(id, notification)
        } catch (_: SecurityException) {
        }
    }
}
