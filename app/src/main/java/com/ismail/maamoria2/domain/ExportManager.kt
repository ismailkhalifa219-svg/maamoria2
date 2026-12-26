package com.ismail.maamoria2.domain

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.widget.Toast
import androidx.core.content.FileProvider
import com.ismail.maamoria2.data.DailyReportEntity
import com.ismail.maamoria2.data.PenaltyEntity
import com.ismail.maamoria2.data.ShiftDayEntity
import java.io.File
import java.io.FileOutputStream

object ExportManager {

    fun buildWhatsappText(report: DailyReportEntity): String {
        val visits = DomainLogic.parseVisits(report.visitsJson)
        val sb = StringBuilder()
        sb.append("*تقرير مأمورية (${report.dayName} ${report.date})*\n")
        if (report.lineName.isNotBlank()) sb.append("• الخط: ${report.lineName}\n")
        if (report.teamLeader.isNotBlank()) sb.append("• قائد الطقم: ${report.teamLeader}\n")
        if (report.technician.isNotBlank()) sb.append("• الفني: ${report.technician}\n")
        if (report.secondTechnician.isNotBlank()) sb.append("• فني ثانٍ: ${report.secondTechnician}\n")
        if (report.driverName.isNotBlank()) sb.append("• السائق: ${report.driverName}\n")
        if (report.vehicleNumber.isNotBlank()) sb.append("• السيارة: ${report.vehicleNumber}\n")
        if (report.departureTime.isNotBlank() || report.returnTime.isNotBlank()) {
            sb.append("• المواعيد: خروج ${report.departureTime.ifBlank { "-" }} | عودة ${report.returnTime.ifBlank { "-" }}\n")
        }
        sb.append("\n*الزيارات (${visits.size}):*\n")
        if (visits.isEmpty()) {
            sb.append("- لا توجد زيارات مسجلة\n")
        } else {
            visits.forEachIndexed { idx, v ->
                val num = if (v.machineNumber.isNotBlank()) "#${v.machineNumber}" else ""
                val nm = v.machineName.ifBlank { "ماكينة" }
                val tp = if (v.visitType.isNotBlank()) " | ${v.visitType}" else ""
                val tm = if (v.startTime.isNotBlank() || v.endTime.isNotBlank()) " (${v.startTime}-${v.endTime})" else ""
                val nt = if (v.notes.isNotBlank()) " - ${v.notes}" else ""
                sb.append("${idx + 1}. $num $nm$tp$tm$nt\n")
            }
        }
        return sb.toString().trim()
    }

