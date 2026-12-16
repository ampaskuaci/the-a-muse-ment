package id.nanda.musehub

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

/** Semua notifikasi aplikasi. Saat jam sunyi, notifikasi tetap muncul tanpa suara. */
object Notifier {
    const val CH_TALK = "musetalk"
    const val CH_SLOT = "muse_slot"
    const val CH_REMIND = "muse_remind"
    const val CH_KEEP = "muse_keepalive"
    const val EXTRA_OPEN = "open"
    const val EXTRA_SLOT = "slot_id"
    const val KEEP_ID = 77

    const val KIND_MESSAGE = 1
    const val KIND_APPROVAL = 2
    const val KIND_IDLE = 3
    const val KIND_EXPIRED = 4

    fun createChannel(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_TALK, "Muse Talk", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CH_SLOT, "Aktivitas akun Muse", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CH_REMIND, "Pengingat", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CH_KEEP, "Layanan latar", NotificationManager.IMPORTANCE_MIN))
    }

    fun canPost(ctx: Context): Boolean = NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    private fun openIntent(ctx: Context, open: String, slotId: Int = -1) =
        Intent(ctx, MainActivity::class.java)
            .putExtra(EXTRA_OPEN, open)
            .putExtra(EXTRA_SLOT, slotId)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)

    /** Pesan baru di Muse Talk. */
    fun show(ctx: Context, title: String, body: String, tag: String) {
        post(ctx, CH_TALK, tag.ifEmpty { title }.hashCode(), 1, openIntent(ctx, "talk"), title, body)
    }

    /** Kejadian di slot: pesan masuk, approval, agen diam, sesi habis. */
    fun showSlot(ctx: Context, slotId: Int, kind: Int, title: String, body: String) {
        val code = 1000 + slotId * 10 + kind
        post(ctx, CH_SLOT, code, code, openIntent(ctx, "slot", slotId), title, body)
    }

    /** Pengingat terjadwal untuk membangunkan agen. */
    fun showReminder(ctx: Context, slotId: Int, name: String) {
        val code = 3000 + slotId
        post(
            ctx, CH_REMIND, code, code, openIntent(ctx, "wake", slotId),
            "Waktunya membangunkan $name", "Ketuk untuk menyalin pesan dan membuka slotnya."
        )
    }

    /** Notifikasi permanen untuk layanan jaga-hidup. */
    fun keepAlive(ctx: Context): Notification {
        val pending = PendingIntent.getActivity(
            ctx, 7, openIntent(ctx, "home"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(ctx, CH_KEEP)
            .setSmallIcon(android.R.drawable.stat_notify_sync_noanim)
            .setContentTitle("Muse Hub aktif")
            .setContentText("Menjaga slot dan Muse Talk tetap berjalan")
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(pending)
            .build()
    }

    @SuppressLint("MissingPermission")
    private fun post(ctx: Context, channel: String, id: Int, requestCode: Int, intent: Intent, title: String, body: String) {
        if (!canPost(ctx)) return
        val quiet = SlotStore(ctx).isQuietNow()
        val pending = PendingIntent.getActivity(
            ctx, requestCode, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(android.R.drawable.stat_notify_chat)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setSilent(quiet)
            .setContentIntent(pending)
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(id, notification)
        } catch (_: SecurityException) {
        }
    }
}
