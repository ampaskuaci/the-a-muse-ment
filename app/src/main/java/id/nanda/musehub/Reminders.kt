package id.nanda.musehub

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.util.Calendar

/** Penjadwal pengingat harian. Waktunya bisa telat beberapa menit saat HP hemat daya. */
object Reminders {

    fun scheduleAll(ctx: Context) {
        SlotStore(ctx).reminders().forEach { schedule(ctx, it) }
    }

    fun schedule(ctx: Context, r: Reminder) {
        val next = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, r.hour)
            set(Calendar.MINUTE, r.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        val am = ctx.getSystemService(AlarmManager::class.java)
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.timeInMillis, pending(ctx, r.id))
    }

    fun cancel(ctx: Context, reminderId: Int) {
        ctx.getSystemService(AlarmManager::class.java).cancel(pending(ctx, reminderId))
    }

    private fun pending(ctx: Context, reminderId: Int): PendingIntent {
        val intent = Intent(ctx, ReminderReceiver::class.java).putExtra("reminder_id", reminderId)
        return PendingIntent.getBroadcast(
            ctx, 5000 + reminderId, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }
}

/** Menerima alarm pengingat, dan memasang ulang semua pengingat setelah HP dinyalakan. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            Reminders.scheduleAll(ctx)
            val store = SlotStore(ctx)
            if (store.keepAlive) KeepAliveService.start(ctx)
            return
        }
        val id = intent.getIntExtra("reminder_id", -1)
        val store = SlotStore(ctx)
        val r = store.reminders().firstOrNull { it.id == id } ?: return
        val slot = store.slots().firstOrNull { it.id == r.slotId } ?: return
        val name = store.detectedName(slot.id).ifEmpty { slot.name }
        Notifier.createChannel(ctx)
        Notifier.showReminder(ctx, slot.id, name)
        store.addLog(slot.id, "Pengingat bangunkan berbunyi")
        Reminders.schedule(ctx, r)
    }
}
