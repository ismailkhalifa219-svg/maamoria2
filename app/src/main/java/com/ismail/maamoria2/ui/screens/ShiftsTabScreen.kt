package com.ismail.maamoria2.ui.screens

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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

@Composable
fun ShiftsTabScreen(db: AppDatabase, settings: UserSettings, onOpenReportDate: (String) -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = db.appDao()

    var currentMonth by remember { mutableStateOf(YearMonth.now()) }
    val yearMonthStr = currentMonth.toString()
    val shiftsInMonth by dao.getShiftsForMonth(yearMonthStr).collectAsState(initial = emptyList())
    val templates by dao.getAllShiftTemplates().collectAsState(initial = emptyList())

    var selectedDate by remember { mutableStateOf(DomainLogic.todayIso()) }
    var multiSelectMode by remember { mutableStateOf(false) }
    val selectedDatesSet = remember { mutableStateListOf<String>() }

    var showAddTemplateDialog by remember { mutableStateOf(false) }
    var cycleStartDate by remember { mutableStateOf(DomainLogic.todayIso()) }
    var cyclePattern by remember { mutableStateOf("Morning Shift,Morning Shift,Day Shift,Day Shift,Night,Night,Off,Off") }
    var cycleMonthsCount by remember { mutableStateOf("2") }

    LaunchedEffect(Unit) {
        if (templates.isEmpty()) {
            val defaults = listOf(
                ShiftTemplateEntity(0, "Morning Shift", "07:00", "15:00", 0, "#e0af68", false),
                ShiftTemplateEntity(0, "Day Shift", "09:00", "17:00", 0, "#7aa2f7", false),
                ShiftTemplateEntity(0, "Night", "19:00", "07:00", 0, "#bb9af7", false),
                ShiftTemplateEntity(0, "Off", "00:00", "00:00", 0, "#565f89", true),
                ShiftTemplateEntity(0, "Leave", "00:00", "00:00", 0, "#9ece6a", true)
            )
            defaults.forEach { dao.upsertShiftTemplate(it) }
        }
    }

    val shiftsMap = remember(shiftsInMonth) { shiftsInMonth.associateBy { it.date } }
    val workDaysCount = shiftsInMonth.count { !it.isOff && it.shiftType.isNotBlank() }
    val offDaysCount = shiftsInMonth.count { it.isOff || it.shiftType.contains("Off", true) || it.shiftType.contains("Leave", true) }
    val totalMonthHours = remember(shiftsInMonth, templates) {
        shiftsInMonth.sumOf { s ->
            val tpl = templates.firstOrNull { s.shiftType.contains(it.name, true) }
            if (tpl != null && !tpl.isOff) {
                val mins = maxOf(0, DomainLogic.minutesDiff(tpl.startTime, tpl.endTime) - tpl.breakMinutes)
                mins / 60.0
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
                    MiniActionButton(if (multiSelectMode) "✓ تحديد متعدد (${selectedDatesSet.size})" else "تحديد أيام متعددة", highlight = multiSelectMode) {
                        multiSelectMode = !multiSelectMode
                        if (!multiSelectMode) selectedDatesSet.clear()
                    }
                    MiniActionButton("+ قالب شيفت") { showAddTemplateDialog = true }
                    ExportActionBtn("Excel", BtnExcelColor, Modifier.width(74.dp)) {
                        ExportManager.exportShiftsCsv(context, shiftsInMonth, "shifts-$yearMonthStr.xls")
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                val targetDates = if (multiSelectMode && selectedDatesSet.isNotEmpty()) selectedDatesSet.toList() else listOf(selectedDate)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    templates.chunked(2).forEach { rowTpls ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                            rowTpls.forEach { tpl ->
                                val tColor = try { Color(android.graphics.Color.parseColor(tpl.colorHex)) } catch (_: Exception) { TabColorShifts }
                                Row(
                                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(9.dp))
                                        .background(tColor.copy(alpha = 0.22f))
                                        .border(1.dp, tColor, RoundedCornerShape(9.dp))
                                        .padding(horizontal = 8.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        tpl.name,
                                        color = AppText,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f).clickable {
                                            scope.launch {
                                                targetDates.forEach { dt ->
                                                    val existing = shiftsMap[dt]
                                                    val currentTypes = existing?.shiftType?.split(" / ")?.filter { it.isNotBlank() }?.toMutableList() ?: mutableListOf()
                                                    if (currentTypes.contains(tpl.name)) currentTypes.remove(tpl.name) else currentTypes.add(tpl.name)
                                                    if (currentTypes.isEmpty()) {
                                                        existing?.let { dao.deleteShiftDay(it.date) }
                                                    } else {
                                                        dao.upsertShiftDay(ShiftDayEntity(dt, currentTypes.joinToString(" / "), tpl.colorHex, tpl.isOff, existing?.notes ?: ""))
                                                    }
                                                }
                                                NotificationScheduler.scheduleShaveReminders(context, settings, shiftsInMonth)
                                                MaamoriaWidget.updateAllWidgets(context)
                                            }
                                        }
                                    )
                                    Text(
                                        "✕",
                                        color = Color(0xFFE2A4B0),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.clickable {
                                            scope.launch {
                                                dao.deleteShiftTemplate(tpl)
                                                Toast.makeText(context, "تم حذف قالب ${tpl.name}", Toast.LENGTH_SHORT).show()
                                            }
                                        }.padding(start = 6.dp)
                                    )
                                }
                            }
                            if (rowTpls.size == 1) Spacer(modifier = Modifier.weight(1f))
                        }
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
                                        modifier = Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(8.dp))
                                            .background(if (isSelected) TabColorShifts.copy(alpha = 0.25f) else AppSurfaceDark)
                                            .border(
                                                width = if (isSelected || isToday) 1.5.dp else 1.dp,
                                                color = when {
                                                    isSelected -> TabColorShifts
                                                    isToday -> TabColorDaily
                                                    else -> AppBorder
                                                },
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
                                        Text("$dayNum", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (isToday) TabColorDaily else AppText)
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
                                    Spacer(modifier = Modifier.weight(1f).height(52.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            val activeShift = shiftsMap[selectedDate]
            var dayNotes by remember(selectedDate, activeShift?.notes) { mutableStateOf(activeShift?.notes ?: "") }
            SectionCard(title = "تفاصيل يوم $selectedDate", accentColor = TabColorShifts, trailing = {
                if (activeShift != null) {
                    MiniActionButton("مسح شيفت اليوم", isDanger = true) {
                        scope.launch {
                            dao.deleteShiftDay(activeShift.date)
                            MaamoriaWidget.updateAllWidgets(context)
                            Toast.makeText(context, "تم مسح شيفت يوم $selectedDate", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }) {
                Text("الشيفت المسجل: ${activeShift?.shiftType ?: "غير محدد"}", color = TabColorShifts, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    DarkTextField(value = dayNotes, onValueChange = { dayNotes = it }, label = "ملاحظات اليوم", modifier = Modifier.weight(1f))
                    MiniActionButton("حفظ الملاحظة", highlight = true) {
                        scope.launch {
                            val current = activeShift ?: ShiftDayEntity(selectedDate, "", "#72639C", false, "")
                            dao.upsertShiftDay(current.copy(notes = dayNotes.trim()))
                            Toast.makeText(context, "تم حفظ ملاحظة اليوم", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        }

        item {
            SectionCard(title = "تطبيق دورة شيفتات تلقائية", accentColor = TabColorShifts) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkTextField(value = cycleStartDate, onValueChange = { cycleStartDate = it }, label = "تاريخ البداية", modifier = Modifier.weight(1f))
                    DarkTextField(value = cycleMonthsCount, onValueChange = { cycleMonthsCount = it }, label = "عدد الشهور", modifier = Modifier.weight(0.7f))
                }
                Spacer(modifier = Modifier.height(6.dp))
                DarkTextField(value = cyclePattern, onValueChange = { cyclePattern = it }, label = "الترتيب (مفصول بفاصلة)", modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = {
                        scope.launch {
                            val parts = cyclePattern.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                            val start = try { LocalDate.parse(cycleStartDate) } catch (_: Exception) { LocalDate.now() }
                            val months = (cycleMonthsCount.toIntOrNull() ?: 2).coerceIn(1, 12)
                            val end = start.plusMonths(months.toLong())
                            if (parts.isNotEmpty()) {
                                var cur = start
                                var i = 0
                                while (!cur.isAfter(end)) {
                                    val name = parts[i % parts.size]
                                    val tpl = templates.firstOrNull { it.name.equals(name, true) }
                                    dao.upsertShiftDay(ShiftDayEntity(cur.toString(), tpl?.name ?: name, tpl?.colorHex ?: "#7aa2f7", tpl?.isOff ?: name.equals("Off", true)))
                                    cur = cur.plusDays(1)
                                    i++
                                }
                                NotificationScheduler.scheduleShaveReminders(context, settings, shiftsInMonth)
                                MaamoriaWidget.updateAllWidgets(context)
                                Toast.makeText(context, "تم توزيع الدورة بنجاح", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = TabColorShifts, contentColor = AppOuterBg),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("تطبيق الدورة", fontWeight = FontWeight.Bold) }
            }
        }
    }
    if (showAddTemplateDialog) {
        var tplName by remember { mutableStateOf("") }
        var tplStart by remember { mutableStateOf("08:00") }
        var tplEnd by remember { mutableStateOf("16:00") }
        var tplIsOff by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showAddTemplateDialog = false },
            containerColor = AppSurface,
            title = { Text("إضافة قالب شيفت جديد", color = AppText, fontWeight = FontWeight.Bold) },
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
                    if (tplName.isNotBlank()) {
                        scope.launch {
                            dao.upsertShiftTemplate(ShiftTemplateEntity(0L, tplName.trim(), tplStart, tplEnd, 0, if (tplIsOff) "#565f89" else "#7aa2f7", tplIsOff))
                        }
                        showAddTemplateDialog = false
                    }
                }) { Text("حفظ", color = TabColorShifts) }
            },
            dismissButton = { TextButton(onClick = { showAddTemplateDialog = false }) { Text("إلغاء", color = AppSubtle) } }
        )
    }
}
