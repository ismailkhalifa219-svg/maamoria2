package com.ismail.maamoria2.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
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
import com.ismail.maamoria2.ui.theme.*
import com.ismail.maamoria2.widget.MaamoriaWidget
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShiftsTabScreen(db: AppDatabase, settings: UserSettings, onOpenReportDate: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = db.appDao()

    var currentYm by remember { mutableStateOf(YearMonth.now()) }
    val ymPrefix = remember(currentYm) { "%04d-%02d".format(currentYm.year, currentYm.monthValue) }

    val monthShifts by dao.getShiftsForMonth(ymPrefix).collectAsState(initial = emptyList())
    val allReports by dao.getAllReports().collectAsState(initial = emptyList())
    val dbTemplates by dao.getAllShiftTemplates().collectAsState(initial = emptyList())
    val templates = dbTemplates.ifEmpty { DomainLogic.DEFAULT_SHIFTS }

    var selectedDate by remember { mutableStateOf("") }
    var paintTemplateName by remember { mutableStateOf("") }

    val undoStack = remember { mutableStateListOf<List<ShiftDayEntity>>() }
    val redoStack = remember { mutableStateListOf<List<ShiftDayEntity>>() }

    fun pushSnapshot() {
        undoStack.add(monthShifts.toList())
        if (undoStack.size > 20) undoStack.removeAt(0)
        redoStack.clear()
    }

    val shiftsByDate = remember(monthShifts) { monthShifts.associateBy { it.date } }

    val monthStats = remember(monthShifts, templates) {
        var workDays = 0
        var totalMins = 0
        val countsPerTemplate = mutableMapOf<String, Pair<Int, Int>>()
        monthShifts.forEach { dayEntity ->
            val names = dayEntity.shiftType.split(" / ").map { it.trim() }.filter { it.isNotEmpty() }
            var dayHasWork = false
            names.forEach { nm ->
                val tpl = templates.find { it.name == nm }
                val mins = if (tpl != null && !tpl.isOff) maxOf(0, DomainLogic.minutesDiff(tpl.startTime, tpl.endTime) - tpl.breakMinutes) else 0
                if (tpl != null && !tpl.isOff) dayHasWork = true
                totalMins += mins
                val prev = countsPerTemplate[nm] ?: (0 to 0)
                countsPerTemplate[nm] = (prev.first + 1) to (prev.second + mins)
            }
            if (dayHasWork) workDays++
        }
        Triple(workDays, totalMins, countsPerTemplate)
    }

    fun toggleShiftForDate(isoDate: String, tpl: ShiftTemplateEntity) {
        scope.launch {
            pushSnapshot()
            val existing = shiftsByDate[isoDate]
            val currentNames = existing?.shiftType?.split(" / ")?.map { it.trim() }?.filter { it.isNotEmpty() }?.toMutableList() ?: mutableListOf()
            if (currentNames.contains(tpl.name)) currentNames.remove(tpl.name) else currentNames.add(tpl.name)
            if (currentNames.isEmpty()) {
                dao.deleteShiftDay(isoDate)
            } else {
                val primaryTpl = templates.find { it.name == currentNames.first() } ?: tpl
                dao.upsertShiftDay(ShiftDayEntity(isoDate, currentNames.joinToString(" / "), primaryTpl.colorHex, primaryTpl.isOff))
            }
            MaamoriaWidget.updateAllWidgets(context)
        }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 16.dp)
    ) {
        item {
            SectionCard(title = "جدول الشيفتات الشهري", accentColor = TabColorShifts) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    MiniActionButton("السابق") { currentYm = currentYm.minusMonths(1) }
                    Text("${currentYm.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)} ${currentYm.year}", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFFA99BD1))
                    MiniActionButton("التالي") { currentYm = currentYm.plusMonths(1) }
                }
                Spacer(modifier = Modifier.height(8.dp))
                if (monthStats.third.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        monthStats.third.forEach { (name, pair) ->
                            val tpl = templates.find { it.name == name }
                            val badgeColor = parseHexColorSafe(tpl?.colorHex ?: "#72639C")
                            Column(modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(AppSurfaceDark).border(1.dp, badgeColor, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(name, fontSize = 11.sp, color = AppSubtle)
                                Text("${pair.first} d", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = AppText)
                                Text(if (tpl?.isOff == true) "Off" else DomainLogic.formatDuration(pair.second), fontSize = 10.sp, color = badgeColor)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                }
                Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(AppSurfaceDark).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatBox("أيام العمل", "${monthStats.first}", Modifier.weight(1f))
                    StatBox("صافي الساعات", DomainLogic.formatDuration(monthStats.second), Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                    MiniActionButton("تراجع", modifier = Modifier.weight(1f)) {
                        if (undoStack.isNotEmpty()) {
                            val prev = undoStack.removeAt(undoStack.lastIndex); redoStack.add(monthShifts.toList())
                            scope.launch { dao.clearMonthShifts(ymPrefix); prev.forEach { dao.upsertShiftDay(it) }; MaamoriaWidget.updateAllWidgets(context) }
                        }
                    }
                    MiniActionButton("إعادة", modifier = Modifier.weight(1f)) {
                        if (redoStack.isNotEmpty()) {
                            val next = redoStack.removeAt(redoStack.lastIndex); undoStack.add(monthShifts.toList())
                            scope.launch { dao.clearMonthShifts(ymPrefix); next.forEach { dao.upsertShiftDay(it) }; MaamoriaWidget.updateAllWidgets(context) }
                        }
                    }
                    MiniActionButton("تكرار الأسبوع", modifier = Modifier.weight(1.2f)) {
                        scope.launch {
                            pushSnapshot()
                            val firstWeek = (1..7).mapNotNull { d -> shiftsByDate["%04d-%02d-%02d".format(currentYm.year, currentYm.monthValue, d)] }
                            if (firstWeek.isEmpty()) Toast.makeText(context, "سجّل أول 7 أيام من الشهر أولاً", Toast.LENGTH_SHORT).show()
                            else {
                                for (day in 8..currentYm.lengthOfMonth()) {
                                    val src = firstWeek[(day - 1) % 7]
                                    dao.upsertShiftDay(src.copy(date = "%04d-%02d-%02d".format(currentYm.year, currentYm.monthValue, day)))
                                }
                                MaamoriaWidget.updateAllWidgets(context)
                                Toast.makeText(context, "تم تكرار نمط الأسبوع على الشهر", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    MiniActionButton("مسح الشهر", isDanger = true, modifier = Modifier.weight(1f)) {
                        scope.launch { pushSnapshot(); dao.clearMonthShifts(ymPrefix); MaamoriaWidget.updateAllWidgets(context) }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    listOf("Sat", "Sun", "Mon", "Tue", "Wed", "Thu", "Fri").forEach { w ->
                        Text(w, modifier = Modifier.weight(1f), textAlign = TextAlign.Center, fontSize = 11.sp, color = AppSubtle, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                val firstDayOfMonth = currentYm.atDay(1)
                val startOffset = (firstDayOfMonth.dayOfWeek.value % 7 + 1) % 7
                val daysInMonth = currentYm.lengthOfMonth()
                val totalCells = ((startOffset + daysInMonth + 6) / 7) * 7
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (rowIdx in 0 until (totalCells / 7)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.fillMaxWidth()) {
                            for (colIdx in 0 until 7) {
                                val dayNum = rowIdx * 7 + colIdx - startOffset + 1
                                if (dayNum < 1 || dayNum > daysInMonth) {
                                    Spacer(modifier = Modifier.weight(1f).height(56.dp))
                                } else {
                                    val iso = "%04d-%02d-%02d".format(currentYm.year, currentYm.monthValue, dayNum)
                                    val dayShift = shiftsByDate[iso]
                                    val isSelected = selectedDate == iso
                                    val hasReport = allReports.any { it.date == iso }
                                    Column(
                                        modifier = Modifier.weight(1f).height(58.dp).clip(RoundedCornerShape(8.dp)).background(AppSurface2)
                                            .border(if (isSelected) 1.5.dp else 1.dp, if (isSelected) TabColorShifts else AppBorder, RoundedCornerShape(8.dp))
                                            .clickable {
                                                if (paintTemplateName.isNotBlank()) templates.find { it.name == paintTemplateName }?.let { toggleShiftForDate(iso, it) }
                                                else selectedDate = iso
                                            }.padding(3.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text("$dayNum", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = AppText)
                                        if (dayShift != null) {
                                            Box(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)).background(parseHexColorSafe(dayShift.colorHex)).padding(horizontal = 2.dp, vertical = 1.dp), contentAlignment = Alignment.Center) {
                                                Text(dayShift.shiftType, fontSize = 9.sp, fontWeight = FontWeight.ExtraBold, color = AppOuterBg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                        if (hasReport) Text("R", fontSize = 9.sp, color = TabColorDaily, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Text("التلوين السريع (اختر شيفت ثم المس الأيام):", fontSize = 11.sp, color = AppSubtle)
                Spacer(modifier = Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    templates.forEach { tpl ->
                        val isPainting = paintTemplateName == tpl.name
                        Box(
                            modifier = Modifier.clip(RoundedCornerShape(9.dp)).background(parseHexColorSafe(tpl.colorHex))
                                .border(if (isPainting) 2.dp else 0.dp, Color.White, RoundedCornerShape(9.dp))
                                .clickable { paintTemplateName = if (isPainting) "" else tpl.name }.padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text((if (isPainting) "🖌 " else "") + tpl.name, color = Color(0xFF15161E), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }

                if (selectedDate.isNotBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(color = AppBorder)
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("تعديل يوم: $selectedDate", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color(0xFFD6B67C))
                        MiniActionButton("فتح تقرير اليوم", highlight = true) { onOpenReportDate(selectedDate) }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    val activeNames = shiftsByDate[selectedDate]?.shiftType?.split(" / ")?.map { it.trim() } ?: emptyList()
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        templates.forEach { tpl ->
                            val isOn = activeNames.contains(tpl.name)
                            Box(modifier = Modifier.clip(RoundedCornerShape(9.dp)).background(parseHexColorSafe(tpl.colorHex)).clickable { toggleShiftForDate(selectedDate, tpl) }.padding(horizontal = 10.dp, vertical = 6.dp)) {
                                Text((if (isOn) "✓ " else "") + tpl.name, color = Color(0xFF15161E), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    ExportActionBtn("Excel الشيفتات", BtnExcelColor, Modifier.weight(1f)) {
                        ExportManager.exportShiftsCsv(context, monthShifts, "shifts-$ymPrefix.csv")
                    }
                    ExportActionBtn("مشاركة الملخص", BtnShiftColor, Modifier.weight(1f)) {
                        ExportManager.shareText(context, "ملخص الشيفتات", "ملخص شيفتات شهر $ymPrefix\nأيام العمل: ${monthStats.first} | صافي الساعات: ${DomainLogic.formatDuration(monthStats.second)}")
                    }
                }
            }
        }
        item {
            var tplName by remember { mutableStateOf("") }
            var tplStart by remember { mutableStateOf("07:00") }
            var tplEnd by remember { mutableStateOf("15:00") }
            var tplColor by remember { mutableStateOf("#e0af68") }
            var tplIsOff by remember { mutableStateOf(false) }
            var cycleStart by remember { mutableStateOf(DomainLogic.todayIso()) }
            var cycleDays by remember { mutableStateOf("30") }
            var cycleSequence by remember { mutableStateOf(listOf("Morning Shift", "Morning Shift", "Night", "Night", "Off", "Off")) }

            SectionCard(title = "قوالب الشيفتات والدورة المتكررة", accentColor = TabColorShifts) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    templates.forEach { t ->
                        Row(modifier = Modifier.clip(CircleShape).background(AppSurface2).border(1.dp, AppBorder, CircleShape).padding(horizontal = 10.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(parseHexColorSafe(t.colorHex)))
                            Text(t.name, fontSize = 11.sp, color = AppText, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DarkTextField(value = tplName, onValueChange = { tplName = it }, label = "اسم الشيفت", modifier = Modifier.weight(1.3f))
                    DarkTextField(value = tplStart, onValueChange = { tplStart = it }, label = "البداية", modifier = Modifier.weight(0.85f))
                    DarkTextField(value = tplEnd, onValueChange = { tplEnd = it }, label = "النهاية", modifier = Modifier.weight(0.85f))
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = tplIsOff, onCheckedChange = { tplIsOff = it })
                        Text("راحة / إجازة", fontSize = 12.sp, color = AppText)
                    }
                    MiniActionButton("حفظ القالب", highlight = true) {
                        if (tplName.isNotBlank()) scope.launch { dao.upsertShiftTemplate(ShiftTemplateEntity(0L, tplName.trim(), tplStart, tplEnd, 0, tplColor, tplIsOff)); tplName = "" }
                    }
                }
                HorizontalDivider(color = AppBorder, modifier = Modifier.padding(vertical = 8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkTextField(value = cycleStart, onValueChange = { cycleStart = it }, label = "بداية الدورة", modifier = Modifier.weight(1f))
                    DarkTextField(value = cycleDays, onValueChange = { cycleDays = it }, label = "عدد الأيام", modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text("اضغط لإضافة يوم إلى نمط الدورة:", fontSize = 11.sp, color = AppSubtle)
                Spacer(modifier = Modifier.height(4.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    templates.forEach { tpl ->
                        Box(
                            modifier = Modifier.clip(RoundedCornerShape(9.dp)).background(parseHexColorSafe(tpl.colorHex))
                                .clickable { cycleSequence = cycleSequence + tpl.name }.padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text("+ ${tpl.name}", color = Color(0xFF15161E), fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                if (cycleSequence.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        cycleSequence.forEachIndexed { idx, sName ->
                            val tpl = templates.find { it.name == sName }
                            Box(
                                modifier = Modifier.clip(RoundedCornerShape(7.dp)).background(parseHexColorSafe(tpl?.colorHex ?: "#72639C"))
                                    .clickable { cycleSequence = cycleSequence.filterIndexed { i, _ -> i != idx } }.padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text("${idx + 1}: $sName ✕", color = Color(0xFF15161E), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    MiniActionButton("مسح النمط", isDanger = true) { cycleSequence = emptyList() }
                    Button(
                        onClick = {
                            val count = cycleDays.toIntOrNull() ?: 30
                            if (cycleSequence.isNotEmpty()) {
                                scope.launch {
                                    val startDt = LocalDate.parse(cycleStart)
                                    for (i in 0 until count) {
                                        val dt = startDt.plusDays(i.toLong()).toString()
                                        val shName = cycleSequence[i % cycleSequence.size]
                                        val tpl = templates.find { it.name.equals(shName, true) }
                                        dao.upsertShiftDay(ShiftDayEntity(dt, tpl?.name ?: shName, tpl?.colorHex ?: "#72639C", tpl?.isOff ?: false))
                                    }
                                    MaamoriaWidget.updateAllWidgets(context)
                                    Toast.makeText(context, "تم تطبيق الدورة بنجاح", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = TabColorShifts, contentColor = AppOuterBg),
                        modifier = Modifier.weight(1f)
                    ) { Text("تطبيق الدورة", fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

fun parseHexColorSafe(hex: String): Color = try { Color(android.graphics.Color.parseColor(hex)) } catch (_: Exception) { TabColorShifts }
