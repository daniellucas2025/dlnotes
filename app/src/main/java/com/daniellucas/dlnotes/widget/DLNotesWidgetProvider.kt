package com.daniellucas.dlnotes.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.daniellucas.dlnotes.MainActivity
import com.daniellucas.dlnotes.R

class DLNotesWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (appWidgetId in appWidgetIds) {
            val views = RemoteViews(context.packageName, R.layout.widget_dlnotes)
            views.setOnClickPendingIntent(R.id.widget_btn_new, actionPendingIntent(context, "new_note", 101))
            views.setOnClickPendingIntent(R.id.widget_btn_audio, actionPendingIntent(context, "record_audio", 102))
            views.setOnClickPendingIntent(R.id.widget_btn_last, actionPendingIntent(context, "last_note", 103))
            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }

    private fun actionPendingIntent(ctx: Context, action: String, reqCode: Int): PendingIntent {
        val intent = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("widget_action", action)
        }
        return PendingIntent.getActivity(
            ctx,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
