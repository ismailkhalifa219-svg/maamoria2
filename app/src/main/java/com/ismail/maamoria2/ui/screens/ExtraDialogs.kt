package com.ismail.maamoria2.ui.screens

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.util.Base64
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ismail.maamoria2.data.AppDatabase
import com.ismail.maamoria2.domain.DomainLogic
import com.ismail.maamoria2.ui.theme.*
import java.io.ByteArrayOutputStream

@Composable
fun SignaturePadDialog(
    onDismiss: () -> Unit,
    onConfirmBase64: (String) -> Unit
) {
    var mode by remember { mutableStateOf("draw") }
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var typedName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppSurface,
        title = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("التوقيع الإلكتروني لقائد الطقم", color = AppText, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(AppSurfaceDark).padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf("draw" to "رسم باليد ✍️", "type" to "كتابة بالكيبورد ⌨️").forEach { (k, label) ->
                        val active = mode == k
                        Box(
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                                .background(if (active) TabColorDaily else Color.Transparent)
                                .clickable { mode = k }.padding(vertical = 7.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(label, color = if (active) AppOuterBg else AppSubtle, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        },
        text = {
            if (mode == "draw") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("ارسم التوقيع بالإصبع داخل الإطار:", color = AppSubtle, fontSize = 11.sp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White)
                            .border(1.dp, AppBorder, RoundedCornerShape(10.dp))
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDragStart = { offset -> currentStroke = listOf(offset) },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        currentStroke = currentStroke + change.position
                                    },
                                    onDragEnd = {
                                        if (currentStroke.isNotEmpty()) strokes.add(currentStroke)
                                        currentStroke = emptyList()
                                    }
                                )
                            }
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val all = strokes + listOf(currentStroke)
                            all.forEach { pts ->
                                if (pts.size > 1) {
                                    val path = Path().apply {
                                        moveTo(pts.first().x, pts.first().y)
                                        pts.drop(1).forEach { lineTo(it.x, it.y) }
                                    }
                                    drawPath(
                                        path = path,
                                        color = Color(0xFF0F172A),
                                        style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("اكتب الاسم ليظهر كتوقيع رسمي في التقرير والـ PDF:", color = AppSubtle, fontSize = 11.sp)
                    DarkTextField(
                        value = typedName,
                        onValueChange = { typedName = it },
                        label = "اكتب اسم التوقيع هنا...",
                        modifier = Modifier.fillMaxWidth()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(100.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White)
                            .border(1.dp, AppBorder, RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = typedName.ifBlank { "معاينة التوقيع الكتابي" },
                            color = if (typedName.isBlank()) Color.Gray else Color(0xFF0F172A),
                            fontSize = 24.sp,
                            fontWeight = FontWeight.Bold,
                            fontStyle = FontStyle.Italic
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val bmp = Bitmap.createBitmap(600, 240, Bitmap.Config.ARGB_8888)
                    val cv = Canvas(bmp)
                    cv.drawColor(android.graphics.Color.WHITE)
                    if (mode == "draw") {
                        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = android.graphics.Color.parseColor("#0F172A")
                            strokeWidth = 6f
                            style = Paint.Style.STROKE
                            strokeCap = Paint.Cap.ROUND
                            strokeJoin = Paint.Join.ROUND
                        }
                        strokes.forEach { pts ->
                            for (i in 1 until pts.size) {
                                cv.drawLine(pts[i - 1].x, pts[i - 1].y, pts[i].x, pts[i].y, paint)
                            }
                        }
                    } else if (typedName.isNotBlank()) {
                        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = android.graphics.Color.parseColor("#0F172A")
                            textSize = 52f
                            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC)
                            textAlign = Paint.Align.CENTER
                        }
                        cv.drawText(typedName.trim(), 300f, 130f, textPaint)
                        val linePaint = Paint().apply {
                            color = android.graphics.Color.parseColor("#64748B")
                            strokeWidth = 2f
                        }
                        cv.drawLine(110f, 155f, 490f, 155f, linePaint)
                    }
                    val baos = ByteArrayOutputStream()
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
                    val b64 = "data:image/png;base64," + Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                    onConfirmBase64(b64)
                },
                colors = ButtonDefaults.buttonColors(containerColor = TabColorDaily, contentColor = AppOuterBg)
            ) { Text("اعتماد التوقيع", fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = { strokes.clear(); currentStroke = emptyList(); typedName = "" }) {
                    Text("مسح", color = BtnPdfColor)
                }
                TextButton(onClick = onDismiss) {
                    Text("إلغاء", color = AppSubtle)
                }
            }
        }
    )
}
@Composable
fun UnifiedMachineDialog(db: AppDatabase, onDismiss: () -> Unit) {
    val allReports by db.appDao().getAllReports().collectAsState(initial = emptyList())
    val allEngineers by db.appDao().getAllEngineerVisits().collectAsState(initial = emptyList())
    val allIncidents by db.appDao().getAllIncidents().collectAsState(initial = emptyList())
    var machineCode by remember { mutableStateOf("") }

    val cleanCode = remember(machineCode) { DomainLogic.normalizeCode(machineCode).lowercase() }
    val historyItems = remember(cleanCode, allReports, allEngineers, allIncidents) {
        if (cleanCode.isBlank()) emptyList()
        else {
            val list = mutableListOf<Triple<String, String, String>>()
            allReports.forEach { r ->
                DomainLogic.parseVisits(r.visitsJson).forEach { v ->
                    if (DomainLogic.normalizeCode(v.machineNumber).lowercase() == cleanCode) {
                        list.add(Triple(r.date, "زيارة — ${v.visitType.ifBlank { "-" }}", "${v.startTime}-${v.endTime} | ${v.notes}"))
                    }
                }
            }
            allEngineers.forEach { e ->
                if (DomainLogic.normalizeCode(e.machineNumber).lowercase().contains(cleanCode)) {
                    list.add(Triple(e.date, "مهندس: ${e.engineerName}", e.notes))
                }
            }
            allIncidents.forEach { inc ->
                if (DomainLogic.normalizeCode(inc.placeOrMachine).lowercase().contains(cleanCode)) {
                    list.add(Triple(inc.date, inc.kind, inc.description))
                }
            }
            list.sortedByDescending { it.first }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppSurface,
        title = { Text("ملف مكنة شامل", color = AppText, fontSize = 16.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DarkTextField(
                    value = machineCode,
                    onValueChange = { machineCode = it },
                    label = "اكتب رقم المكنة...",
                    modifier = Modifier.fillMaxWidth()
                )
                if (historyItems.isEmpty()) {
                    Text(
                        text = if (cleanCode.isBlank()) "اكتب رقم المكنة لعرض سجلها الكامل." else "لا توجد سجلات مطابقة.",
                        color = AppSubtle,
                        fontSize = 12.sp
                    )
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(historyItems) { (dt, title, meta) ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(AppSurfaceDark)
                                    .padding(8.dp)
                            ) {
                                Text("$dt — $title", fontWeight = FontWeight.Bold, color = AppText, fontSize = 12.sp)
                                Text(meta.ifBlank { "-" }, color = AppSubtle, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("إغلاق", color = TabColorDaily) }
        }
    )
}
