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
import android.os.Bundle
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

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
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

                val launchIntent = Intent(context, MainActivity::class.java)
                val pendingIntent = PendingIntent.getActivity(
                    context, 0, launchIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val density = context.resources.displayMetrics.density
                for (id in appWidgetIds) {
                    val opts = appWidgetManager.getAppWidgetOptions(id)
                    val wDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 320).coerceAtLeast(250)
                    val hDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 260).coerceAtLeast(200)
                    val wPx = (wDp * density).toInt()
                    val hPx = (hDp * density).toInt()

                    val bmp = renderCalendarBitmap(wPx, hPx, density, today, startOfWeek, shiftsMap)
                    val views = RemoteViews(context.packageName, R.layout.widget_maamoria)
                    views.setImageViewBitmap(R.id.ivWidgetCalendar, bmp)
                    views.setOnClickPendingIntent(R.id.widgetRoot, pendingIntent)
                    appWidgetManager.updateAppWidget(id, views)
                }
            }
        }
        private fun renderCalendarBitmap(
            w: Int,
            h: Int,
            density: Float,
            today: LocalDate,
            startSaturday: LocalDate,
            shiftsMap: Map<String, ShiftDayEntity>
        ): Bitmap {
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)

            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(235, 15, 23, 30)
                style = Paint.Style.FILL
            }
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#987DC9")
                style = Paint.Style.STROKE
                strokeWidth = 1.5f * density
            }
            val rect = RectF(1f * density, 1f * density, w - 1f * density, h - 1f * density)
            canvas.drawRoundRect(rect, 16f * density, 16f * density, bgPaint)
            canvas.drawRoundRect(rect, 16f * density, 16f * density, borderPaint)

            val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#CBD5E1")
                textSize = 11.5f * density
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val dayNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#E2E8F0")
                textSize = 12.5f * density
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val todayNumPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0E1318")
                textSize = 12f * density
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val todayPillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#5EC2A6")
                style = Paint.Style.FILL
            }
            val badgeBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
            val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0E1318")
                textSize = 9.2f * density
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }

            val padX = 8f * density
            val colW = (w - padX * 2f) / 7f
            val daysHeader = listOf("S", "M", "T", "W", "T", "F", "S")
            val headerY = 20f * density
            for (c in 0 until 7) {
                val cx = padX + colW * c + colW / 2f
                canvas.drawText(daysHeader[c], cx, headerY, headerPaint)
            }

            val topArea = 34f * density
            val bottomArea = 14f * density
            val rowH = (h - topArea - bottomArea) / 4f

            for (r in 0 until 4) {
                for (c in 0 until 7) {
                    val date = startSaturday.plusDays((r * 7 + c).toLong())
                    val cx = padX + colW * c + colW / 2f
                    val cy = topArea + r * rowH + (18f * density)

                    if (date == today) {
                        val pillW = 14f * density
                        canvas.drawRoundRect(
                            RectF(cx - pillW, cy - 12f * density, cx + pillW, cy + 5f * density),
                            6f * density, 6f * density, todayPillPaint
                        )
                        canvas.drawText("${date.dayOfMonth}", cx, cy, todayNumPaint)
                    } else {
                        canvas.drawText("${date.dayOfMonth}", cx, cy, dayNumPaint)
                    }

                    val shift = shiftsMap[date.toString()]
                    if (shift != null && shift.shiftType.isNotBlank()) {
                        val rawName = shift.shiftType
                        val shortLabel = when {
                            rawName.contains("Morning", true) -> "Morning"
                            rawName.contains("Night", true) -> "Night"
                            rawName.contains("Day", true) -> "Day"
                            rawName.contains("Off", true) -> "Off"
                            rawName.contains("Leave", true) -> "Leave"
                            rawName.length > 7 -> rawName.take(7)
                            else -> rawName
                        }
                        val pillColor = when {
                            rawName.contains("Morning", true) -> Color.parseColor("#C99E57")
                            rawName.contains("Night", true) -> Color.parseColor("#987DC9")
                            rawName.contains("Day", true) -> Color.parseColor("#5E86C7")
                            rawName.contains("Off", true) -> Color.parseColor("#5A6577")
                            rawName.contains("Leave", true) -> Color.parseColor("#6E9E63")
                            else -> try { Color.parseColor(shift.colorHex) } catch (_: Exception) { Color.parseColor("#987DC9") }
                        }
                        badgeBgPaint.color = pillColor
                        val bTop = cy + 9f * density
                        val bBot = bTop + 16f * density
                        val badgeRect = RectF(cx - colW * 0.44f, bTop, cx + colW * 0.44f, bBot)
                        canvas.drawRoundRect(badgeRect, 4f * density, 4f * density, badgeBgPaint)
                        canvas.drawText(shortLabel, cx, bTop + 11.5f * density, badgeTextPaint)
                    }
                }
            }
            return bmp
        }
    }
}
