package com.ismail.maamoria2.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
    val subtitle: String,
    val startTime: String,
    val endTime: String,
    val colorHex: String,
    val isOff: Boolean,
    val isFixed: Boolean
)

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
            SuperShiftItem(-1L, "Morning Shift", "7 ص - 3 م", "07:00", "15:00", "#e0af68", false, true),
            SuperShiftItem(-2L, "Night Shift", "3 م - 11 م", "15:00", "23:00", "#bb9af7", false, true),
            SuperShiftItem(-3L, "Day Shift", "7 ص - 11 م", "07:00", "23:00", "#7aa2f7", false, true),
            SuperShiftItem(-4L, "Off", "راحة", "00:00", "00:00", "#565f89", true, true),
            SuperShiftItem(-5L, "Leave", "إجازة", "00:00", "00:00", "#9ece6a", true, true)
        )
    }

    val fixedNamesLower = remember { fixedShifts.map { it.name.lowercase() }.toSet() }
    val allShiftsList = remember(customTemplates) {
        val customs = customTemplates
            .filter { it.name.trim().lowercase() !in fixedNamesLower }
            .distinctBy { it.name.trim().lowercase() }
            .map {
                SuperShiftItem(it.id, it.name, "${it.startTime} - ${it.endTime}", it.startTime, it.endTime, it.colorHex, it.isOff, false)
            }
        fixedShifts + customs
    }
    var selectedDate by remember { mutableStateOf(DomainLogic.todayIso()) }
    var multiSelectMode by remember { mutableStateOf(false) }
    val selectedDatesSet = remember { mutableStateListOf<String>() }

    var showTemplateDialog by remember { mutableStateOf(false) }
    var editingTemplate by remember { mutableStateOf<ShiftTemplateEntity?>(null) }

    var cycleStartDate by remember { mutableStateOf(DomainLogic.todayIso()) }
    var cycleMonthsCount by remember { mutableStateOf("2") }
    val cycleSequence = remember { mutableStateListOf<String>() }

    val shiftsMap = remember(shiftsInMonth) { shiftsInMonth.associateBy { it.date.take(10) } }
    val workDaysCount = shiftsInMonth.count { !it.isOff && it.shiftType.isNotBlank() }
    val offDaysCount = shiftsInMonth.count { it.isOff || it.shiftType.contains("Off", true) || it.shiftType.contains("Leave", true) }
    val totalMonthHours = remember(shiftsInMonth, allShiftsList) {
        shiftsInMonth.sumOf { s ->
            val matched = allShiftsList.firstOrNull { s.shiftType.contains(it.name, true) }
            if (matched != null && !matched.isOff) {
                maxOf(0, DomainLogic.minutesDiff(matched.startTime, matched.endTime)) / 60.0
            } else 0.0
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 16.dp)
    ) {
        item {
            SectionCard(title = "جدول الشيفتات الشهري", accentColor = TabColorShifts, trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    MiniActionButton("◀") { currentMonth = currentMonth.minusMonths(1) }
                    Text(yearMonthStr, fontWeight = FontWeight.ExtraBold, color = AppText, fontSize = 13.sp)
                    MiniActionButton("▶") { currentMonth = currentMonth.plusMonths(1) }
                }
            }) {
                Row(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(AppSurfaceDark).padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StatBox("أيام العمل", "$workDaysCount", Modifier.weight(1f))
                    StatBox("الراحة/الإجازة", "$offDaysCount", Modifier.weight(1f))
                    StatBox("الساعات", "%.1f س".format(totalMonthHours), Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    MiniActionButton(
                        if (multiSelectMode) "✓ تحديد متعدد (${selectedDatesSet.size})" else "تحديد أيام متعددة",
                        highlight = multiSelectMode,
                        modifier = Modifier.weight(1f)
                    ) {
                        multiSelectMode = !multiSelectMode
                        if (!multiSelectMode) selectedDatesSet.clear()
                    }
                    MiniActionButton("+ شيفت جديد") { editingTemplate = null; showTemplateDialog = true }
                    ExportActionBtn("Excel", BtnExcelColor, Modifier.width(74.dp)) {
                        ExportManager.exportShiftsCsv(context, shiftsInMonth, "shifts-$yearMonthStr.xls")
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

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (row in 0 until (totalCells / 7)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                            for (col in 0 until 7) {
                                val idx = row * 7 + col
                                val dayNum = idx - offset + 1
                                if (dayNum in 1..daysInMonth) {
                                    val iso = currentMonth.atDay(dayNum).toString()
                                    val shift = shiftsMap[iso]
                                    val isSelected = if (multiSelectMode) selectedDatesSet.contains(iso) else selectedDate == iso
                                    val isToday = iso == DomainLogic.todayIso()
                                    val badgeColor = try {
                                        if (shift != null) Color(android.graphics.Color.parseColor(shift.colorHex)) else Color.Transparent
                                    } catch (_: Exception) { TabColorShifts }

                                    Column(
                                        modifier = Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(8.dp))
                                            .background(if (isSelected) TabColorShifts.copy(alpha = 0.25f) else AppSurfaceDark)
                                            .border(
                                                width = if (isSelected || isToday) 1.5.dp else 1.dp,
                                                color = when { isSelected -> TabColorShifts; isToday -> TabColorDaily; else -> AppBorder },
                                                shape = RoundedCornerShape(8.dp)
                                            )
                                            .clickable {
                                                if (multiSelectMode) {
                                                    if (selectedDatesSet.contains(iso)) selectedDatesSet.remove(iso) else selectedDatesSet.add(iso)
                                                } else selectedDate = iso
                                            }.padding(3.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text("$dayNum", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (isToday) TabColorDaily else AppText)
                                            if (shift != null && shift.notes.isNotBlank()) {
                                                Text("★", fontSize = 9.sp, color = Color(0xFFFFD166))
                                            }
                                        }
                                        if (shift != null && shift.shiftType.isNotBlank()) {
                                            Box(
                                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(badgeColor.copy(alpha = 0.85f)).padding(vertical = 1.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(shift.shiftType.take(7), fontSize = 8.sp, fontWeight = FontWeight.Bold, color = AppOuterBg, maxLines = 1)
                                            }
                                        }
                                    }
                                } else {
                                    Spacer(modifier = Modifier.weight(1f).height(54.dp))
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text("الشيفتات (اضغط للتعيين لليوم $selectedDate):", color = AppSubtle, fontSize = 11.sp)
                Spacer(modifier = Modifier.height(6.dp))

                val targetDates = if (multiSelectMode && selectedDatesSet.isNotEmpty()) selectedDatesSet.toList() else listOf(selectedDate)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    allShiftsList.chunked(2).forEach { rowItems ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            rowItems.forEach { item ->
                                val tColor = try { Color(android.graphics.Color.parseColor(item.colorHex)) } catch (_: Exception) { TabColorShifts }
                                Row(
                                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                                        .background(tColor.copy(alpha = 0.2f))
                                        .border(1.dp, tColor, RoundedCornerShape(10.dp))
                                        .clickable {
                                            scope.launch {
                                                targetDates.forEach { dt ->
                                                    val existing = shiftsMap[dt]
                                                    val currentTypes = existing?.shiftType?.split(" / ")?.filter { it.isNotBlank() }?.toMutableList() ?: mutableListOf()
                                                    if (currentTypes.contains(item.name)) currentTypes.remove(item.name) else currentTypes.add(item.name)
                                                    if (currentTypes.isEmpty()) {
                                                        if (existing != null && existing.notes.isBlank()) dao.deleteShiftDay(existing.date)
                                                        else if (existing != null) dao.upsertShiftDay(existing.copy(shiftType = "", isOff = false))
                                                    } else {
                                                        dao.upsertShiftDay(ShiftDayEntity(dt, currentTypes.joinToString(" / "), item.colorHex, item.isOff, existing?.notes ?: ""))
                                                    }
                                                }
                                                NotificationScheduler.scheduleShaveReminders(context, settings, shiftsInMonth)
                                                MaamoriaWidget.updateAllWidgets(context)
                                            }
                                        }.padding(horizontal = 8.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.name, color = AppText, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                        Text(item.subtitle, color = AppSubtle, fontSize = 9.sp, maxLines = 1)
                                    }
                                    if (!item.isFixed) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text("✎", color = TabColorDaily, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable {
                                                editingTemplate = customTemplates.firstOrNull { it.id == item.id }; showTemplateDialog = true
                                            })
                                            Text("✕", color = Color(0xFFE2A4B0), fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.clickable {
                                                scope.launch {
                                                    customTemplates.firstOrNull { it.id == item.id }?.let { dao.deleteShiftTemplate(it) }
                                                    Toast.makeText(context, "تم حذف ${item.name}", Toast.LENGTH_SHORT).show()
                                                }
                                            })
                                        }
                                    }
                                }
                            }
                            if (rowItems.size == 1) Spacer(modifier = Modifier.weight(1f))
                        }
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
                        ) { Text("+ $tag", color = Color(0xFFFFD166), fontSize = 10.sp, fontWeight = FontWeight.Bold) }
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
                Text("اضغط على الشيفتات بالترتيب لتكوين الدورة:", color = AppSubtle, fontSize = 11.sp)
                Spacer(modifier = Modifier.height(4.dp))
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    allShiftsList.forEach { item ->
                        val tColor = try { Color(android.graphics.Color.parseColor(item.colorHex)) } catch (_: Exception) { TabColorShifts }
                        Box(
                            modifier = Modifier.clip(RoundedCornerShape(9.dp)).background(tColor.copy(alpha = 0.25f)).border(1.dp, tColor, RoundedCornerShape(9.dp))
                                .clickable { cycleSequence.add(item.name) }.padding(horizontal = 10.dp, vertical = 7.dp)
                        ) { Text("+ ${item.name}", color = AppText, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Box(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(AppSurfaceDark).border(1.dp, AppBorder, RoundedCornerShape(10.dp)).padding(10.dp)) {
                    if (cycleSequence.isEmpty()) Text("لم يتم اختيار أيام الدورة بعد (اضغط على أزرار الشيفتات بالأعلى)", color = AppSubtle, fontSize = 11.sp)
                    else Text("ترتيب الدورة (${cycleSequence.size} يوم): " + cycleSequence.mapIndexed { idx, s -> "${idx + 1}.$s" }.joinToString(" ← "), color = TabColorDaily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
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
                                dao.upsertShiftDay(ShiftDayEntity(cur.toString(), matched?.name ?: name, matched?.colorHex ?: "#7aa2f7", matched?.isOff ?: name.equals("Off", true), existingNote))
                                cur = cur.plusDays(1); i++
                            }
                            NotificationScheduler.scheduleShaveReminders(context, settings, shiftsInMonth)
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
                        scope.launch { dao.upsertShiftTemplate(ShiftTemplateEntity(editingTemplate?.id ?: 0L, cleanName, tplStart, tplEnd, 0, if (tplIsOff) "#565f89" else "#7aa2f7", tplIsOff)) }
                        showTemplateDialog = false
                    }
                }) { Text("حفظ", color = TabColorShifts) }
            },
            dismissButton = { TextButton(onClick = { showTemplateDialog = false }) { Text("إلغاء", color = AppSubtle) } }
        )
    }
}
