package com.ismail.maamoria2.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.widget.RemoteViews
import com.ismail.maamoria2.MainActivity
import com.ismail.maamoria2.R
import com.ismail.maamoria2.data.AppDatabase
import com.ismail.maamoria2.data.ShiftDayEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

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
                val startOfWeek = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.SATURDAY))
                val ym1 = startOfWeek.toString().take(7)
                val ym2 = startOfWeek.plusDays(27).toString().take(7)

                val shiftsMap = mutableMapOf<String, ShiftDayEntity>()
                try {
                    db.appDao().getShiftsForMonth(ym1).first().forEach { shiftsMap[it.date] = it }
                    if (ym2 != ym1) {
                        db.appDao().getShiftsForMonth(ym2).first().forEach { shiftsMap[it.date] = it }
                    }
                } catch (_: Exception) { }

                val bmp = renderCalendarBitmap(today, startOfWeek, shiftsMap)
                val launchIntent = Intent(context, MainActivity::class.java)
                val pendingIntent = PendingIntent.getActivity(
                    context, 0, launchIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                for (id in appWidgetIds) {
                    val views = RemoteViews(context.packageName, R.layout.widget_maamoria)
                    views.setImageViewBitmap(R.id.ivWidgetCalendar, bmp)
                    views.setOnClickPendingIntent(R.id.widgetRoot, pendingIntent)
                    appWidgetManager.updateAppWidget(id, views)
                }
            }
        }
        private fun renderCalendarBitmap(
            today: LocalDate,
            startSaturday: LocalDate,
            shiftsMap: Map<String, ShiftDayEntity>
        ): Bitmap {
            val w = 720
            val h = 760
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)

            // خلفية داكنة شفافة بنسبة 78% مطابقة للصورة
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(198, 18, 26, 33)
                style = Paint.Style.FILL
            }
            canvas.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), 34f, 34f, bgPaint)

            val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#CBD5E1")
                textSize = 26f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val dayNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 27f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val todayNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0F172A")
                textSize = 26f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val todayPillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                style = Paint.Style.FILL
            }
            val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
            }
            val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 20f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }

            val colW = (w - 32f) / 7f
            val daysHeader = listOf("S", "M", "T", "W", "T", "F", "S")
            for (c in 0 until 7) {
                val cx = 16f + colW * c + colW / 2f
                canvas.drawText(daysHeader[c], cx, 46f, headerPaint)
            }

            val rowStartY = 104f
            val rowH = 152f

            for (r in 0 until 4) {
                for (c in 0 until 7) {
                    val date = startSaturday.plusDays((r * 7 + c).toLong())
                    val cx = 16f + colW * c + colW / 2f
                    val cy = rowStartY + r * rowH

                    if (date == today) {
                        canvas.drawRoundRect(
                            RectF(cx - 28f, cy - 26f, cx + 28f, cy + 12f),
                            14f, 14f, todayPillPaint
                        )
                        canvas.drawText("${date.dayOfMonth}", cx, cy + 2f, todayNumPaint)
                    } else {
                        canvas.drawText("${date.dayOfMonth}", cx, cy + 2f, dayNumPaint)
                    }

                    val shift = shiftsMap[date.toString()]
                    if (shift != null && shift.shiftType.isNotBlank()) {
                        val rawName = shift.shiftType
                        val shortLabel = when {
                            rawName.equals("Day Shift", true) -> "Day Shif"
                            rawName.equals("Morning Shift", true) -> "Morning"
                            rawName.length > 8 -> rawName.take(8)
                            else -> rawName
                        }
                        val pillColor = when {
                            rawName.contains("Off", true) -> Color.parseColor("#38A5F0")
                            rawName.contains("Day", true) -> Color.parseColor("#F7768E")
                            rawName.contains("Morning", true) -> Color.parseColor("#E0AF68")
                            rawName.contains("Night", true) -> Color.parseColor("#BB9AF7")
                            rawName.contains("Leave", true) -> Color.parseColor("#9ECE6A")
                            else -> try { Color.parseColor(shift.colorHex) } catch (_: Exception) { Color.parseColor("#72639C") }
                        }
                        badgeBgPaint.color = pillColor
                        val badgeRect = RectF(cx - colW * 0.45f, cy + 22f, cx + colW * 0.45f, cy + 56f)
                        canvas.drawRoundRect(badgeRect, 8f, 8f, badgeBgPaint)
                        canvas.drawText(shortLabel, cx, cy + 46f, badgeTextPaint)
                    }
                }
            }

            // سهم > في الأسفل يمين مطابق للصورة
            headerPaint.textSize = 30f
            canvas.drawText(">", w - 42f, h - 26f, headerPaint)

            return bmp
        }
    }
}
