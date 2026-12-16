package id.nanda.musehub

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/** Widget layar utama: ringkasan slot aktif, pesan, approval, dan agen diam. */
class SummaryWidget : AppWidgetProvider() {

    override fun onUpdate(ctx: Context, manager: AppWidgetManager, ids: IntArray) = update(ctx)

    companion object {
        fun update(ctx: Context) {
            val manager = AppWidgetManager.getInstance(ctx)
            val ids = manager.getAppWidgetIds(ComponentName(ctx, SummaryWidget::class.java))
            if (ids.isEmpty()) return
            val parts = SlotStore(ctx).summary.split("|")
            fun part(i: Int, fallback: String) = parts.getOrNull(i)?.takeIf { it.isNotEmpty() } ?: fallback
            val views = RemoteViews(ctx.packageName, R.layout.widget_summary)
            views.setTextViewText(R.id.widget_active, part(0, "0/0"))
            views.setTextViewText(R.id.widget_messages, part(1, "0"))
            views.setTextViewText(R.id.widget_approvals, part(2, "0"))
            views.setTextViewText(R.id.widget_idle, part(3, "0"))
            val intent = Intent(ctx, MainActivity::class.java)
                .putExtra(Notifier.EXTRA_OPEN, "monitor")
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
            val pending = PendingIntent.getActivity(
                ctx, 9, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            views.setOnClickPendingIntent(R.id.widget_root, pending)
            manager.updateAppWidget(ids, views)
        }
    }
}
