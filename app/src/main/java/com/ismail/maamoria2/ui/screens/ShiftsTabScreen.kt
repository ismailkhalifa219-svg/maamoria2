package com.ismail.maamoria2.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ismail.maamoria2.data.*
import com.ismail.maamoria2.domain.DomainLogic
import com.ismail.maamoria2.domain.ExportManager
import com.ismail.maamoria2.domain.NotificationScheduler
import com.ismail.maamoria2.ui.theme.*
import com.ismail.maamoria2.widget.MaamoriaWidget
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

private data class SuperShiftItem(
    val id: Long,
    val name: String,
    val shortLabel: String,
    val startTime: String,
    val endTime: String,
    val colorHex: String,
    val isOff: Boolean,
    val isFixed: Boolean
)
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ShiftsTabScreen(db: AppDatabase, settings: UserSettings, onOpenReportDate: (String) -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = db.appDao()

    var currentMonth by remember { mutableStateOf(YearMonth.now()) }
    val yearMonthStr = currentMonth.toString()
    val shiftsInMonth by dao.getShiftsForMonth(yearMonthStr).collectAsState(initial = emptyList())
    val customTemplates by dao.getAllShiftTemplates().collectAsState(initial = emptyList())

    val fixedShifts = remember {
        listOf(
            SuperShiftItem(-1L, "Morning Shift", "Morning", "07:00", "15:00", "#C99E57", false, true),
            SuperShiftItem(-2L, "Night Shift", "Night", "15:00", "23:00", "#987DC9", false, true),
            SuperShiftItem(-3L, "Day Shift", "Day", "07:00", "23:00", "#5E86C7", false, true),
            SuperShiftItem(-4L, "Off", "Off", "00:00", "00:00", "#5A6577", true, true),
            SuperShiftItem(-5L, "Leave", "Leave", "00:00", "00:00", "#6E9E63", true, true)
        )
    }

    val fixedNamesLower = remember { fixedShifts.map { it.name.lowercase() }.toSet() }
    val allShiftsList = remember(customTemplates) {
        val customs = customTemplates
            .filter { it.name.trim().lowercase() !in fixedNamesLower }
            .distinctBy { it.name.trim().lowercase() }
            .map { SuperShiftItem(it.id, it.name, it.name, it.startTime, it.endTime, it.colorHex, it.isOff, false) }
        fixedShifts + customs
    }

    var selectedDate by remember { mutableStateOf(DomainLogic.todayIso()) }
    var activeBrushName by remember { mutableStateOf<String?>("Morning Shift") }
    var showTemplateDialog by remember { mutableStateOf(false) }
    var editingTemplate by remember { mutableStateOf<ShiftTemplateEntity?>(null) }
    var showClearMonthDialog by remember { mutableStateOf(false) }

    var cycleStartDate by remember { mutableStateOf(DomainLogic.todayIso()) }
    var cycleMonthsCount by remember { mutableStateOf("2") }
    val cycleSequence = remember { mutableStateListOf<String>() }

    val shiftsMap = remember(shiftsInMonth) { shiftsInMonth.associateBy { it.date.take(10) } }
    val workDaysCount = shiftsInMonth.count { !it.isOff && it.shiftType.isNotBlank() }
    val offDaysCount = shiftsInMonth.count { it.isOff || it.shiftType.contains("Off", true) || it.shiftType.contains("Leave", true) }
    val totalMonthHours = remember(shiftsInMonth, allShiftsList) {
        shiftsInMonth.sumOf { s ->
            val matched = allShiftsList.firstOrNull { s.shiftType.contains(it.name, true) }
            if (matched != null && !matched.isOff) maxOf(0, DomainLogic.minutesDiff(matched.startTime, matched.endTime)) / 60.0 else 0.0
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 16.dp)
    ) {
        item {
            SectionCard(title = "جدول الشيفتات الشهري", accentColor = TabColorShifts, trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (shiftsInMonth.isNotEmpty()) {
                        MiniActionButton("مسح الشهر", isDanger = true) { showClearMonthDialog = true }
                    }
                    MiniActionButton("◀") { currentMonth = currentMonth.minusMonths(1) }
                    Text(yearMonthStr, fontWeight = FontWeight.ExtraBold, color = AppText, fontSize = 12.sp)
                    MiniActionButton("▶") { currentMonth = currentMonth.plusMonths(1) }
                }
            }) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Max).clip(RoundedCornerShape(10.dp)).background(AppSurfaceDark).padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatBox("أيام العمل", "$workDaysCount", Modifier.weight(1f).fillMaxHeight())
                    StatBox("الراحة/الإجازة", "$offDaysCount", Modifier.weight(1f).fillMaxHeight())
                    StatBox("الساعات", "%.1f س".format(totalMonthHours), Modifier.weight(1f).fillMaxHeight())
                    Button(
                        onClick = { ExportManager.exportShiftsCsv(context, shiftsInMonth, "shifts-$yearMonthStr.xls") },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4E806C), contentColor = Color.White),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, Color(0xFF6BA38D)),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier.weight(0.85f).fillMaxHeight()
                    ) {
                        Text("Excel", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))

                val weekDays = listOf("سبت", "أحد", "إثنين", "ثلاثاء", "أربعاء", "خميس", "جمعة")
                Row(modifier = Modifier.fillMaxWidth()) {
                    weekDays.forEach { wd ->
                        Text(wd, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AppSubtle)
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                val firstDay = currentMonth.atDay(1)
                val offset = (firstDay.dayOfWeek.value + 1) % 7
                val daysInMonth = currentMonth.lengthOfMonth()
                val totalCells = ((offset + daysInMonth + 6) / 7) * 7

                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    for (row in 0 until (totalCells / 7)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth()) {
                            for (col in 0 until 7) {
                                val idx = row * 7 + col
                                val dayNum = idx - offset + 1
                                if (dayNum in 1..daysInMonth) {
                                    val iso = currentMonth.atDay(dayNum).toString()
                                    val shift = shiftsMap[iso]
                                    val isSelected = selectedDate == iso
                                    val isToday = iso == DomainLogic.todayIso()
                                    val hasShift = shift != null && shift.shiftType.isNotBlank()
                                    val badgeColor = try {
                                        if (hasShift) Color(android.graphics.Color.parseColor(shift!!.colorHex)) else Color.Transparent
                                    } catch (_: Exception) { TabColorShifts }

                                    Box(
                                        modifier = Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(9.dp))
                                            .background(
                                                when {
                                                    isSelected -> TabColorShifts.copy(alpha = 0.24f)
                                                    hasShift -> badgeColor.copy(alpha = 0.14f)
                                                    else -> AppSurfaceDark
                                                }
                                            )
                                            .border(
                                                width = if (isSelected || isToday) 1.5.dp else 1.dp,
                                                color = when {
                                                    isSelected -> TabColorShifts
                                                    isToday -> TabColorDaily
                                                    hasShift -> badgeColor.copy(alpha = 0.55f)
                                                    else -> AppBorder
                                                },
                                                shape = RoundedCornerShape(9.dp)
                                            )
                                            .combinedClickable(
                                                onClick = {
                                                    selectedDate = iso
                                                    val brush = activeBrushName
                                                    if (brush != null) {
                                                        val brushItem = allShiftsList.firstOrNull { it.name == brush }
                                                        if (brushItem != null) {
                                                            scope.launch {
                                                                val existing = shiftsMap[iso]
                                                                val currentTypes = existing?.shiftType?.split(" / ")?.filter { it.isNotBlank() }?.toMutableList() ?: mutableListOf()
                                                                if (currentTypes.contains(brushItem.name)) currentTypes.remove(brushItem.name)
                                                                else currentTypes.add(brushItem.name)

                                                                if (currentTypes.isEmpty()) {
                                                                    if (existing != null && existing.notes.isBlank()) dao.deleteShiftDay(existing.date)
                                                                    else if (existing != null) dao.upsertShiftDay(existing.copy(shiftType = "", isOff = false))
                                                                } else {
                                                                    dao.upsertShiftDay(ShiftDayEntity(iso, currentTypes.joinToString(" / "), brushItem.colorHex, brushItem.isOff, existing?.notes ?: ""))
                                                                }
                                                                val upcoming = dao.getUpcomingShifts(DomainLogic.todayIso())
                                                                NotificationScheduler.scheduleShaveReminders(context, settings, upcoming)
                                                                NotificationScheduler.scheduleShiftStartReminders(context, settings, upcoming, customTemplates)
                                                                MaamoriaWidget.updateAllWidgets(context)
                                                            }
                                                        }
                                                    }
                                                },
                                                onLongClick = { selectedDate = iso }
                                            )
                                            .padding(horizontal = 3.dp, vertical = 4.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (shift != null && shift.notes.isNotBlank()) {
                                            Text("★", fontSize = 8.sp, color = Color(0xFFD6B67C), modifier = Modifier.align(Alignment.TopEnd))
                                        }
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.Center,
                                            modifier = Modifier.fillMaxSize()
                                        ) {
                                            Text(
                                                text = "$dayNum",
                                                fontSize = if (hasShift) 12.sp else 13.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = if (isToday) TabColorDaily else AppText,
                                                textAlign = TextAlign.Center
                                            )
                                            if (hasShift) {
                                                Spacer(modifier = Modifier.height(2.dp))
                                                val shortTxt = shift!!.shiftType.split(" / ").joinToString("+") { part ->
                                                    allShiftsList.firstOrNull { it.name.equals(part, true) }?.shortLabel ?: part.take(6)
                                                }
                                                Box(
                                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(badgeColor.copy(alpha = 0.85f)).padding(vertical = 1.dp, horizontal = 2.dp),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(shortTxt, fontSize = 8.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF0E1318), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    Spacer(modifier = Modifier.weight(1f).height(52.dp))
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    allShiftsList.forEach { item ->
                        val tColor = try { Color(android.graphics.Color.parseColor(item.colorHex)) } catch (_: Exception) { TabColorShifts }
                        val isBrushActive = activeBrushName == item.name
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isBrushActive) tColor.copy(alpha = 0.88f) else AppSurfaceDark)
                                .border(
                                    width = if (isBrushActive) 1.5.dp else 1.dp,
                                    color = if (isBrushActive) tColor else tColor.copy(alpha = 0.45f),
                                    shape = RoundedCornerShape(8.dp)
                                )
                                .clickable { activeBrushName = if (isBrushActive) null else item.name }
                                .padding(horizontal = 9.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Box(modifier = Modifier.size(7.dp).clip(RoundedCornerShape(4.dp)).background(if (isBrushActive) Color(0xFF0E1318) else tColor))
                            Text(
                                text = item.shortLabel,
                                color = if (isBrushActive) Color(0xFF0E1318) else AppText,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1
                            )
                            if (!item.isFixed) {
                                Text("✎", color = if (isBrushActive) Color(0xFF0E1318) else TabColorDaily, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable {
                                    editingTemplate = customTemplates.firstOrNull { it.id == item.id }; showTemplateDialog = true
                                })
                                Text("✕", color = if (isBrushActive) Color(0xFF0E1318) else Color(0xFFE2A4B0), fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.clickable {
                                    scope.launch {
                                        customTemplates.firstOrNull { it.id == item.id }?.let { dao.deleteShiftTemplate(it) }
                                        if (activeBrushName == item.name) activeBrushName = null
                                        Toast.makeText(context, "تم حذف ${item.name}", Toast.LENGTH_SHORT).show()
                                    }
                                })
                            }
                        }
                    }

                    Box(
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(AppSurfaceDark)
                            .border(1.dp, TabColorShifts.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                            .clickable { editingTemplate = null; showTemplateDialog = true }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text("+ شيفت", color = TabColorShifts, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }
        item {
            val activeShift = shiftsMap[selectedDate]
            var dayNotes by remember(selectedDate, activeShift?.notes) { mutableStateOf(activeShift?.notes ?: "") }
            SectionCard(title = "تفاصيل ومناسبات يوم $selectedDate", accentColor = TabColorShifts, trailing = {
                if (activeShift != null) {
                    MiniActionButton("مسح اليوم", isDanger = true) {
                        scope.launch {
                            dao.deleteShiftDay(activeShift.date)
                            MaamoriaWidget.updateAllWidgets(context)
                            Toast.makeText(context, "تم مسح بيانات يوم $selectedDate", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }) {
                Text("الشيفت المسجل: ${activeShift?.shiftType?.ifBlank { "غير محدد" } ?: "غير محدد"}", color = TabColorShifts, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("اجتماع", "تدريب", "مأمورية", "مناسبة").forEach { tag ->
                        Box(
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(AppSurface2)
                                .border(1.dp, AppBorder, RoundedCornerShape(8.dp))
                                .clickable { dayNotes = if (dayNotes.isBlank()) tag else "$dayNotes - $tag" }.padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) { Text("+ $tag", color = Color(0xFFD6B67C), fontSize = 10.sp, fontWeight = FontWeight.Bold) }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    DarkTextField(value = dayNotes, onValueChange = { dayNotes = it }, label = "مناسبة / اجتماع / ملاحظة اليوم", modifier = Modifier.weight(1f))
                    MiniActionButton("حفظ", highlight = true) {
                        scope.launch {
                            val current = activeShift ?: ShiftDayEntity(selectedDate, "", "#72639C", false, "")
                            dao.upsertShiftDay(current.copy(notes = dayNotes.trim()))
                            Toast.makeText(context, "تم حفظ المناسبة والملاحظة", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }
        item {
            SectionCard(title = "تطبيق دورة شيفتات تلقائية", accentColor = TabColorShifts, trailing = {
                if (cycleSequence.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        MiniActionButton("تراجع") { if (cycleSequence.isNotEmpty()) cycleSequence.removeAt(cycleSequence.lastIndex) }
                        MiniActionButton("مسح الكل", isDanger = true) { cycleSequence.clear() }
                    }
                }
            }) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkTextField(value = cycleStartDate, onValueChange = { cycleStartDate = it }, label = "تاريخ البداية", modifier = Modifier.weight(1f))
                    DarkTextField(value = cycleMonthsCount, onValueChange = { cycleMonthsCount = it }, label = "عدد الشهور", modifier = Modifier.weight(0.7f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    allShiftsList.forEach { item ->
                        val tColor = try { Color(android.graphics.Color.parseColor(item.colorHex)) } catch (_: Exception) { TabColorShifts }
                        Box(
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(AppSurfaceDark).border(1.dp, tColor.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
                                .clickable { cycleSequence.add(item.name) }.padding(horizontal = 9.dp, vertical = 6.dp)
                        ) { Text(item.shortLabel, color = AppText, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Box(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(AppSurfaceDark).border(1.dp, AppBorder, RoundedCornerShape(10.dp)).padding(10.dp)) {
                    if (cycleSequence.isEmpty()) Text("اضغط على الشيفتات بالأعلى لتكوين الدورة", color = AppSubtle, fontSize = 11.sp)
                    else Text("الدورة (${cycleSequence.size} يوم): " + cycleSequence.mapIndexed { idx, s -> "${idx + 1}.$s" }.joinToString(" ← "), color = TabColorDaily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = {
                        if (cycleSequence.isEmpty()) { Toast.makeText(context, "اضغط على الشيفتات بالأعلى أولاً", Toast.LENGTH_SHORT).show(); return@Button }
                        scope.launch {
                            val start = try { LocalDate.parse(cycleStartDate.trim()) } catch (_: Exception) { LocalDate.now() }
                            val months = (cycleMonthsCount.toIntOrNull() ?: 2).coerceIn(1, 12)
                            val end = start.plusMonths(months.toLong())
                            var cur = start; var i = 0
                            while (!cur.isAfter(end)) {
                                val name = cycleSequence[i % cycleSequence.size]
                                val matched = allShiftsList.firstOrNull { it.name.equals(name, true) }
                                val existingNote = shiftsMap[cur.toString()]?.notes ?: ""
                                dao.upsertShiftDay(ShiftDayEntity(cur.toString(), matched?.name ?: name, matched?.colorHex ?: "#5E86C7", matched?.isOff ?: name.equals("Off", true), existingNote))
                                cur = cur.plusDays(1); i++
                            }
                            val upcoming = dao.getUpcomingShifts(DomainLogic.todayIso())
                            NotificationScheduler.scheduleShaveReminders(context, settings, upcoming)
                            NotificationScheduler.scheduleShiftStartReminders(context, settings, upcoming, customTemplates)
                            MaamoriaWidget.updateAllWidgets(context)
                            Toast.makeText(context, "تم توزيع الدورة (${cycleSequence.size} أيام) بنجاح", Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TabColorShifts, contentColor = AppOuterBg),
                    modifier = Modifier.fillMaxWidth().height(40.dp)
                ) { Text("تطبيق الدورة", fontWeight = FontWeight.Bold) }
            }
        }
    }
    if (showClearMonthDialog) {
        AlertDialog(
            onDismissRequest = { showClearMonthDialog = false },
            containerColor = AppSurface,
            title = { Text("مسح شيفتات شهر $yearMonthStr", color = AppText, fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = { Text("هل أنت متأكد من حذف جميع الشيفتات والملاحظات المسجلة في شهر $yearMonthStr بالكامل؟", color = AppSubtle, fontSize = 12.sp) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        shiftsInMonth.forEach { dao.deleteShiftDay(it.date) }
                        val upcoming = dao.getUpcomingShifts(DomainLogic.todayIso())
                        NotificationScheduler.scheduleShaveReminders(context, settings, upcoming)
                        NotificationScheduler.scheduleShiftStartReminders(context, settings, upcoming, customTemplates)
                        MaamoriaWidget.updateAllWidgets(context)
                        Toast.makeText(context, "تم مسح جميع شيفتات شهر $yearMonthStr", Toast.LENGTH_SHORT).show()
                    }
                    showClearMonthDialog = false
                }) { Text("نعم، امسح الكل", color = Color(0xFFE2A4B0), fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showClearMonthDialog = false }) { Text("إلغاء", color = AppSubtle) }
            }
        )
    }

    if (showTemplateDialog) {
        var tplName by remember(editingTemplate) { mutableStateOf(editingTemplate?.name ?: "") }
        var tplStart by remember(editingTemplate) { mutableStateOf(editingTemplate?.startTime ?: "08:00") }
        var tplEnd by remember(editingTemplate) { mutableStateOf(editingTemplate?.endTime ?: "16:00") }
        var tplIsOff by remember(editingTemplate) { mutableStateOf(editingTemplate?.isOff ?: false) }

        AlertDialog(
            onDismissRequest = { showTemplateDialog = false }, containerColor = AppSurface,
            title = { Text(if (editingTemplate == null) "إضافة شيفت جديد" else "تعديل الشيفت", color = AppText, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkTextField(value = tplName, onValueChange = { tplName = it }, label = "اسم الشيفت", modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DarkTextField(value = tplStart, onValueChange = { tplStart = it }, label = "من", modifier = Modifier.weight(1f))
                        DarkTextField(value = tplEnd, onValueChange = { tplEnd = it }, label = "إلى", modifier = Modifier.weight(1f))
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Text("يوم راحة / إجازة", color = AppText, fontSize = 13.sp)
                        Switch(checked = tplIsOff, onCheckedChange = { tplIsOff = it })
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val cleanName = tplName.trim()
                    if (cleanName.isNotBlank() && cleanName.lowercase() !in fixedNamesLower) {
                        scope.launch { dao.upsertShiftTemplate(ShiftTemplateEntity(editingTemplate?.id ?: 0L, cleanName, tplStart, tplEnd, 0, if (tplIsOff) "#5A6577" else "#5E86C7", tplIsOff)) }
                        showTemplateDialog = false
                    }
                }) { Text("حفظ", color = TabColorShifts) }
            },
            dismissButton = { TextButton(onClick = { showTemplateDialog = false }) { Text("إلغاء", color = AppSubtle) } }
        )
    }
}
