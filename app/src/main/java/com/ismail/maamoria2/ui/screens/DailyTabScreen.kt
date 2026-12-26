package com.ismail.maamoria2.ui.screens

import android.app.TimePickerDialog
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.ismail.maamoria2.data.*
import com.ismail.maamoria2.domain.DomainLogic
import com.ismail.maamoria2.domain.ExportManager
import com.ismail.maamoria2.ui.theme.*
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
private object DailyReportDraft {
    var initialized = false
    var reportId = 0L
    var date = ""
    var lineName = ""
    var teamLeader = ""
    var technician = ""
    var secondTechnician = ""
    var guard = ""
    var driverName = ""
    var vehicleNumber = ""
    var departureTime = ""
    var returnTime = ""
    var signatureBase64 = ""
    var visits: List<MachineVisitItem> = emptyList()
    var expandedVisitId = ""
}

private fun playUiFeedbackSound(context: android.content.Context, settings: UserSettings) {
    if (!settings.uiSoundsEnabled) return
    try {
        val am = context.getSystemService(android.content.Context.AUDIO_SERVICE) as? AudioManager
        if (settings.respectSilentMode && am?.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 75)
        tg.startTone(ToneGenerator.TONE_PROP_ACK, 140)
    } catch (_: Exception) { }
}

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

    if (!DailyReportDraft.initialized) {
        DailyReportDraft.initialized = true
        DailyReportDraft.date = DomainLogic.todayIso()
        DailyReportDraft.teamLeader = if (settings.ownerRole == "teamLeader") settings.ownerName else ""
        DailyReportDraft.technician = if (settings.ownerRole == "technician") settings.ownerName else ""
        DailyReportDraft.secondTechnician = if (settings.ownerRole == "secondTechnician") settings.ownerName else ""
        DailyReportDraft.guard = if (settings.ownerRole == "guard") settings.ownerName else ""
        DailyReportDraft.driverName = if (settings.ownerRole == "driverName") settings.ownerName else ""
        val first = MachineVisitItem(System.nanoTime().toString(), "", "", "", "", "", "")
        DailyReportDraft.visits = listOf(first)
        DailyReportDraft.expandedVisitId = first.id
    }
    val machinesDict = remember(settings.machinesDictJson) {
        val map = mutableMapOf<String, String>()
        try {
            val obj = JSONObject(settings.machinesDictJson)
            obj.keys().forEach { k -> map[k] = obj.optString(k) }
        } catch (_: Exception) { }
        map.toSortedMap(compareBy({ it.toIntOrNull() ?: Int.MAX_VALUE }, { it }))
    }
    val linesList = remember(settings.linesDictJson) {
        DomainLogic.parseLinesMap(settings.linesDictJson).keys.toList()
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
    val crewNamesHistory = remember(allReports, settings.ownerName) {
        val names = linkedSetOf<String>()
        if (settings.ownerName.isNotBlank()) names.add(settings.ownerName.trim())
        allReports.forEach { r ->
            listOf(r.teamLeader, r.technician, r.secondTechnician, r.driverName, r.guard)
                .map { it.trim() }.filter { it.isNotBlank() }.forEach { names.add(it) }
        }
        names.toList()
    }
    val vehiclesHistory = remember(allReports) {
        allReports.map { it.vehicleNumber.trim() }.filter { it.isNotBlank() }.distinct()
    }
    var reportId by remember { mutableLongStateOf(DailyReportDraft.reportId) }
    var date by remember { mutableStateOf(DailyReportDraft.date) }
    var lineName by remember { mutableStateOf(DailyReportDraft.lineName) }
    var teamLeader by remember { mutableStateOf(DailyReportDraft.teamLeader) }
    var technician by remember { mutableStateOf(DailyReportDraft.technician) }
    var secondTechnician by remember { mutableStateOf(DailyReportDraft.secondTechnician) }
    var guard by remember { mutableStateOf(DailyReportDraft.guard) }
    var driverName by remember { mutableStateOf(DailyReportDraft.driverName) }
    var vehicleNumber by remember { mutableStateOf(DailyReportDraft.vehicleNumber) }
    var departureTime by remember { mutableStateOf(DailyReportDraft.departureTime) }
    var returnTime by remember { mutableStateOf(DailyReportDraft.returnTime) }
    var signatureBase64 by remember { mutableStateOf(DailyReportDraft.signatureBase64) }
    var visits by remember { mutableStateOf(DailyReportDraft.visits) }
    var expandedVisitId by remember { mutableStateOf(DailyReportDraft.expandedVisitId) }

    LaunchedEffect(reportId, date, lineName, teamLeader, technician, secondTechnician, guard, driverName, vehicleNumber, departureTime, returnTime, signatureBase64, visits, expandedVisitId) {
        DailyReportDraft.reportId = reportId
        DailyReportDraft.date = date
        DailyReportDraft.lineName = lineName
        DailyReportDraft.teamLeader = teamLeader
        DailyReportDraft.technician = technician
        DailyReportDraft.secondTechnician = secondTechnician
        DailyReportDraft.guard = guard
        DailyReportDraft.driverName = driverName
        DailyReportDraft.vehicleNumber = vehicleNumber
        DailyReportDraft.departureTime = departureTime
        DailyReportDraft.returnTime = returnTime
        DailyReportDraft.signatureBase64 = signatureBase64
        DailyReportDraft.visits = visits
        DailyReportDraft.expandedVisitId = expandedVisitId
    }
    var showExtraDetails by remember { mutableStateOf(false) }
    var showSigDialog by remember { mutableStateOf(false) }
    var showMachineDialog by remember { mutableStateOf(false) }
    var showSmartImportDialog by remember { mutableStateOf(false) }
    var smartImportRawText by remember { mutableStateOf("") }
    var ocrBusy by remember { mutableStateOf(false) }
    var locDialogCode by remember { mutableStateOf<String?>(null) }
    var locDialogName by remember { mutableStateOf("") }
    var locDialogUrl by remember { mutableStateOf("") }
    var repeatAlertMsg by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }

       val ocrLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
        if (uri != null) {
            ocrBusy = true
            try {
                val image = InputImage.fromFilePath(context, uri)
                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                recognizer.process(image)
                    .addOnSuccessListener { result ->
                        val allLines = result.textBlocks.flatMap { it.lines }
                        val sorted = allLines.sortedWith(compareBy({ it.boundingBox?.centerY() ?: 0 }, { it.boundingBox?.left ?: 0 }))
                        val rows = mutableListOf<MutableList<com.google.mlkit.vision.text.Text.Line>>()
                        sorted.forEach { line ->
                            val cy = line.boundingBox?.centerY() ?: 0
                            val h = (line.boundingBox?.height() ?: 24).coerceAtLeast(16)
                            val targetRow = rows.lastOrNull { row ->
                                val rowY = row.first().boundingBox?.centerY() ?: 0
                                kotlin.math.abs(cy - rowY) <= (h * 0.75).toInt()
                            }
                            if (targetRow != null) targetRow.add(line) else rows.add(mutableListOf(line))
                        }
                        val reconstructedText = rows.joinToString("\n") { row ->
                            row.sortedBy { it.boundingBox?.left ?: 0 }.joinToString(" ") { it.text }
                        }
                        smartImportRawText = reconstructedText.ifBlank { result.text }
                        ocrBusy = false
                        if (smartImportRawText.isBlank()) Toast.makeText(context, "لم يتم العثور على نصوص واضحة في الصورة", Toast.LENGTH_SHORT).show()
                    }
                    .addOnFailureListener {
                        ocrBusy = false
                        Toast.makeText(context, "تعذر قراءة الصورة", Toast.LENGTH_SHORT).show()
                    }
            } catch (_: Exception) {
                ocrBusy = false
                Toast.makeText(context, "خطأ في فتح الصورة", Toast.LENGTH_SHORT).show()
            }
        }
    }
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
            visitsJson = DomainLogic.serializeVisits(cleanVisits),
            lineName = lineName.trim()
        )
    }

    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            SectionCard(title = "التقرير اليومي", accentColor = TabColorDaily, trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    MiniActionButton("آخر تقرير") {
                        scope.launch {
                            dao.getLastReport()?.let { last ->
                                reportId = last.id; date = last.date; lineName = last.lineName; teamLeader = last.teamLeader; technician = last.technician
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
                        reportId = 0L; date = DomainLogic.todayIso(); lineName = ""
                        teamLeader = if (settings.ownerRole == "teamLeader") settings.ownerName else ""
                        technician = if (settings.ownerRole == "technician") settings.ownerName else ""
                        secondTechnician = ""; guard = ""; driverName = ""; vehicleNumber = ""
                        departureTime = ""; returnTime = ""; signatureBase64 = ""
                        val fresh = MachineVisitItem(System.nanoTime().toString(), "", "", "", "", "", "")
                        visits = listOf(fresh); expandedVisitId = fresh.id; repeatAlertMsg = null
                        Toast.makeText(context, "تم فتح تقرير جديد", Toast.LENGTH_SHORT).show()
                    }
                    Button(
                        onClick = {
                            scope.launch {
                                val savedId = dao.upsertReport(buildReportEntity())
                                if (reportId == 0L) reportId = savedId
                                playUiFeedbackSound(context, settings)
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
                AutocompleteTextField(value = lineName, onValueChange = { lineName = it }, label = "الخط (يُملأ تلقائياً أو اختره)", suggestions = linesList, modifier = Modifier.fillMaxWidth())
                if (linesList.isNotEmpty()) {
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        linesList.forEach { ln ->
                            MiniActionButton(ln, highlight = lineName == ln) { lineName = ln }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AutocompleteTextField(value = teamLeader, onValueChange = { teamLeader = it }, label = "قائد الطقم", suggestions = crewNamesHistory, modifier = Modifier.weight(1f))
                    AutocompleteTextField(value = technician, onValueChange = { technician = it }, label = "الفنى", suggestions = crewNamesHistory, modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AutocompleteTextField(value = driverName, onValueChange = { driverName = it }, label = "السائق", suggestions = crewNamesHistory, modifier = Modifier.weight(1f))
                    AutocompleteTextField(value = vehicleNumber, onValueChange = { vehicleNumber = it }, label = "رقم السيارة", suggestions = vehiclesHistory, modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                dao.getLastReport()?.let { last ->
                                    teamLeader = last.teamLeader; technician = last.technician; secondTechnician = last.secondTechnician
                                    guard = last.guard; driverName = last.driverName; vehicleNumber = last.vehicleNumber
                                    if (lineName.isBlank()) lineName = last.lineName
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
                        AutocompleteTextField(value = secondTechnician, onValueChange = { secondTechnician = it }, label = "فنى ثانى", suggestions = crewNamesHistory, modifier = Modifier.weight(1f))
                        AutocompleteTextField(value = guard, onValueChange = { guard = it }, label = "حرس", suggestions = crewNamesHistory, modifier = Modifier.weight(1f))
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
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    OutlinedButton(
                        onClick = { smartImportRawText = ""; showSmartImportDialog = true },
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(1.dp, TabColorDaily)
                    ) { Text("📷 استيراد (صورة / نص)", fontSize = 11.sp, color = TabColorDaily, fontWeight = FontWeight.Bold, maxLines = 1) }

                     OutlinedButton(
                        onClick = {
                            val routeUri = DomainLogic.buildDailyRouteMapUri(visits, machineLocations)
                            if (routeUri == null) {
                                Toast.makeText(context, "أضف ماكينات في التقرير أولاً لعرض خط السير", Toast.LENGTH_SHORT).show()
                            } else {
                                val mapIntent = Intent(Intent.ACTION_VIEW, routeUri).apply {
                                    component = android.content.ComponentName(
                                        "com.google.android.apps.maps",
                                        "com.google.android.maps.MapsActivity"
                                    )
                                }
                                try {
                                    context.startActivity(mapIntent)
                                } catch (_: Exception) {
                                    val fallback = Intent(Intent.ACTION_VIEW, routeUri).apply {
                                        setPackage("com.google.android.apps.maps")
                                    }
                                    try {
                                        context.startActivity(fallback)
                                    } catch (_: Exception) {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, routeUri))
                                    }
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                        border = BorderStroke(1.dp, Color(0xFFD6B67C))
                    ) { Text("🗺️ خط السير اليومي", fontSize = 11.sp, color = Color(0xFFD6B67C), fontWeight = FontWeight.Bold, maxLines = 1) }                }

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
                                var showMachinesPicker by remember { mutableStateOf(false) }
                                var showFaultsPicker by remember { mutableStateOf(false) }

                                Spacer(modifier = Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    DarkTextField(
                                        value = item.machineNumber,
                                        onValueChange = { raw ->
                                            val code = DomainLogic.normalizeCode(raw)
                                            val autoName = machinesDict[code] ?: item.machineName
                                            visits = visits.toMutableList().also { it[index] = item.copy(machineNumber = code, machineName = autoName) }
                                            if (lineName.isBlank()) {
                                                val foundLine = DomainLogic.findLineForMachine(code, settings.linesDictJson)
                                                if (foundLine.isNotBlank()) lineName = foundLine
                                            }
                                            if (settings.repeatMachineAlert) {
                                                repeatAlertMsg = DomainLogic.checkRepeatMachine30Days(code, allReports, settings.repeatThreshold)
                                                if (repeatAlertMsg != null) DomainLogic.playAlertSound(settings)
                                            }
                                        },
                                        label = "رقم المكنة", modifier = Modifier.weight(0.8f)
                                    )
                                    DarkTextField(
                                        value = item.machineName,
                                        onValueChange = { nm -> visits = visits.toMutableList().also { it[index] = item.copy(machineName = nm) } },
                                        label = "اسم المكنة",
                                        trailingIcon = {
                                            Box(
                                                modifier = Modifier.padding(end = 4.dp).clip(RoundedCornerShape(7.dp)).background(TabColorDaily.copy(alpha = 0.18f))
                                                    .clickable { showMachinesPicker = true }.padding(horizontal = 8.dp, vertical = 6.dp),
                                                contentAlignment = Alignment.Center
                                            ) { Text("▼", color = TabColorDaily, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                                        },
                                        modifier = Modifier.weight(1.2f)
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                DarkTextField(
                                    value = item.visitType,
                                    onValueChange = { vt -> visits = visits.toMutableList().also { it[index] = item.copy(visitType = vt) } },
                                    label = "الزيارة / العطل",
                                    trailingIcon = {
                                        Box(
                                            modifier = Modifier.padding(end = 4.dp).clip(RoundedCornerShape(7.dp)).background(Color(0x2ED6B67C))
                                                .clickable { showFaultsPicker = true }.padding(horizontal = 8.dp, vertical = 6.dp),
                                            contentAlignment = Alignment.Center
                                        ) { Text("▼", color = Color(0xFFD6B67C), fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                if (showMachinesPicker) {
                                    SmartDictionaryPickerDialog(
                                        title = "اختر الماكينة من القاموس",
                                        accent = TabColorDaily,
                                        items = machinesDict.map { (c, n) -> c to n },
                                        onDismiss = { showMachinesPicker = false },
                                        onSelect = { code, name ->
                                            visits = visits.toMutableList().also { it[index] = item.copy(machineNumber = code, machineName = name) }
                                            if (lineName.isBlank()) {
                                                val foundLine = DomainLogic.findLineForMachine(code, settings.linesDictJson)
                                                if (foundLine.isNotBlank()) lineName = foundLine
                                            }
                                            showMachinesPicker = false
                                            if (settings.repeatMachineAlert) {
                                                repeatAlertMsg = DomainLogic.checkRepeatMachine30Days(code, allReports, settings.repeatThreshold)
                                                if (repeatAlertMsg != null) DomainLogic.playAlertSound(settings)
                                            }
                                        }
                                    )
                                }
                                if (showFaultsPicker) {
                                    SmartDictionaryPickerDialog(
                                        title = "اختر العطل / الزيارة",
                                        accent = Color(0xFFD6B67C),
                                        items = faultsDict.map { "" to it },
                                        onDismiss = { showFaultsPicker = false },
                                        onSelect = { _, fault ->
                                            val newVal = if (item.visitType.isBlank()) fault else "${item.visitType.trim()} + $fault"
                                            visits = visits.toMutableList().also { it[index] = item.copy(visitType = newVal) }
                                            showFaultsPicker = false
                                        }
                                    )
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
                    ExportActionBtn("Excel", BtnExcelColor, Modifier.weight(1f)) { ExportManager.exportReportsCsv(context, listOf(buildReportEntity()), "report-$date.xls") }
                }
            }
        }
        item {
            SectionCard(title = "السجل والبحث", accentColor = TabColorDaily, trailing = {
                MiniActionButton("ملف مكنة شامل", highlight = true) { showMachineDialog = true }
            }) {
                DarkTextField(value = searchQuery, onValueChange = { searchQuery = it }, label = "بحث في التقارير (مكنة، خط، عطل، تاريخ...)", modifier = Modifier.fillMaxWidth())
            }
        }
        val filteredReports = allReports.filter {
            searchQuery.isBlank() || it.date.contains(searchQuery, true) || it.lineName.contains(searchQuery, true) || it.teamLeader.contains(searchQuery, true) || it.vehicleNumber.contains(searchQuery, true) || it.visitsJson.contains(searchQuery, true)
        }
        items(filteredReports, key = { it.id }) { rep ->
            val vCount = DomainLogic.parseVisits(rep.visitsJson).size
            val lineTag = if (rep.lineName.isNotBlank()) " [${rep.lineName}]" else ""
            Row(
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(AppSurfaceDark).border(1.dp, AppBorder, RoundedCornerShape(12.dp)).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("${rep.date} - ${rep.dayName}$lineTag", fontWeight = FontWeight.Bold, color = AppText, fontSize = 13.sp)
                    Text("${rep.teamLeader.ifBlank { "-" }} | ${rep.vehicleNumber.ifBlank { "-" }} | زيارات: $vCount", color = AppSubtle, fontSize = 11.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MiniActionButton("فتح", highlight = true) {
                        reportId = rep.id; date = rep.date; lineName = rep.lineName; teamLeader = rep.teamLeader; technician = rep.technician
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
    if (showSmartImportDialog) {
        val previewRes = remember(smartImportRawText, machinesDict, settings.linesDictJson, faultsDict) {
            if (smartImportRawText.isBlank()) null
            else DomainLogic.parseSmartImportText(smartImportRawText, machinesDict, settings.linesDictJson, faultsDict, crewNamesHistory, vehiclesHistory)
        }
        AlertDialog(
            onDismissRequest = { showSmartImportDialog = false }, containerColor = AppSurface,
            title = { Text("القارئ الذكي (ماكينات + أعطال)", color = AppText, fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("يستخرج الماكينات والأعطال المسجلة في القاموس فقط ويتجاهل أي أرقام أو نصوص أخرى.", color = AppSubtle, fontSize = 11.sp)
                    OutlinedButton(
                        onClick = { ocrLauncher.launch("image/*") },
                        border = BorderStroke(1.dp, TabColorDaily),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (ocrBusy) "جاري قراءة الصورة..." else "🖼️ اختيار صورة من الاستوديو (OCR)", color = TabColorDaily, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    OutlinedTextField(
                        value = smartImportRawText,
                        onValueChange = { smartImportRawText = it },
                        label = { Text("النص المستخرج أو رسالة الواتساب...", fontSize = 11.sp) },
                        modifier = Modifier.fillMaxWidth().height(110.dp),
                        shape = RoundedCornerShape(11.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = AppSurface2, unfocusedContainerColor = AppSurface2, focusedTextColor = AppText, unfocusedTextColor = AppText)
                    )
                    if (previewRes != null && previewRes.visits.isNotEmpty()) {
                        Column(
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(AppSurfaceDark).border(1.dp, AppBorder, RoundedCornerShape(9.dp)).padding(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("المعاينة (${previewRes.visits.size} ماكينة):", color = TabColorDaily, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            previewRes.visits.take(5).forEach { v ->
                                val fTxt = if (v.visitType.isNotBlank()) " ← ${v.visitType}" else ""
                                Text("• #${v.machineNumber} (${v.machineName})$fTxt", color = AppText, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val res = previewRes ?: return@TextButton
                    if (res.visits.isEmpty() && res.detectedLine.isBlank() && res.detectedCrew.isEmpty() && res.detectedVehicle.isBlank()) {
                        Toast.makeText(context, "لم يتم العثور على ماكينات مسجلة في القاموس داخل النص", Toast.LENGTH_LONG).show()
                    } else {
                        if (res.detectedLine.isNotBlank() && lineName.isBlank()) lineName = res.detectedLine
                        if (res.detectedVehicle.isNotBlank() && vehicleNumber.isBlank()) vehicleNumber = res.detectedVehicle
                        if (res.detectedCrew.isNotEmpty() && teamLeader.isBlank()) teamLeader = res.detectedCrew.first()
                        if (res.detectedCrew.size >= 2 && technician.isBlank()) technician = res.detectedCrew[1]
                        if (res.visits.isNotEmpty()) {
                            val nonEmptyCurrent = visits.filter { it.machineNumber.isNotBlank() || it.machineName.isNotBlank() || it.visitType.isNotBlank() }
                            val existingCodes = nonEmptyCurrent.map { DomainLogic.normalizeCode(it.machineNumber).lowercase() }.toSet()
                            val brandNew = res.visits.filter { DomainLogic.normalizeCode(it.machineNumber).lowercase() !in existingCodes }
                            visits = (nonEmptyCurrent + brandNew).ifEmpty { res.visits }
                            expandedVisitId = visits.lastOrNull()?.id ?: ""
                        }
                        Toast.makeText(context, "تم استيراد ${res.visits.size} ماكينة بأعطالها", Toast.LENGTH_SHORT).show()
                        showSmartImportDialog = false
                    }
                }) { Text("إضافة للتقرير", color = TabColorDaily, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showSmartImportDialog = false }) { Text("إلغاء", color = AppSubtle) } }
        )
    }
    if (showSigDialog) {
        SignaturePadDialog(
            onDismiss = { showSigDialog = false },
            onConfirmBase64 = { b64 ->
                signatureBase64 = b64; showSigDialog = false
                playUiFeedbackSound(context, settings)
                Toast.makeText(context, "تم اعتماد التوقيع", Toast.LENGTH_SHORT).show()
            }
        )
    }
    if (showMachineDialog) { UnifiedMachineDialog(db = db, onDismiss = { showMachineDialog = false }) }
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
fun SmartDictionaryPickerDialog(
    title: String,
    accent: Color,
    items: List<Pair<String, String>>,
    onDismiss: () -> Unit,
    onSelect: (String, String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(items, query) {
        if (query.isBlank()) items
        else items.filter { (code, name) -> code.contains(query, true) || name.contains(query, true) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppSurface,
        title = { Text(title, color = AppText, fontSize = 15.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DarkTextField(value = query, onValueChange = { query = it }, label = "ابحث بالرقم أو الاسم...", modifier = Modifier.fillMaxWidth())
                if (filtered.isEmpty()) {
                    Text("لا توجد عناصر مطابقة", color = AppSubtle, fontSize = 12.sp)
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(filtered) { (code, name) ->
                            Row(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                                    .background(AppSurfaceDark).border(1.dp, AppBorder, RoundedCornerShape(10.dp))
                                    .clickable { onSelect(code, name) }.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (code.isNotBlank()) {
                                    Box(
                                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(accent.copy(alpha = 0.2f))
                                            .padding(horizontal = 8.dp, vertical = 4.dp)
                                    ) {
                                        Text("#$code", color = accent, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                                    }
                                }
                                Text(name, color = AppText, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("إغلاق", color = accent) } }
    )
}
@Composable
fun AutocompleteTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    suggestions: List<String>,
    modifier: Modifier = Modifier
) {
    val matching = remember(value, suggestions) {
        if (value.isBlank()) emptyList()
        else suggestions.filter { it.contains(value.trim(), ignoreCase = true) && !it.equals(value.trim(), ignoreCase = true) }.take(4)
    }

    Column(modifier = modifier) {
        DarkTextField(value = value, onValueChange = onValueChange, label = label, modifier = Modifier.fillMaxWidth())
        if (matching.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                matching.forEach { sug ->
                    Box(
                        modifier = Modifier.clip(RoundedCornerShape(7.dp)).background(TabColorDaily.copy(alpha = 0.16f))
                            .border(1.dp, TabColorDaily.copy(alpha = 0.5f), RoundedCornerShape(7.dp))
                            .clickable { onValueChange(sug) }.padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(sug, color = TabColorDaily, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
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
