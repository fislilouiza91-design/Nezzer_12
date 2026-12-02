package com.cookiegames.smartcookie.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.cookiegames.smartcookie.R

class SearchWidget : AppWidgetProvider() {

    override fun onUpdate(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { appWidgetId ->
            
            val intent = Intent().apply {
                setClassName(context.packageName, "com.cookiegames.smartcookie.MainActivity")
            }

            val pendingIntent: PendingIntent = PendingIntent.getActivity(
                context, 
                0, 
                intent, 
                PendingIntent.FLAG_IMMUTABLE
            )

            val views: RemoteViews = RemoteViews(
                    context.packageName,
                    R.layout.search_widget
            ).apply {
                //setOnClickPendingIntent(R.id.search_widget_button, pendingIntent)
            }


            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
