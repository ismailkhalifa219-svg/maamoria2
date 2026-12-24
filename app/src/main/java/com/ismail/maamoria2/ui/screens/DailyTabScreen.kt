package com.ismail.maamoria2.ui.screens

import android.app.TimePickerDialog
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ismail.maamoria2.data.*
import com.ismail.maamoria2.domain.DomainLogic
import com.ismail.maamoria2.domain.ExportManager
import com.ismail.maamoria2.ui.theme.*
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

@Composable
fun DailyTabScreen(db: AppDatabase, settings: UserSettings, onNavigateToDocs: () -> Unit) {
    var subSection by remember { mutableStateOf("reports") }
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp)) {
        Card(
            colors = CardDefaults.cardColors(containerColor = AppSurfaceDark),
            border = BorderStroke(1.dp, AppBorder),
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(modifier = Modifier.fillMaxWidth().padding(5.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("reports" to "التقارير", "engineers" to "المهندسين", "leaves" to "الإجازات", "incidents" to "الأحداث").forEach { (key, title) ->
                    val active = subSection == key
                    Box(
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp))
                            .background(if (active) TabColorDaily else Color.Transparent)
                            .clickable { subSection = key }.padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(title, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (active) AppOuterBg else AppSubtle)
                    }
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        when (subSection) {
            "reports" -> DailyReportsSection(db, settings, onNavigateToDocs)
            "engineers" -> EngineersSection(db)
            "leaves" -> LeavesSection(db, settings)
            "incidents" -> IncidentsSection(db)
        }
    }
}
@Composable
fun DailyReportsSection(db: AppDatabase, settings: UserSettings, onNavigateToDocs: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = db.appDao()
    val settingsStore = remember { SettingsStore(context) }
    val allReports by dao.getAllReports().collectAsState(initial = emptyList())
    val allDocs by dao.getAllDocuments().collectAsState(initial = emptyList())

    val machinesDict = remember(settings.machinesDictJson) {
        val map = mutableMapOf<String, String>()
        try {
            val obj = JSONObject(settings.machinesDictJson)
            obj.keys().forEach { k -> map[k] = obj.optString(k) }
        } catch (_: Exception) { }
        map.toSortedMap(compareBy({ it.toIntOrNull() ?: Int.MAX_VALUE }, { it }))
    }
    val faultsDict = remember(settings.faultsDictJson) {
        val list = mutableListOf<String>()
        try {
            val arr = JSONArray(settings.faultsDictJson)
            for (i in 0 until arr.length()) list.add(arr.getString(i))
        } catch (_: Exception) { }
        list
    }
    val machineLocations = remember(settings.machineLocationsJson) {
        val map = mutableMapOf<String, String>()
        try {
            val obj = JSONObject(settings.machineLocationsJson)
            obj.keys().forEach { k -> map[k] = obj.optString(k) }
        } catch (_: Exception) { }
        map
    }

    var reportId by remember { mutableLongStateOf(0L) }
    var date by remember { mutableStateOf(DomainLogic.todayIso()) }
    var teamLeader by remember { mutableStateOf(if (settings.ownerRole == "teamLeader") settings.ownerName else "") }
    var technician by remember { mutableStateOf(if (settings.ownerRole == "technician") settings.ownerName else "") }
    var secondTechnician by remember { mutableStateOf(if (settings.ownerRole == "secondTechnician") settings.ownerName else "") }
    var guard by remember { mutableStateOf(if (settings.ownerRole == "guard") settings.ownerName else "") }
    var driverName by remember { mutableStateOf(if (settings.ownerRole == "driverName") settings.ownerName else "") }
    var vehicleNumber by remember { mutableStateOf("") }
    var departureTime by remember { mutableStateOf("") }
    var returnTime by remember { mutableStateOf("") }
    var signatureBase64 by remember { mutableStateOf("") }
    var showExtraDetails by remember { mutableStateOf(false) }
    var showSigDialog by remember { mutableStateOf(false) }
    var showMachineDialog by remember { mutableStateOf(false) }

    var locDialogCode by remember { mutableStateOf<String?>(null) }
    var locDialogName by remember { mutableStateOf("") }
    var locDialogUrl by remember { mutableStateOf("") }

    var visits by remember { mutableStateOf(listOf(MachineVisitItem(System.nanoTime().toString(), "", "", "", "", "", ""))) }
    var expandedVisitId by remember { mutableStateOf(visits.firstOrNull()?.id ?: "") }
    var repeatAlertMsg by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    val dayName = remember(date) { DomainLogic.getArabicDayName(date) }
    val linkedDocsCount = remember(allDocs, date) { allDocs.count { it.date == date } }
    val maintenanceWarning = remember(settings.machinesDictJson, allReports) { DomainLogic.checkMaintenanceDue60Days(settings.machinesDictJson, allReports) }
    val timeWarnings = remember(departureTime, returnTime, visits) { DomainLogic.buildTimeWarnings(departureTime, returnTime, visits) }

    val totalVisits = visits.count { it.machineNumber.isNotBlank() || it.machineName.isNotBlank() || it.visitType.isNotBlank() }
    val missionMins = DomainLogic.minutesDiff(departureTime, returnTime)
    val workMins = visits.sumOf { DomainLogic.minutesDiff(it.startTime, it.endTime) }
    val gapMins = DomainLogic.calcTravelGapMinutes(departureTime, returnTime, visits)

    fun buildReportEntity(): DailyReportEntity {
        val cleanVisits = visits.filter { it.machineNumber.isNotBlank() || it.machineName.isNotBlank() || it.visitType.isNotBlank() || it.notes.isNotBlank() }
        return DailyReportEntity(
            id = reportId, date = date, dayName = dayName,
            teamLeader = teamLeader.trim(), technician = technician.trim(), secondTechnician = secondTechnician.trim(),
            driverName = driverName.trim(), vehicleNumber = vehicleNumber.trim(), guard = guard.trim(),
            departureTime = departureTime, returnTime = returnTime, signatureBase64 = signatureBase64,
            visitsJson = DomainLogic.serializeVisits(cleanVisits)
        )
    }
    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            SectionCard(title = "التقرير اليومي", accentColor = TabColorDaily, trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    MiniActionButton("آخر تقرير") {
                        scope.launch {
                            dao.getLastReport()?.let { last ->
                                reportId = last.id; date = last.date; teamLeader = last.teamLeader; technician = last.technician
                                secondTechnician = last.secondTechnician; guard = last.guard; driverName = last.driverName
                                vehicleNumber = last.vehicleNumber; departureTime = last.departureTime; returnTime = last.returnTime
                                signatureBase64 = last.signatureBase64
                                val parsed = DomainLogic.parseVisits(last.visitsJson)
                                visits = parsed.ifEmpty { listOf(MachineVisitItem(System.nanoTime().toString(), "", "", "", "", "", "")) }
                                expandedVisitId = visits.lastOrNull()?.id ?: ""
                            }
                        }
                    }
                    MiniActionButton("جديد") {
                        reportId = 0L; date = DomainLogic.todayIso()
                        teamLeader = if (settings.ownerRole == "teamLeader") settings.ownerName else ""
                        technician = if (settings.ownerRole == "technician") settings.ownerName else ""
                        secondTechnician = ""; guard = ""; driverName = ""; vehicleNumber = ""
                        departureTime = ""; returnTime = ""; signatureBase64 = ""
                        val fresh = MachineVisitItem(System.nanoTime().toString(), "", "", "", "", "", "")
                        visits = listOf(fresh); expandedVisitId = fresh.id; repeatAlertMsg = null
                    }
                    Button(
                        onClick = {
                            scope.launch {
                                val savedId = dao.upsertReport(buildReportEntity())
                                if (reportId == 0L) reportId = savedId
                                Toast.makeText(context, "تم حفظ التقرير بنجاح", Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = TabColorDaily, contentColor = AppOuterBg),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) { Text("حفظ", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold) }
                }
            }) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkTextField(value = date, onValueChange = { date = it }, label = "التاريخ", modifier = Modifier.weight(1f))
                    DarkTextField(value = dayName, onValueChange = {}, label = "اليوم", readOnly = true, modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkTextField(value = teamLeader, onValueChange = { teamLeader = it }, label = "قائد الطقم", modifier = Modifier.weight(1f))
                    DarkTextField(value = technician, onValueChange = { technician = it }, label = "الفنى", modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkTextField(value = driverName, onValueChange = { driverName = it }, label = "السائق", modifier = Modifier.weight(1f))
                    DarkTextField(value = vehicleNumber, onValueChange = { vehicleNumber = it }, label = "رقم السيارة", modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                dao.getLastReport()?.let { last ->
                                    teamLeader = last.teamLeader; technician = last.technician; secondTechnician = last.secondTechnician
                                    guard = last.guard; driverName = last.driverName; vehicleNumber = last.vehicleNumber
                                    Toast.makeText(context, "تم نسخ آخر طاقم", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        modifier = Modifier.weight(1f), border = BorderStroke(1.dp, AppBorder)
                    ) { Text("آخر طاقم", fontSize = 11.sp, color = AppText) }
                    OutlinedButton(
                        onClick = { showSigDialog = true },
                        modifier = Modifier.weight(1f), border = BorderStroke(1.dp, if (signatureBase64.isNotBlank()) TabColorDaily else AppBorder)
                    ) { Text(if (signatureBase64.isNotBlank()) "✓ تم التوقيع" else "توقيع إلكتروني", fontSize = 11.sp, color = TabColorDaily) }
                    OutlinedButton(
                        onClick = onNavigateToDocs,
                        modifier = Modifier.weight(1f), border = BorderStroke(1.dp, TabColorDaily)
                    ) { Text("مستندات: $linkedDocsCount", fontSize = 11.sp, color = TabColorDaily) }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(AppSurfaceDark)
                        .border(1.dp, AppBorder, RoundedCornerShape(10.dp)).clickable { showExtraDetails = !showExtraDetails }.padding(10.dp)
                ) {
                    Text((if (showExtraDetails) "▼ " else "◀ ") + "تفاصيل إضافية (فني ثانٍ، حرس، مواعيد)", color = TabColorDaily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                if (showExtraDetails) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DarkTextField(value = secondTechnician, onValueChange = { secondTechnician = it }, label = "فنى ثانى", modifier = Modifier.weight(1f))
                        DarkTextField(value = guard, onValueChange = { guard = it }, label = "حرس", modifier = Modifier.weight(1f))
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TimeWithNowField(value = departureTime, onValueChange = { departureTime = it }, label = "الخروج من المقر", onNow = { departureTime = DomainLogic.nowTime() }, modifier = Modifier.weight(1f))
                        TimeWithNowField(value = returnTime, onValueChange = { returnTime = it }, label = "العودة", onNow = { returnTime = DomainLogic.nowTime() }, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        item {
            SectionCard(title = "الماكينات والأعطال", accentColor = TabColorDaily, trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    MiniActionButton("رتّب بالوقت") { visits = visits.sortedBy { DomainLogic.toMinutes(it.startTime) ?: Int.MAX_VALUE } }
                    Button(
                        onClick = {
                            val newItem = MachineVisitItem(System.nanoTime().toString(), "", "", "", "", "", "")
                            visits = visits + newItem; expandedVisitId = newItem.id
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = TabColorDaily, contentColor = AppOuterBg),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(34.dp)
                    ) { Text("+ إضافة مكنة", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                }
            }) {
                if (timeWarnings.isNotEmpty()) WarningBanner(timeWarnings.joinToString("\n") { "- $it" })
                maintenanceWarning?.let { WarningBanner(it) }
                repeatAlertMsg?.let { WarningBanner(it, isDanger = true) }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    visits.forEachIndexed { index, item ->
                        val isExpanded = expandedVisitId == item.id
                        val titlePart = (if (item.machineNumber.isNotBlank()) "#${item.machineNumber}" else "مكنة ${index + 1}") + (if (item.machineName.isNotBlank()) " - ${item.machineName}" else "")
                        val faultPart = if (item.visitType.isNotBlank()) " | ${item.visitType}" else ""
                        val timePart = if (item.startTime.isNotBlank() || item.endTime.isNotBlank()) " (${item.startTime.ifBlank { "؟" }}-${item.endTime.ifBlank { "؟" }})" else ""
                        Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(AppSurfaceDark).border(1.dp, AppBorder, RoundedCornerShape(12.dp)).padding(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(if (isExpanded) AppSurface2 else Color.Transparent)
                                    .clickable { expandedVisitId = if (isExpanded) "" else item.id }.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text((if (isExpanded) "▼ " else "▶ ") + titlePart + faultPart + timePart, color = AppText, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Text(if (isExpanded) "طي" else "فتح", color = Color(0xFFD6B67C), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            if (isExpanded) {
                                var showMachinesMenu by remember { mutableStateOf(false) }
                                var showFaultsMenu by remember { mutableStateOf(false) }

                                Spacer(modifier = Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    DarkTextField(
                                        value = item.machineNumber,
                                        onValueChange = { raw ->
                                            val code = DomainLogic.normalizeCode(raw)
                                            val autoName = machinesDict[code] ?: item.machineName
                                            visits = visits.toMutableList().also { it[index] = item.copy(machineNumber = code, machineName = autoName) }
                                            if (settings.repeatMachineAlert) {
                                                repeatAlertMsg = DomainLogic.checkRepeatMachine30Days(code, allReports, settings.repeatThreshold)
                                                if (repeatAlertMsg != null) DomainLogic.playAlertSound(settings)
                                            }
                                        },
                                        label = "رقم المكنة", modifier = Modifier.weight(0.8f)
                                    )
                                    Box(modifier = Modifier.weight(1.2f)) {
                                        DarkTextField(
                                            value = item.machineName,
                                            onValueChange = { nm -> visits = visits.toMutableList().also { it[index] = item.copy(machineName = nm) } },
                                            label = "اسم المكنة",
                                            trailingIcon = {
                                                TextButton(onClick = { showMachinesMenu = true }, contentPadding = PaddingValues(0.dp), modifier = Modifier.width(34.dp)) {
                                                    Text("▼", color = TabColorDaily, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                }
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        DropdownMenu(
                                            expanded = showMachinesMenu,
                                            onDismissRequest = { showMachinesMenu = false },
                                            modifier = Modifier.background(AppSurface).heightIn(max = 280.dp)
                                        ) {
                                            if (machinesDict.isEmpty()) {
                                                DropdownMenuItem(text = { Text("لا توجد ماكينات في القاموس", color = AppSubtle, fontSize = 12.sp) }, onClick = { showMachinesMenu = false })
                                            } else {
                                                machinesDict.forEach { (code, name) ->
                                                    DropdownMenuItem(
                                                        text = { Text("#$code - $name", color = AppText, fontSize = 12.sp) },
                                                        onClick = {
                                                            visits = visits.toMutableList().also { it[index] = item.copy(machineNumber = code, machineName = name) }
                                                            showMachinesMenu = false
                                                            if (settings.repeatMachineAlert) {
                                                                repeatAlertMsg = DomainLogic.checkRepeatMachine30Days(code, allReports, settings.repeatThreshold)
                                                                if (repeatAlertMsg != null) DomainLogic.playAlertSound(settings)
                                                            }
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Box(modifier = Modifier.fillMaxWidth()) {
                                    DarkTextField(
                                        value = item.visitType,
                                        onValueChange = { vt -> visits = visits.toMutableList().also { it[index] = item.copy(visitType = vt) } },
                                        label = "الزيارة / العطل",
                                        trailingIcon = {
                                            TextButton(onClick = { showFaultsMenu = true }, contentPadding = PaddingValues(0.dp), modifier = Modifier.width(34.dp)) {
                                                Text("▼", color = Color(0xFFD6B67C), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    DropdownMenu(
                                        expanded = showFaultsMenu,
                                        onDismissRequest = { showFaultsMenu = false },
                                        modifier = Modifier.background(AppSurface).heightIn(max = 280.dp)
                                    ) {
                                        if (faultsDict.isEmpty()) {
                                            DropdownMenuItem(text = { Text("لا توجد أعطال في القاموس", color = AppSubtle, fontSize = 12.sp) }, onClick = { showFaultsMenu = false })
                                        } else {
                                            faultsDict.forEach { fault ->
                                                DropdownMenuItem(
                                                    text = { Text(fault, color = AppText, fontSize = 12.sp) },
                                                    onClick = {
                                                        val newVal = if (item.visitType.isBlank()) fault else "${item.visitType.trim()} + $fault"
                                                        visits = visits.toMutableList().also { it[index] = item.copy(visitType = newVal) }
                                                        showFaultsMenu = false
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TimeWithNowField(
                                        value = item.startTime,
                                        onValueChange = { st -> visits = visits.toMutableList().also { it[index] = item.copy(startTime = st) } },
                                        label = "بداية",
                                        onNow = {
                                            val now = DomainLogic.nowTime()
                                            val mutable = visits.toMutableList()
                                            mutable[index] = item.copy(startTime = now)
                                            if (index > 0 && mutable[index - 1].startTime.isNotBlank() && mutable[index - 1].endTime.isBlank()) {
                                                mutable[index - 1] = mutable[index - 1].copy(endTime = now)
                                            }
                                            visits = mutable
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    TimeWithNowField(value = item.endTime, onValueChange = { en -> visits = visits.toMutableList().also { it[index] = item.copy(endTime = en) } }, label = "نهاية", onNow = { visits = visits.toMutableList().also { it[index] = item.copy(endTime = DomainLogic.nowTime()) } }, modifier = Modifier.weight(1f))
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                DarkTextField(value = item.notes, onValueChange = { nt -> visits = visits.toMutableList().also { it[index] = item.copy(notes = nt) } }, label = "ملاحظات", modifier = Modifier.fillMaxWidth())
                                Spacer(modifier = Modifier.height(6.dp))
                                val savedLoc = machineLocations[item.machineNumber]
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            if (item.machineNumber.isBlank() && savedLoc.isNullOrBlank()) {
                                                Toast.makeText(context, "اكتب رقم المكنة أو احفظ اللوكيشن أولاً", Toast.LENGTH_SHORT).show()
                                            } else if (!savedLoc.isNullOrBlank()) {
                                                val targetUri = if (savedLoc.startsWith("http") || savedLoc.startsWith("geo:")) Uri.parse(savedLoc)
                                                else Uri.parse("geo:0,0?q=${Uri.encode(savedLoc)}")
                                                context.startActivity(Intent(Intent.ACTION_VIEW, targetUri))
                                            } else {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode("مكنة ${item.machineNumber} ${item.machineName}")}")))
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                                        border = BorderStroke(1.dp, if (!savedLoc.isNullOrBlank()) TabColorDaily else AppBorder)
                                    ) { Text(if (!savedLoc.isNullOrBlank()) "📍 خريطة (محفوظ)" else "خريطة المكنة", fontSize = 10.sp, color = if (!savedLoc.isNullOrBlank()) TabColorDaily else AppText, maxLines = 1) }

                                    OutlinedButton(
                                        onClick = {
                                            if (item.machineNumber.isBlank()) {
                                                Toast.makeText(context, "اكتب رقم المكنة أولاً لحفظ موقعها", Toast.LENGTH_SHORT).show()
                                            } else {
                                                locDialogCode = item.machineNumber
                                                locDialogName = item.machineName
                                                locDialogUrl = machineLocations[item.machineNumber] ?: ""
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                                        border = BorderStroke(1.dp, Color(0xFFD6B67C))
                                    ) { Text("حفظ اللوكيشن", fontSize = 10.sp, color = Color(0xFFD6B67C), maxLines = 1) }

                                    Button(
                                        onClick = {
                                            visits = if (visits.size > 1) visits.filterIndexed { i, _ -> i != index }
                                            else listOf(MachineVisitItem(System.nanoTime().toString(), "", "", "", "", "", ""))
                                        },
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0x2E9C5664), contentColor = Color(0xFFE2A4B0)),
                                        modifier = Modifier.weight(0.75f)
                                    ) { Text("حذف", fontSize = 10.sp, maxLines = 1) }
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp)).background(AppSurfaceDark).border(1.dp, AppBorder, RoundedCornerShape(11.dp)).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatBox("الزيارات", "$totalVisits", Modifier.weight(1f))
                    StatBox("المأمورية", DomainLogic.formatDuration(missionMins), Modifier.weight(1f))
                    StatBox("العمل", DomainLogic.formatDuration(workMins), Modifier.weight(1f))
                    StatBox("فراغ", DomainLogic.formatDuration(gapMins), Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    ExportActionBtn("Pdf", BtnPdfColor, Modifier.weight(1f)) { ExportManager.exportDailyReportPdf(context, buildReportEntity()) }
                    ExportActionBtn("Whatsapp", BtnWaColor, Modifier.weight(1f)) { ExportManager.shareText(context, "ملخص واتساب", ExportManager.buildWhatsappText(buildReportEntity())) }
                    ExportActionBtn("Shift", BtnShiftColor, Modifier.weight(1f)) { ExportManager.shareText(context, "تسليم شيفت", ExportManager.buildShiftHandoverText(buildReportEntity())) }
                    ExportActionBtn("Excel", BtnExcelColor, Modifier.weight(1f)) { ExportManager.exportReportsCsv(context, listOf(buildReportEntity()), "report-$date.csv") }
                }
            }
        }
        item {
            SectionCard(title = "السجل والبحث", accentColor = TabColorDaily, trailing = {
                MiniActionButton("ملف مكنة شامل", highlight = true) { showMachineDialog = true }
            }) {
                DarkTextField(value = searchQuery, onValueChange = { searchQuery = it }, label = "بحث في التقارير (مكنة، عطل، تاريخ...)", modifier = Modifier.fillMaxWidth())
            }
        }
        val filteredReports = allReports.filter {
            searchQuery.isBlank() || it.date.contains(searchQuery, true) || it.teamLeader.contains(searchQuery, true) || it.vehicleNumber.contains(searchQuery, true) || it.visitsJson.contains(searchQuery, true)
        }
        items(filteredReports, key = { it.id }) { rep ->
            val vCount = DomainLogic.parseVisits(rep.visitsJson).size
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(AppSurfaceDark).border(1.dp, AppBorder, RoundedCornerShape(12.dp)).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("${rep.date} - ${rep.dayName}", fontWeight = FontWeight.Bold, color = AppText, fontSize = 13.sp)
                    Text("${rep.teamLeader.ifBlank { "-" }} | ${rep.vehicleNumber.ifBlank { "-" }} | زيارات: $vCount", color = AppSubtle, fontSize = 11.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MiniActionButton("فتح", highlight = true) {
                        reportId = rep.id; date = rep.date; teamLeader = rep.teamLeader; technician = rep.technician
                        secondTechnician = rep.secondTechnician; guard = rep.guard; driverName = rep.driverName
                        vehicleNumber = rep.vehicleNumber; departureTime = rep.departureTime; returnTime = rep.returnTime; signatureBase64 = rep.signatureBase64
                        val parsed = DomainLogic.parseVisits(rep.visitsJson)
                        visits = parsed.ifEmpty { listOf(MachineVisitItem(System.nanoTime().toString(), "", "", "", "", "", "")) }
                        expandedVisitId = visits.lastOrNull()?.id ?: ""
                    }
                    MiniActionButton("حذف", isDanger = true) { scope.launch { dao.deleteReport(rep) } }
                }
            }
        }
    }
    if (showSigDialog) {
        SignaturePadDialog(onDismiss = { showSigDialog = false }, onConfirmBase64 = { b64 -> signatureBase64 = b64; showSigDialog = false; Toast.makeText(context, "تم اعتماد التوقيع", Toast.LENGTH_SHORT).show() })
    }
    if (showMachineDialog) {
        UnifiedMachineDialog(db = db, onDismiss = { showMachineDialog = false })
    }
    if (locDialogCode != null) {
        AlertDialog(
            onDismissRequest = { locDialogCode = null }, containerColor = AppSurface,
            title = { Text("حفظ لوكيشن مكنة #$locDialogCode", color = AppText, fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (locDialogName.isNotBlank()) Text(locDialogName, color = TabColorDaily, fontSize = 12.sp)
                    DarkTextField(value = locDialogUrl, onValueChange = { locDialogUrl = it }, label = "الصق رابط جوجل مابس أو الإحداثيات...", modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val code = locDialogCode ?: return@TextButton
                    val obj = try { JSONObject(settings.machineLocationsJson) } catch (_: Exception) { JSONObject() }
                    if (locDialogUrl.trim().isBlank()) obj.remove(code) else obj.put(code, locDialogUrl.trim())
                    scope.launch {
                        settingsStore.saveSettings(settings.copy(machineLocationsJson = obj.toString()))
                        Toast.makeText(context, "تم حفظ لوكيشن المكنة #$code", Toast.LENGTH_SHORT).show()
                    }
                    locDialogCode = null
                }) { Text("حفظ", color = TabColorDaily) }
            },
            dismissButton = { TextButton(onClick = { locDialogCode = null }) { Text("إلغاء", color = AppSubtle) } }
        )
    }
}
@Composable
fun SectionCard(title: String, accentColor: Color, trailing: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = AppSurface), border = BorderStroke(1.dp, AppBorder), shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.width(3.dp).height(16.dp).background(accentColor))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(title, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = AppText)
                }
                trailing?.invoke()
            }
            content()
        }
    }
}

@Composable
fun DarkTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    readOnly: Boolean = false,
    trailingIcon: (@Composable () -> Unit)? = null
) {
    OutlinedTextField(
        value = value, onValueChange = onValueChange, label = { Text(label, fontSize = 11.sp) }, readOnly = readOnly, singleLine = true, shape = RoundedCornerShape(11.dp),
        trailingIcon = trailingIcon,
        colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = AppSurface2, unfocusedContainerColor = AppSurface2, focusedTextColor = AppText, unfocusedTextColor = AppText, focusedBorderColor = MaterialTheme.colorScheme.primary, unfocusedBorderColor = AppBorder),
        modifier = modifier
    )
}

@Composable
fun TimeWithNowField(value: String, onValueChange: (String) -> Unit, label: String, onNow: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current

    fun openClockPicker() {
        val cal = Calendar.getInstance()
        val parts = value.split(":")
        val initHour = parts.getOrNull(0)?.toIntOrNull() ?: cal.get(Calendar.HOUR_OF_DAY)
        val initMin = parts.getOrNull(1)?.toIntOrNull() ?: cal.get(Calendar.MINUTE)
        TimePickerDialog(
            context,
            { _, h, m -> onValueChange("%02d:%02d".format(h, m)) },
            initHour,
            initMin,
            false
        ).show()
    }

    Box(modifier = modifier) {
        DarkTextField(
            value = value,
            onValueChange = {},
            label = label,
            readOnly = true,
            trailingIcon = {
                TextButton(onClick = onNow, contentPadding = PaddingValues(0.dp), modifier = Modifier.width(38.dp)) {
                    Text("الآن", color = Color(0xFFD6B67C), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            },
            modifier = Modifier.fillMaxWidth()
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .padding(end = 44.dp)
                .clickable { openClockPicker() }
        )
    }
}

@Composable
fun StatBox(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier.clip(RoundedCornerShape(8.dp)).background(AppSurface2).border(1.dp, AppBorder, RoundedCornerShape(8.dp)).padding(vertical = 6.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 10.sp, color = AppSubtle)
        Text(value, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = TabColorDaily)
    }
}

@Composable
fun ExportActionBtn(label: String, bgColor: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(onClick = onClick, colors = ButtonDefaults.buttonColors(containerColor = bgColor, contentColor = Color(0xFF15161E)), shape = RoundedCornerShape(11.dp), contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp), modifier = modifier.height(38.dp)) {
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
fun MiniActionButton(label: String, highlight: Boolean = false, isDanger: Boolean = false, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val bg = when { isDanger -> Color(0x2E9C5664); highlight -> MaterialTheme.colorScheme.primary; else -> AppSurfaceDark }
    val fg = when { isDanger -> Color(0xFFE2A4B0); highlight -> AppOuterBg; else -> AppText }
    Box(modifier = modifier.clip(RoundedCornerShape(9.dp)).background(bg).border(1.dp, if (isDanger) TabColorPenalties else AppBorder, RoundedCornerShape(9.dp)).clickable { onClick() }.padding(horizontal = 8.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
        Text(label, color = fg, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
fun WarningBanner(text: String, isDanger: Boolean = false) {
    Box(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(8.dp)).background(if (isDanger) Color(0x299C5664) else Color(0x249A7B47)).border(1.dp, if (isDanger) TabColorPenalties else WarnColor, RoundedCornerShape(8.dp)).padding(8.dp)) {
        Text(text, color = if (isDanger) Color(0xFFE2A4B0) else Color(0xFFD6B67C), fontSize = 11.sp)
    }
}
@Composable
fun EngineersSection(db: AppDatabase) {
    val scope = rememberCoroutineScope(); val dao = db.appDao(); val list by dao.getAllEngineerVisits().collectAsState(initial = emptyList())
    var editId by remember { mutableLongStateOf(0L) }; var date by remember { mutableStateOf(DomainLogic.todayIso()) }; var name by remember { mutableStateOf("") }
    var role by remember { mutableStateOf("") }; var machine by remember { mutableStateOf("") }; var fromTime by remember { mutableStateOf("") }; var toTime by remember { mutableStateOf("") }; var notes by remember { mutableStateOf("") }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            SectionCard(title = "زيارات المهندسين", accentColor = TabColorDaily, trailing = {
                MiniActionButton("حفظ الزيارة", highlight = true) {
                    if (name.isNotBlank()) scope.launch { dao.upsertEngineerVisit(EngineerVisitEntity(editId, date, name.trim(), role.trim(), machine.trim(), fromTime, toTime, notes.trim())); editId = 0L; name = ""; role = ""; machine = ""; fromTime = ""; toTime = ""; notes = "" }
                }
            }) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkTextField(value = date, onValueChange = { date = it }, label = "التاريخ", modifier = Modifier.weight(1f))
                    DarkTextField(value = name, onValueChange = { name = it }, label = "اسم المهندس", modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkTextField(value = role, onValueChange = { role = it }, label = "التخصص / الجهة", modifier = Modifier.weight(1f))
                    DarkTextField(value = machine, onValueChange = { machine = it }, label = "رقم المكنة", modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimeWithNowField(value = fromTime, onValueChange = { fromTime = it }, label = "الحضور", onNow = { fromTime = DomainLogic.nowTime() }, modifier = Modifier.weight(1f))
                    TimeWithNowField(value = toTime, onValueChange = { toTime = it }, label = "الانصراف", onNow = { toTime = DomainLogic.nowTime() }, modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(6.dp))
                DarkTextField(value = notes, onValueChange = { notes = it }, label = "الغرض والملاحظات", modifier = Modifier.fillMaxWidth())
            }
        }
        items(list, key = { it.id }) { item ->
            Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(AppSurfaceDark).border(1.dp, AppBorder, RoundedCornerShape(12.dp)).padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("${item.date} - ${item.engineerName} (${item.roleOrCompany.ifBlank { "-" }})", fontWeight = FontWeight.Bold, color = AppText, fontSize = 13.sp)
                    Text("${item.timeFrom} - ${item.timeTo} | مكنة: ${item.machineNumber.ifBlank { "-" }} | ${item.notes}", color = AppSubtle, fontSize = 11.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    MiniActionButton("تعديل") { editId = item.id; date = item.date; name = item.engineerName; role = item.roleOrCompany; machine = item.machineNumber; fromTime = item.timeFrom; toTime = item.timeTo; notes = item.notes }
                    MiniActionButton("حذف", isDanger = true) { scope.launch { dao.deleteEngineerVisit(item) } }
                }
            }
        }
    }
}

@Composable
fun LeavesSection(db: AppDatabase, settings: UserSettings) {
    val scope = rememberCoroutineScope(); val dao = db.appDao(); val list by dao.getAllLeaves().collectAsState(initial = emptyList())
    var editId by remember { mutableLongStateOf(0L) }; var type by remember { mutableStateOf("سنوية") }; var date by remember { mutableStateOf(DomainLogic.todayIso()) }
    var days by remember { mutableStateOf("1") }; var fromTime by remember { mutableStateOf("") }; var toTime by remember { mutableStateOf("") }; var reason by remember { mutableStateOf("") }
    val yearPrefix = DomainLogic.todayIso().take(4)
    val remAnnual = maxOf(0.0, settings.annualQuota - list.filter { it.date.startsWith(yearPrefix) && it.type == "سنوية" }.sumOf { it.daysCount })
    val remCasual = maxOf(0.0, settings.casualQuota - list.filter { it.date.startsWith(yearPrefix) && it.type == "عارضة" }.sumOf { it.daysCount })
    val permsCount = list.count { it.date.startsWith(yearPrefix) && it.type == "إذن" }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            SectionCard(title = "إجازاتي والأذونات", accentColor = TabColorDaily, trailing = {
                MiniActionButton("حفظ", highlight = true) {
                    scope.launch {
                        dao.upsertLeave(LeaveEntity(editId, type, date, days.toDoubleOrNull() ?: 1.0, "معتمد", fromTime, toTime, reason.trim()))
                        if (type != "إذن") dao.upsertShiftDay(ShiftDayEntity(date, "Leave", "#9ece6a", true))
                        editId = 0L; reason = ""
                    }
                }
            }) {
                Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(AppSurfaceDark).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatBox("سنوية متبقي", "$remAnnual", Modifier.weight(1f))
                    StatBox("عارضة متبقي", "$remCasual", Modifier.weight(1f))
                    StatBox("أذونات السنة", "$permsCount", Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("سنوية", "عارضة", "إذن").forEach { opt ->
                        val active = type == opt
                        Box(modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(if (active) TabColorDaily else AppSurface2).clickable { type = opt }.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                            Text(opt, color = if (active) AppOuterBg else AppText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkTextField(value = date, onValueChange = { date = it }, label = "التاريخ", modifier = Modifier.weight(1f))
                    DarkTextField(value = days, onValueChange = { days = it }, label = "عدد الأيام", modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkTextField(value = fromTime, onValueChange = { fromTime = it }, label = "من الساعة", modifier = Modifier.weight(1f))
                    DarkTextField(value = toTime, onValueChange = { toTime = it }, label = "إلى الساعة", modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(6.dp))
                DarkTextField(value = reason, onValueChange = { reason = it }, label = "السبب / ملاحظات", modifier = Modifier.fillMaxWidth())
            }
        }
        items(list, key = { it.id }) { item ->
            Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(AppSurfaceDark).border(1.dp, AppBorder, RoundedCornerShape(12.dp)).padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("${item.date} - ${item.type} (${item.status})", fontWeight = FontWeight.Bold, color = AppText, fontSize = 13.sp)
                    Text("${if (item.type == "إذن") "${item.timeFrom} - ${item.timeTo}" else "${item.daysCount} يوم"} | ${item.reason.ifBlank { "-" }}", color = AppSubtle, fontSize = 11.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    MiniActionButton("تعديل") { editId = item.id; type = item.type; date = item.date; days = item.daysCount.toString(); fromTime = item.timeFrom; toTime = item.timeTo; reason = item.reason }
                    MiniActionButton("حذف", isDanger = true) { scope.launch { dao.deleteLeave(item) } }
                }
            }
        }
    }
}
@Composable
fun IncidentsSection(db: AppDatabase) {
    val scope = rememberCoroutineScope(); val dao = db.appDao(); val list by dao.getAllIncidents().collectAsState(initial = emptyList())
    var editId by remember { mutableLongStateOf(0L) }; var date by remember { mutableStateOf(DomainLogic.todayIso()) }; var time by remember { mutableStateOf(DomainLogic.nowTime()) }
    var severity by remember { mutableStateOf("عادية") }; var place by remember { mutableStateOf("") }; var desc by remember { mutableStateOf("") }; var action by remember { mutableStateOf("") }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            SectionCard(title = "الشكاوى والأحداث", accentColor = TabColorDaily, trailing = {
                MiniActionButton("حفظ الحدث", highlight = true) {
                    if (desc.isNotBlank()) scope.launch { dao.upsertIncident(IncidentEntity(editId, date, time, "حدث غير معتاد", severity, place.trim(), desc.trim(), action.trim())); editId = 0L; place = ""; desc = ""; action = "" }
                }
            }) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkTextField(value = date, onValueChange = { date = it }, label = "التاريخ", modifier = Modifier.weight(1f))
                    TimeWithNowField(value = time, onValueChange = { time = it }, label = "الوقت", onNow = { time = DomainLogic.nowTime() }, modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("عادية", "متوسطة", "عاجلة").forEach { sev ->
                        val active = severity == sev
                        Box(modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(if (active) TabColorDaily else AppSurface2).clickable { severity = sev }.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                            Text(sev, color = if (active) AppOuterBg else AppText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                DarkTextField(value = place, onValueChange = { place = it }, label = "رقم المكنة / المكان", modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(6.dp))
                DarkTextField(value = desc, onValueChange = { desc = it }, label = "الوصف", modifier = Modifier.fillMaxWidth())
                Spacer(modifier = Modifier.height(6.dp))
                DarkTextField(value = action, onValueChange = { action = it }, label = "الإجراء المتخذ", modifier = Modifier.fillMaxWidth())
            }
        }
        items(list, key = { it.id }) { item ->
            Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(AppSurfaceDark).border(1.dp, AppBorder, RoundedCornerShape(12.dp)).padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("${item.date} ${item.time} - ${item.kind} (${item.severity})", fontWeight = FontWeight.Bold, color = AppText, fontSize = 13.sp)
                    Text("${item.placeOrMachine.ifBlank { "-" }} | ${item.description} | ${item.actionTaken}", color = AppSubtle, fontSize = 11.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    MiniActionButton("تعديل") { editId = item.id; date = item.date; time = item.time; severity = item.severity; place = item.placeOrMachine; desc = item.description; action = item.actionTaken }
                    MiniActionButton("حذف", isDanger = true) { scope.launch { dao.deleteIncident(item) } }
                }
            }
        }
    }
}
