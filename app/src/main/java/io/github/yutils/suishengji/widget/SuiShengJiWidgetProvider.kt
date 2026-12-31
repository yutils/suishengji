package io.github.yutils.suishengji.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import io.github.yutils.suishengji.MainActivity
import io.github.yutils.suishengji.R
import io.github.yutils.suishengji.core.i18n.L10n

class SuiShengJiWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (id in appWidgetIds) updateWidget(context, appWidgetManager, id)
    }

    companion object {
        fun updateAll(context: Context, subtitle: String? = null) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, SuiShengJiWidgetProvider::class.java))
            for (id in ids) updateWidget(context, mgr, id, subtitle)
        }

        private fun updateWidget(context: Context, mgr: AppWidgetManager, widgetId: Int, subtitle: String? = null) {
            val intent = Intent(context, MainActivity::class.java).apply {
                action = "io.github.yutils.suishengji.action.QUICK_RECORD"
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pi = PendingIntent.getActivity(
                context, 901, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val views = RemoteViews(context.packageName, R.layout.widget_initial).apply {
                setTextViewText(R.id.widget_title, L10n.t("随声记"))
                setTextViewText(R.id.widget_subtitle, subtitle ?: L10n.t("点击离线转写"))
                setInt(R.id.widget_root, "setBackgroundColor", 0xFF0F766E.toInt())
                setOnClickPendingIntent(R.id.widget_root, pi)
            }
            mgr.updateAppWidget(widgetId, views)
        }
    }
}
