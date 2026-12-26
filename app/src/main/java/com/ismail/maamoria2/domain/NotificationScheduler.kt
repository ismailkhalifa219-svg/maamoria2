package com.ismail.maamoria2.domain

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.ismail.maamoria2.MainActivity
import com.ismail.maamoria2.data.ShiftDayEntity
import com.ismail.maamoria2.data.ShiftTemplateEntity
import com.ismail.maamoria2.data.UserSettings
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

class AlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra("title") ?: "تنبيه مأمورية"
        val body = intent.getStringExtra("body") ?: "تذكير بموعد العمل"
        val id = intent.getIntExtra("id", 71001)
        NotificationScheduler.showImmediateNotification(context, id, title, body)
    }
}

object NotificationScheduler {
    private const val CHANNEL_ID = "maamoria_alerts_high"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "تنبيهات مأمورية الهامة",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "تذكير أيام العمل والتنبيهات الهامة"
                enableVibration(true)
            }
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    fun showImmediateNotification(context: Context, id: Int, title: String, body: String) {
        ensureChannel(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ActivityCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            Toast.makeText(context, "يرجى السماح بالإشعارات للتطبيق من إعدادات الهاتف", Toast.LENGTH_LONG).show()
            return
        }

        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        val pendingTap = PendingIntent.getActivity(
            context, id, tapIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(pendingTap)

        try {
            NotificationManagerCompat.from(context).notify(id, builder.build())
        } catch (e: Exception) {
            Toast.makeText(context, "تعذر إظهار الإشعار: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    fun scheduleShaveReminders(
        context: Context,
        settings: UserSettings,
        upcomingShifts: List<ShiftDayEntity>,
        showToastMsg: Boolean = false
    ) {
        ensureChannel(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        for (i in 1..30) {
            val cancelIntent = Intent(context, AlertReceiver::class.java)
            val pi = PendingIntent.getBroadcast(
                context, 71000 + i, cancelIntent, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) alarmManager.cancel(pi)
        }

        if (!settings.shaveEnabled) {
            if (showToastMsg) Toast.makeText(context, "تم إيقاف تنبيه حلاقة الذقن", Toast.LENGTH_SHORT).show()
            return
        }

        val parts = settings.shaveTime.split(":")
        val hour = parts.getOrNull(0)?.toIntOrNull() ?: 20
        val minute = parts.getOrNull(1)?.toIntOrNull() ?: 0
        val targetTime = LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59))

        val today = LocalDate.now()
        val nowMillis = System.currentTimeMillis()
        var scheduledCount = 0

        for (offset in 1..30) {
            val workDate = today.plusDays(offset.toLong())
            val workIso = workDate.toString()
            val shift = upcomingShifts.find { it.date == workIso }
            if (shift != null && !shift.isOff) {
                val triggerDt = LocalDateTime.of(workDate.minusDays(1), targetTime)
                val triggerMillis = triggerDt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                if (triggerMillis > nowMillis + 5000) {
                    val intent = Intent(context, AlertReceiver::class.java).apply {
                        putExtra("id", 71000 + offset)
                        putExtra("title", "تذكير قبل يوم العمل")
                        putExtra("body", "موعد حلاقة الذقن استعداداً ليوم العمل غداً ($workIso)")
                    }
                    val pi = PendingIntent.getBroadcast(
                        context, 71000 + offset, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pi)
                    scheduledCount++
                }
            }
        }

        if (showToastMsg) {
            val msg = if (scheduledCount > 0) "تمت جدولة $scheduledCount إشعار بنجاح"
            else "تم الحفظ (لا توجد أيام عمل مجدولة في تقويم Shifts خلال 30 يوماً)"
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }

    private fun resolveShiftStartTime(shiftType: String, templates: List<ShiftTemplateEntity>): LocalTime? {
        val firstShiftName = shiftType.split("+").firstOrNull()?.trim() ?: return null
        if (firstShiftName.equals("Off", true) || firstShiftName.equals("Leave", true)) return null

        val matchedTpl = templates.find { it.name.equals(firstShiftName, true) }
        if (matchedTpl != null && matchedTpl.startTime.contains(":")) {
            val p = matchedTpl.startTime.split(":")
            val h = p.getOrNull(0)?.toIntOrNull()
            val m = p.getOrNull(1)?.toIntOrNull() ?: 0
            if (h != null) return LocalTime.of(h.coerceIn(0, 23), m.coerceIn(0, 59))
        }

        return when {
            firstShiftName.contains("Morning", true) || firstShiftName.contains("7-3") || firstShiftName.contains("7-11") -> LocalTime.of(7, 0)
            firstShiftName.contains("Night", true) || firstShiftName.contains("3-11") -> LocalTime.of(15, 0)
            else -> {
                val regex = Regex("""(\d{1,2})(?::(\d{2}))?\s*-""")
                val match = regex.find(firstShiftName)
                val h = match?.groupValues?.getOrNull(1)?.toIntOrNull()
                val m = match?.groupValues?.getOrNull(2)?.toIntOrNull() ?: 0
                if (h != null && h in 0..23) LocalTime.of(h, m.coerceIn(0, 59)) else null
            }
        }
    }

    fun scheduleShiftStartReminders(
        context: Context,
        settings: UserSettings,
        upcomingShifts: List<ShiftDayEntity>,
        templates: List<ShiftTemplateEntity> = emptyList(),
        showToastMsg: Boolean = false
    ) {
        ensureChannel(context)
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

        for (i in 0..30) {
            val cancelIntent = Intent(context, AlertReceiver::class.java)
            val pi = PendingIntent.getBroadcast(
                context, 72000 + i, cancelIntent, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
            )
            if (pi != null) alarmManager.cancel(pi)
        }

        if (!settings.shiftReminderEnabled) {
            if (showToastMsg) Toast.makeText(context, "تم إيقاف تذكير بداية الشيفت", Toast.LENGTH_SHORT).show()
            return
        }

        val today = LocalDate.now()
        val nowMillis = System.currentTimeMillis()
        val minsBefore = settings.shiftReminderMinutes.coerceIn(15, 240).toLong()
        var scheduledCount = 0

        for (offset in 0..30) {
            val workDate = today.plusDays(offset.toLong())
            val workIso = workDate.toString()
            val shift = upcomingShifts.find { it.date == workIso }
            if (shift != null && !shift.isOff) {
                val startTime = resolveShiftStartTime(shift.shiftType, templates) ?: continue
                val triggerDt = LocalDateTime.of(workDate, startTime).minusMinutes(minsBefore)
                val triggerMillis = triggerDt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                if (triggerMillis > nowMillis + 5000) {
                    val intent = Intent(context, AlertReceiver::class.java).apply {
                        putExtra("id", 72000 + offset)
                        putExtra("title", "تذكير ببداية الشيفت (${shift.shiftType})")
                        putExtra("body", "يبدأ شيفت اليوم ($workIso) الساعة $startTime (متبقي $minsBefore دقيقة)")
                    }
                    val pi = PendingIntent.getBroadcast(
                        context, 72000 + offset, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, pi)
                    scheduledCount++
                }
            }
        }

        if (showToastMsg) {
            val msg = if (scheduledCount > 0) "تمت جدولة $scheduledCount تنبيه لبداية الشيفت بنجاح"
            else "تم الحفظ (لا توجد شيفتات قادمة بأوقات محددة في التقويم)"
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        }
    }
}