    fun buildShiftHandoverText(report: DailyReportEntity): String {
        val visits = DomainLogic.parseVisits(report.visitsJson)
        val dep = report.departureTime
        val ret = report.returnTime
        val workMins = visits.sumOf { DomainLogic.minutesDiff(it.startTime, it.endTime) }
        val missionMins = DomainLogic.minutesDiff(dep, ret)
        val gapMins = DomainLogic.calcTravelGapMinutes(dep, ret, visits)
        val linePart = if (report.lineName.isNotBlank()) " | الخط: ${report.lineName}" else ""

        return buildString {
            append("📋 *تسليم شيفت ومأمورية*\n")
            append("التاريخ: ${report.date} (${report.dayName})$linePart\n")
            append("الطاقم: ${report.teamLeader} / ${report.technician} / سائق: ${report.driverName} (${report.vehicleNumber})\n")
            append("إجمالي الزيارات: ${visits.size} | مدة المأمورية: ${DomainLogic.formatDuration(missionMins)} | العمل الفعلي: ${DomainLogic.formatDuration(workMins)} | الفراغ: ${DomainLogic.formatDuration(gapMins)}\n")
            append("──────────────\n")
            visits.forEachIndexed { i, v ->
                append("${i + 1}) [${v.machineNumber}] ${v.machineName} -> ${v.visitType} (${v.startTime} - ${v.endTime})\n")
            }
        }.trim()
    }
    fun shareText(context: Context, title: String, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, title))
    }

    fun exportDailyReportPdf(context: Context, report: DailyReportEntity) {
        val pdf = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
        val page = pdf.startPage(pageInfo)
        val canvas: Canvas = page.canvas

        val navyColor = Color.parseColor("#1E3A8A")
        val slateBorder = Color.parseColor("#CBD5E1")
        val lightBg = Color.parseColor("#F8FAFC")

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = navyColor
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.RIGHT
        }
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 10.5f
            textAlign = Paint.Align.RIGHT
        }
        val whiteHeaderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 10f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val linePaint = Paint().apply {
            color = slateBorder
            style = Paint.Style.STROKE
            strokeWidth = 1f
        }
        val fillPaint = Paint().apply { style = Paint.Style.FILL }

        var y = 42f
        val rightX = 560f
        val leftX = 35f

        val titleText = if (report.lineName.isNotBlank()) "تقرير مأمورية (${report.lineName})" else "تقرير مأمورية وزيارات ماكينات"
        canvas.drawText(titleText, rightX, y, titlePaint)
        textPaint.textAlign = Paint.Align.LEFT
        canvas.drawText("${report.dayName} | ${report.date}", leftX, y, textPaint)
        textPaint.textAlign = Paint.Align.RIGHT

        y += 10f
        val topLine = Paint().apply { color = navyColor; strokeWidth = 2.5f }
        canvas.drawLine(leftX, y, rightX, y, topLine)
        y += 16f

        val headerRows = listOf(
            "الخط: ${report.lineName.ifBlank { "-" }}" to "التاريخ: ${report.date} (${report.dayName})",
            "قائد الطقم: ${report.teamLeader.ifBlank { "-" }}" to "الفني: ${report.technician.ifBlank { "-" }}",
            "فني ثانٍ: ${report.secondTechnician.ifBlank { "-" }}" to "حرس: ${report.guard.ifBlank { "-" }}",
            "السائق: ${report.driverName.ifBlank { "-" }}" to "رقم السيارة: ${report.vehicleNumber.ifBlank { "-" }}",
            "وقت الخروج: ${report.departureTime.ifBlank { "-" }}" to "وقت العودة: ${report.returnTime.ifBlank { "-" }}"
        )
        val midX = (leftX + rightX) / 2f
        headerRows.forEachIndexed { idx, pair ->
            if (idx % 2 == 0) {
                fillPaint.color = lightBg
                canvas.drawRect(leftX, y, rightX, y + 24f, fillPaint)
            }
            canvas.drawRect(midX, y, rightX, y + 24f, linePaint)
            canvas.drawRect(leftX, y, midX, y + 24f, linePaint)
            canvas.drawText(pair.first, rightX - 8f, y + 16f, textPaint)
            canvas.drawText(pair.second, midX - 8f, y + 16f, textPaint)
            y += 24f
        }

        y += 18f
        val visits = DomainLogic.parseVisits(report.visitsJson)
        canvas.drawText("تفاصيل الماكينات والأعطال (${visits.size})", rightX, y, boldPaint)
        y += 8f

        val colWidths = listOf(24f, 118f, 52f, 120f, 44f, 44f, 123f)
        val headers = listOf("م", "اسم المكنة", "رقم المكنة", "العطل / الزيارة", "بداية", "نهاية", "ملاحظات")

        fillPaint.color = navyColor
        canvas.drawRect(leftX, y, rightX, y + 24f, fillPaint)

        var curX = rightX
        headers.forEachIndexed { i, title ->
            val w = colWidths[i]
            canvas.drawText(title, curX - w / 2f, y + 16f, whiteHeaderPaint)
            curX -= w
        }
        y += 24f

        if (visits.isEmpty()) {
            canvas.drawRect(leftX, y, rightX, y + 26f, linePaint)
            textPaint.textAlign = Paint.Align.CENTER
            canvas.drawText("لا توجد زيارات مسجلة في هذا التقرير", midX, y + 17f, textPaint)
            textPaint.textAlign = Paint.Align.RIGHT
            y += 26f
        } else {
            visits.forEachIndexed { idx, v ->
                val cells = listOf(
                    "${idx + 1}",
                    v.machineName.ifBlank { "-" },
                    v.machineNumber.ifBlank { "-" },
                    v.visitType.ifBlank { "-" },
                    v.startTime.ifBlank { "-" },
                    v.endTime.ifBlank { "-" },
                    v.notes.ifBlank { "-" }
                )
                val rowH = 28f
                if (idx % 2 == 1) {
                    fillPaint.color = Color.parseColor("#F6F8FB")
                    canvas.drawRect(leftX, y, rightX, y + rowH, fillPaint)
                }
                curX = rightX
                cells.forEachIndexed { i, cellVal ->
                    val w = colWidths[i]
                    canvas.drawRect(curX - w, y, curX, y + rowH, linePaint)
                    textPaint.textAlign = Paint.Align.CENTER
                    textPaint.textSize = 9.2f
                    val maxTextW = w - 6f
                    val count = textPaint.breakText(cellVal, true, maxTextW, null)
                    if (count >= cellVal.length) {
                        canvas.drawText(cellVal, curX - w / 2f, y + 18f, textPaint)
                    } else {
                        val line1 = cellVal.substring(0, count)
                        val rest = cellVal.substring(count).trim()
                        val count2 = textPaint.breakText(rest, true, maxTextW, null)
                        val line2 = if (count2 >= rest.length) rest else rest.substring(0, count2) + ".."
                        canvas.drawText(line1, curX - w / 2f, y + 12f, textPaint)
                        canvas.drawText(line2, curX - w / 2f, y + 23f, textPaint)
                    }
                    textPaint.textSize = 10.5f
                    curX -= w
                }
                y += rowH
            }
        }
        if (report.signatureBase64.isNotBlank()) {
            try {
                val cleanB64 = report.signatureBase64.substringAfter(",")
                val bytes = Base64.decode(cleanB64, Base64.DEFAULT)
                val sigBmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                if (sigBmp != null && y + 85f < 820f) {
                    y += 18f
                    val scaled = Bitmap.createScaledBitmap(sigBmp, 130, 50, true)
                    canvas.drawBitmap(scaled, leftX + 10f, y, null)
                    y += 56f
                    canvas.drawLine(leftX, y, leftX + 150f, y, linePaint)
                    textPaint.textAlign = Paint.Align.CENTER
                    canvas.drawText("توقيع قائد الطقم / المسؤول", leftX + 75f, y + 14f, textPaint)
                }
            } catch (_: Exception) { }
        }

        pdf.finishPage(page)
        val fileName = "report-${report.date.ifBlank { DomainLogic.todayIso() }}.pdf"
        saveAndShareFile(context, fileName, "application/pdf") { out ->
            pdf.writeTo(out)
        }
        pdf.close()
    }

    fun exportReportsCsv(context: Context, reports: List<DailyReportEntity>, filename: String = "reports.xls") {
        val xlsName = filename.replace(".csv", ".xls", ignoreCase = true)
        val headers = listOf("م", "التاريخ", "اليوم", "الخط", "قائد الطقم", "الفني", "السائق", "رقم السيارة", "اسم المكنة", "رقم المكنة", "العطل / الزيارة", "بداية", "نهاية", "ملاحظات")
        val rows = mutableListOf<List<String>>()
        var rowNum = 1
        reports.forEach { r ->
            val visits = DomainLogic.parseVisits(r.visitsJson)
            if (visits.isEmpty()) {
                rows.add(listOf("${rowNum++}", r.date, r.dayName, r.lineName, r.teamLeader, r.technician, r.driverName, r.vehicleNumber, "-", "-", "-", "-", "-", "-"))
            } else {
                visits.forEach { v ->
                    rows.add(listOf("${rowNum++}", r.date, r.dayName, r.lineName, r.teamLeader, r.technician, r.driverName, r.vehicleNumber, v.machineName, v.machineNumber, v.visitType, v.startTime, v.endTime, v.notes))
                }
            }
        }
        val html = buildStyledExcelHtml("تقرير المأموريات والماكينات", headers, rows)
        saveAndShareFile(context, xlsName, "application/vnd.ms-excel") { out ->
            out.write(html.toByteArray(Charsets.UTF_8))
        }
    }

    fun exportShiftsCsv(context: Context, shifts: List<ShiftDayEntity>, filename: String = "shifts.xls") {
        val xlsName = filename.replace(".csv", ".xls", ignoreCase = true)
        val headers = listOf("م", "التاريخ", "الشيفتات", "ملاحظات")
        val rows = shifts.sortedBy { it.date }.mapIndexed { i, s ->
            listOf("${i + 1}", s.date, s.shiftType, s.notes)
        }
        val html = buildStyledExcelHtml("جدول الشيفتات", headers, rows)
        saveAndShareFile(context, xlsName, "application/vnd.ms-excel") { out ->
            out.write(html.toByteArray(Charsets.UTF_8))
        }
    }

    fun exportPenaltiesCsv(context: Context, penalties: List<PenaltyEntity>, filename: String = "penalties.xls") {
        val xlsName = filename.replace(".csv", ".xls", ignoreCase = true)
        val headers = listOf("م", "النوع", "التاريخ", "الوقت", "أيام", "المبلغ (ج.م)", "رقم القرار", "الحالة", "السبب")
        val rows = penalties.mapIndexed { i, p ->
            listOf("${i + 1}", p.type, p.date, p.time, p.days.toString(), p.amount.toString(), p.refNumber, p.status, p.reason)
        }
        val html = buildStyledExcelHtml("سجل الجزاءات والمخالفات", headers, rows)
        saveAndShareFile(context, xlsName, "application/vnd.ms-excel") { out ->
            out.write(html.toByteArray(Charsets.UTF_8))
        }
    }

    private fun buildStyledExcelHtml(title: String, headers: List<String>, rows: List<List<String>>): String {
        fun esc(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").ifBlank { "-" }
        return buildString {
            append("\uFEFF")
            append("<html xmlns:o=\"urn:schemas-microsoft-com:office:office\" xmlns:x=\"urn:schemas-microsoft-com:office:excel\" dir=\"rtl\">")
            append("<head><meta charset=\"UTF-8\"></head><body>")
            append("<table border=\"1\" cellspacing=\"0\" cellpadding=\"6\" style=\"border-collapse:collapse;font-family:Arial,sans-serif;font-size:12pt;text-align:center;\">")
            append("<tr><th colspan=\"${headers.size}\" style=\"background-color:#0F172A;color:#FFFFFF;font-size:14pt;padding:10px;\">${esc(title)}</th></tr>")
            append("<tr>")
            headers.forEach { h ->
                append("<th style=\"background-color:#1E3A8A;color:#FFFFFF;font-weight:bold;padding:8px;\">${esc(h)}</th>")
            }
            append("</tr>")
            rows.forEachIndexed { idx, row ->
                val bg = if (idx % 2 == 1) "#F1F5F9" else "#FFFFFF"
                append("<tr style=\"background-color:$bg;\">")
                row.forEach { cell ->
                    append("<td style=\"padding:6px;mso-number-format:'\\@';\">${esc(cell)}</td>")
                }
                append("</tr>")
            }
            append("</table></body></html>")
        }
    }

    private fun saveAndShareFile(
        context: Context,
        fileName: String,
        mimeType: String,
        writer: (java.io.OutputStream) -> Unit
    ) {
        try {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val file = File(exportDir, fileName)
            FileOutputStream(file).use { writer(it) }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                    put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOCUMENTS}/Maamoria/exports")
                }
                val uri = context.contentResolver.insert(MediaStore.Files.getContentUri("external"), values)
                uri?.let { context.contentResolver.openOutputStream(it)?.use { os -> writer(os) } }
            }

            Toast.makeText(context, "تم الحفظ في Documents/Maamoria/exports/$fileName", Toast.LENGTH_SHORT).show()

            val shareUri: Uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, shareUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "مشاركة / فتح $fileName"))
        } catch (e: Exception) {
            Toast.makeText(context, "خطأ أثناء التصدير: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}
