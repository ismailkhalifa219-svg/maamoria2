package com.ismail.maamoria2.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.ismail.maamoria2.MainActivity
import com.ismail.maamoria2.R
import com.ismail.maamoria2.data.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.LocalDate

class MaamoriaWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        updateAllWidgets(context)
    }

    companion object {
        fun updateAllWidgets(context: Context) {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val componentName = ComponentName(context, MaamoriaWidget::class.java)
            val appWidgetIds = appWidgetManager.getAppWidgetIds(componentName)
            if (appWidgetIds.isEmpty()) return

            CoroutineScope(Dispatchers.IO).launch {
                val db = AppDatabase.getDatabase(context)
                val today = LocalDate.now()
                val tomorrow = today.plusDays(1)
                val ymPrefix = today.toString().take(7)
                val shifts = try {
                    db.appDao().getShiftsForMonth(ymPrefix).first()
                } catch (_: Exception) { emptyList() }

                val todayShift = shifts.find { it.date == today.toString() }?.shiftType ?: "غير محدد"
                val tomorrowShift = shifts.find { it.date == tomorrow.toString() }?.shiftType ?: "غير محدد"

                val launchIntent = Intent(context, MainActivity::class.java)
                val pendingIntent = PendingIntent.getActivity(
                    context, 0, launchIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                for (id in appWidgetIds) {
                    val views = RemoteViews(context.packageName, R.layout.widget_maamoria)
                    views.setTextViewText(R.id.tvWidgetDate, "اليوم: $today")
                    views.setTextViewText(R.id.tvWidgetToday, "شيفت اليوم: $todayShift")
                    views.setTextViewText(R.id.tvWidgetTomorrow, "غداً ($tomorrow): $tomorrowShift")
                    views.setOnClickPendingIntent(R.id.widgetRoot, pendingIntent)
                    appWidgetManager.updateAppWidget(id, views)
                }
            }
        }
    }
}
