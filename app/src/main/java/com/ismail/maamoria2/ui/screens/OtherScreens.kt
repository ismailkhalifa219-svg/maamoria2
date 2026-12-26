package com.ismail.maamoria2.ui.screens

import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ismail.maamoria2.data.*
import com.ismail.maamoria2.domain.BackupManager
import com.ismail.maamoria2.domain.DomainLogic
import com.ismail.maamoria2.domain.ExportManager
import com.ismail.maamoria2.domain.NotificationScheduler
import com.ismail.maamoria2.ui.theme.*
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

@Composable
fun DocsTabScreen(db: AppDatabase) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = db.appDao()
    val allDocs by dao.getAllDocuments().collectAsState(initial = emptyList())

    var title by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(DomainLogic.todayIso()) }
    var category by remember { mutableStateOf("مستند عمل") }
    var linkTag by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var catFilter by remember { mutableStateOf("الكل") }
    val pendingPaths = remember { mutableStateListOf<String>() }
    var previewImages by remember { mutableStateOf<List<String>>(emptyList()) }
    var previewIdx by remember { mutableIntStateOf(0) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris: List<Uri> ->
        uris.forEach { uri ->
            try {
                val docsDir = File(context.filesDir, "docs").apply { mkdirs() }
                val dest = File(docsDir, "doc_${System.nanoTime()}.jpg")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val bmp = BitmapFactory.decodeStream(input)
                    FileOutputStream(dest).use { out -> bmp?.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, out) }
                }
                if (dest.exists()) pendingPaths.add(dest.absolutePath)
            } catch (_: Exception) { }
        }
    }
    LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            SectionCard(title = "المستندات والصور", accentColor = TabColorDocs) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkTextField(value = title, onValueChange = { title = it }, label = "عنوان المستند", modifier = Modifier.weight(1f))
                    DarkTextField(value = date, onValueChange = { date = it }, label = "التاريخ", modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("مستند عمل", "إجازة / إذن", "عطل / مكنة", "قرار / مخالفة").forEach { cat ->
                        val active = category == cat
                        Box(modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(if (active) TabColorDocs else AppSurface2).clickable { category = cat }.padding(vertical = 7.dp), contentAlignment = Alignment.Center) {
                            Text(cat, color = if (active) AppOuterBg else AppText, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                DarkTextField(value = linkTag, onValueChange = { linkTag = it }, label = "ربط برقم مكنة أو قرار (اختياري)", modifier = Modifier.fillMaxWidth())

                if (pendingPaths.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("الصفحات المختارة (${pendingPaths.size}):", fontSize = 11.sp, color = AppSubtle)
                    pendingPaths.forEachIndexed { idx, _ ->
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(8.dp)).background(AppSurfaceDark).padding(6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("صفحة ${idx + 1}", fontSize = 12.sp, color = AppText)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                MiniActionButton("▲") { if (idx > 0) { val t = pendingPaths[idx - 1]; pendingPaths[idx - 1] = pendingPaths[idx]; pendingPaths[idx] = t } }
                                MiniActionButton("▼") { if (idx < pendingPaths.lastIndex) { val t = pendingPaths[idx + 1]; pendingPaths[idx + 1] = pendingPaths[idx]; pendingPaths[idx] = t } }
                                MiniActionButton("إزالة", isDanger = true) { pendingPaths.removeAt(idx) }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { imagePicker.launch("image/*") }, modifier = Modifier.weight(1f), border = BorderStroke(1.dp, TabColorDocs)) { Text("+ اختيار صور", color = TabColorDocs, fontSize = 12.sp) }
                    Button(
                        onClick = {
                            if (title.isBlank()) { Toast.makeText(context, "اكتب عنوان المستند أولاً", Toast.LENGTH_SHORT).show(); return@Button }
                            scope.launch {
                                val arr = JSONArray().apply { pendingPaths.forEach { put(it) } }
                                dao.upsertDocument(DocumentEntity(0L, title.trim(), category, date, linkTag.trim(), arr.toString()))
                                title = ""; linkTag = ""; pendingPaths.clear()
                                Toast.makeText(context, "تم حفظ المستند", Toast.LENGTH_SHORT).show()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = TabColorDocs, contentColor = AppOuterBg),
                        modifier = Modifier.weight(1f)
                    ) { Text("حفظ المستند", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("الكل", "مستند عمل", "إجازة / إذن", "عطل / مكنة", "قرار / مخالفة").forEach { f -> MiniActionButton(f, highlight = catFilter == f) { catFilter = f } }
                }
                Spacer(modifier = Modifier.height(6.dp))
                DarkTextField(value = search, onValueChange = { search = it }, label = "بحث في المستندات...", modifier = Modifier.fillMaxWidth())
            }
        }
        val filteredDocs = allDocs.filter { d -> (catFilter == "الكل" || d.category == catFilter) && (search.isBlank() || d.title.contains(search, true) || d.linkTag.contains(search, true) || d.date.contains(search)) }
        items(filteredDocs, key = { it.id }) { doc ->
            val paths = remember(doc.fileUrisJson) {
                val list = mutableListOf<String>()
                try { val arr = JSONArray(doc.fileUrisJson); for (i in 0 until arr.length()) list.add(arr.getString(i)) } catch (_: Exception) { }
                list
            }
            Column(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(AppSurfaceDark).border(1.dp, AppBorder, RoundedCornerShape(12.dp)).padding(10.dp)) {
                if (paths.isNotEmpty()) {
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        paths.forEachIndexed { pageIndex, imgPath ->
                            val bmp = remember(imgPath) { BitmapFactory.decodeFile(imgPath) }
                            bmp?.let {
                                Box(modifier = Modifier.width(if (paths.size == 1) 280.dp else 140.dp).height(130.dp).clip(RoundedCornerShape(8.dp)).clickable { previewImages = paths; previewIdx = pageIndex }) {
                                    Image(bitmap = it.asImageBitmap(), contentDescription = doc.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                    if (paths.size > 1) {
                                        Box(modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xAA000000)).padding(horizontal = 6.dp, vertical = 2.dp)) {
                                            Text("${pageIndex + 1}/${paths.size}", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                }
                Text(doc.title, fontWeight = FontWeight.Bold, color = AppText, fontSize = 14.sp)
                Text("${doc.category} | ${doc.date} | ${paths.size} صورة ${if (doc.linkTag.isNotBlank()) "| ربط: ${doc.linkTag}" else ""}", color = AppSubtle, fontSize = 11.sp)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (paths.isNotEmpty()) MiniActionButton("معاينة ملء الشاشة (${paths.size})", highlight = true) { previewImages = paths; previewIdx = 0 }
                    MiniActionButton("حذف", isDanger = true) { scope.launch { dao.deleteDocument(doc) } }
                }
            }
        }
    }
    if (previewImages.isNotEmpty()) {
        FullScreenImageViewer(images = previewImages, initialPage = previewIdx, onDismiss = { previewImages = emptyList() })
    }
}

@Composable
fun FullScreenImageViewer(images: List<String>, initialPage: Int, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val pagerState = rememberPagerState(initialPage = initialPage.coerceIn(0, images.lastIndex)) { images.size }
        var currentScale by remember { mutableFloatStateOf(1f) }
        LaunchedEffect(pagerState.currentPage) { currentScale = 1f }

        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(state = pagerState, userScrollEnabled = currentScale <= 1.05f, modifier = Modifier.fillMaxSize()) { page ->
                var scale by remember(page) { mutableFloatStateOf(1f) }
                var offset by remember(page) { mutableStateOf(Offset.Zero) }
                LaunchedEffect(pagerState.currentPage) { if (pagerState.currentPage != page) { scale = 1f; offset = Offset.Zero } }

                val bmp = remember(images[page]) { BitmapFactory.decodeFile(images[page]) }
                Box(
                    modifier = Modifier.fillMaxSize()
                        .pointerInput(page) {
                            detectTapGestures(onDoubleTap = {
                                if (scale > 1f) { scale = 1f; offset = Offset.Zero; currentScale = 1f }
                                else { scale = 2.5f; currentScale = 2.5f }
                            })
                        }
                        .pointerInput(page, scale) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val newScale = (scale * zoom).coerceIn(1f, 5f)
                                scale = newScale; currentScale = newScale
                                if (newScale > 1f) offset += pan else offset = Offset.Zero
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    bmp?.let {
                        Image(
                            bitmap = it.asImageBitmap(), contentDescription = "صفحة ${page + 1}", contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y)
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter).background(Color(0x99000000)).statusBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically
            ) {
                Text("صفحة ${pagerState.currentPage + 1} من ${images.size}  (اسحب للتنقل • لمستين للزووم)", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                MiniActionButton("✕ إغلاق", isDanger = true, onClick = onDismiss)
            }
        }
    }
}
@Composable
fun PenaltiesTabScreen(db: AppDatabase) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dao = db.appDao()
    val allPenalties by dao.getAllPenalties().collectAsState(initial = emptyList())

    var editId by remember { mutableLongStateOf(0L) }
    var type by remember { mutableStateOf("جزاء") }
    var status by remember { mutableStateOf("ساري") }
    var date by remember { mutableStateOf(DomainLogic.todayIso()) }
    var time by remember { mutableStateOf(DomainLogic.nowTime()) }
    var days by remember { mutableStateOf("0") }
    var amount by remember { mutableStateOf("0") }
    var refNum by remember { mutableStateOf("") }
    var appealDate by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var filterType by remember { mutableStateOf("الكل") }

    val activePenalties = allPenalties.filter { it.status != "ملغي" }
    val yearPrefix = DomainLogic.todayIso().take(4)
    val totalDays = activePenalties.sumOf { it.days }
    val totalAmount = activePenalties.sumOf { it.amount }
    val yearAmount = activePenalties.filter { it.date.startsWith(yearPrefix) }.sumOf { it.amount }

    LazyColumn(modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
        item {
            SectionCard(title = "الجزاءات والخصومات والمخالفات", accentColor = TabColorPenalties, trailing = {
                MiniActionButton("حفظ السجل", highlight = true) {
                    scope.launch {
                        dao.upsertPenalty(PenaltyEntity(editId, type, status, date, time, days.toDoubleOrNull() ?: 0.0, amount.toDoubleOrNull() ?: 0.0, refNum.trim(), appealDate.trim(), reason.trim()))
                        editId = 0L; days = "0"; amount = "0"; refNum = ""; appealDate = ""; reason = ""
                        Toast.makeText(context, "تم حفظ السجل", Toast.LENGTH_SHORT).show()
                    }
                }
            }) {
                Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(AppSurfaceDark).padding(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatBox("الأيام", "$totalDays", Modifier.weight(1f))
                    StatBox("السنة", "$yearAmount ج.م", Modifier.weight(1f))
                    StatBox("الإجمالي", "$totalAmount ج.م", Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("جزاء", "خصم", "مخالفة").forEach { t ->
                        val active = type == t
                        Box(modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(if (active) TabColorPenalties else AppSurface2).clickable { type = t }.padding(vertical = 7.dp), contentAlignment = Alignment.Center) { Text(t, color = if (active) AppText else AppSubtle, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("ساري", "قيد التظلم", "ملغي").forEach { st ->
                        val active = status == st
                        Box(modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(if (active) TabColorPenalties else AppSurface2).clickable { status = st }.padding(vertical = 7.dp), contentAlignment = Alignment.Center) { Text(st, color = if (active) AppText else AppSubtle, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkTextField(value = date, onValueChange = { date = it }, label = "التاريخ", modifier = Modifier.weight(1f))
                    TimeWithNowField(value = time, onValueChange = { time = it }, label = "الوقت", onNow = { time = DomainLogic.nowTime() }, modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkTextField(value = days, onValueChange = { days = it }, label = "أيام", modifier = Modifier.weight(1f))
                    DarkTextField(value = amount, onValueChange = { amount = it }, label = "المبلغ (ج.م)", modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkTextField(value = refNum, onValueChange = { refNum = it }, label = "رقم القرار / المحضر", modifier = Modifier.weight(1f))
                    DarkTextField(value = appealDate, onValueChange = { appealDate = it }, label = "تاريخ التظلم", modifier = Modifier.weight(1f))
                }
                Spacer(modifier = Modifier.height(6.dp))
                DarkTextField(value = reason, onValueChange = { reason = it }, label = "السبب", modifier = Modifier.fillMaxWidth())
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                listOf("الكل", "جزاء", "خصم", "مخالفة").forEach { f -> MiniActionButton(f, highlight = filterType == f) { filterType = f } }
                Spacer(modifier = Modifier.weight(1f))
                ExportActionBtn("Excel", BtnExcelColor, Modifier.width(80.dp)) { ExportManager.exportPenaltiesCsv(context, allPenalties) }
            }
        }
        val filtered = allPenalties.filter { filterType == "الكل" || it.type == filterType }
        items(filtered, key = { it.id }) { p ->
            Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(AppSurfaceDark).border(1.dp, AppBorder, RoundedCornerShape(12.dp)).padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("${p.date} ${p.time} - ${p.type} (${p.status})", fontWeight = FontWeight.Bold, color = AppText, fontSize = 13.sp)
                    Text("${p.days} يوم | ${p.amount} ج.م | قرار: ${p.refNumber.ifBlank { "-" }} | ${p.reason}", color = AppSubtle, fontSize = 11.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    MiniActionButton("تعديل") { editId = p.id; type = p.type; status = p.status; date = p.date; time = p.time; days = p.days.toString(); amount = p.amount.toString(); refNum = p.refNumber; appealDate = p.appealDate; reason = p.reason }
                    MiniActionButton("حذف", isDanger = true) { scope.launch { dao.deletePenalty(p) } }
                }
            }
        }
    }
}
@Composable
fun SettingsTabScreen(db: AppDatabase, settings: UserSettings, settingsStore: SettingsStore, onLockNow: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var subSec by remember { mutableStateOf("profile") }

    val shiftTemplates by db.appDao().getAllShiftTemplates().collectAsState(initial = emptyList())

    var ownerName by remember(settings.ownerName) { mutableStateOf(settings.ownerName) }
    var empCode by remember(settings.empCode) { mutableStateOf(settings.empCode) }
    var empDept by remember(settings.empDept) { mutableStateOf(settings.empDept) }
    var empBranch by remember(settings.empBranch) { mutableStateOf(settings.empBranch) }
    var annualQuota by remember(settings.annualQuota) { mutableStateOf(settings.annualQuota.toString()) }
    var casualQuota by remember(settings.casualQuota) { mutableStateOf(settings.casualQuota.toString()) }
    var pinCode by remember(settings.pinCode) { mutableStateOf(settings.pinCode) }
    var alertSound by remember(settings.alertSoundEnabled) { mutableStateOf(settings.alertSoundEnabled) }
    var customRingtoneUri by remember(settings.customRingtoneUri) { mutableStateOf(settings.customRingtoneUri) }
    var uiSounds by remember(settings.uiSoundsEnabled) { mutableStateOf(settings.uiSoundsEnabled) }
    var respectSilent by remember(settings.respectSilentMode) { mutableStateOf(settings.respectSilentMode) }
    var repeatAlert by remember(settings.repeatMachineAlert) { mutableStateOf(settings.repeatMachineAlert) }
    var shaveEnabled by remember(settings.shaveEnabled) { mutableStateOf(settings.shaveEnabled) }
    var shaveTime by remember(settings.shaveTime) { mutableStateOf(settings.shaveTime) }
    var shiftReminderEnabled by remember(settings.shiftReminderEnabled) { mutableStateOf(settings.shiftReminderEnabled) }
    var shiftReminderMinutes by remember(settings.shiftReminderMinutes) { mutableIntStateOf(settings.shiftReminderMinutes) }

    val ringtoneLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            val pickedUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                res.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                res.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            customRingtoneUri = pickedUri?.toString() ?: ""
            Toast.makeText(context, if (customRingtoneUri.isNotBlank()) "تم اختيار النغمة بنجاح" else "تم التعيين للنغمة الافتراضية", Toast.LENGTH_SHORT).show()
        }
    }

    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 8.dp)) {
        Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(AppSurfaceDark).border(1.dp, AppBorder, RoundedCornerShape(14.dp)).padding(5.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("profile" to "الحساب", "alerts" to "التنبيهات", "dicts" to "القواميس", "backup" to "النسخ").forEach { (k, label) ->
                val active = subSec == k
                Box(modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (active) TabColorSettings else Color.Transparent).clickable { subSec = k }.padding(vertical = 8.dp), contentAlignment = Alignment.Center) { Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (active) AppOuterBg else AppSubtle) }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 16.dp)) {
            when (subSec) {
                "profile" -> item {
                    SectionCard(title = "الحساب والبيانات الشخصية", accentColor = TabColorSettings) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DarkTextField(value = ownerName, onValueChange = { ownerName = it }, label = "اسمك الثابت", modifier = Modifier.weight(1f))
                            DarkTextField(value = empCode, onValueChange = { empCode = it }, label = "كود الموظف", modifier = Modifier.weight(1f))
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DarkTextField(value = empDept, onValueChange = { empDept = it }, label = "القسم", modifier = Modifier.weight(1f))
                            DarkTextField(value = empBranch, onValueChange = { empBranch = it }, label = "الفرع", modifier = Modifier.weight(1f))
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DarkTextField(value = annualQuota, onValueChange = { annualQuota = it }, label = "رصيد السنوية", modifier = Modifier.weight(1f))
                            DarkTextField(value = casualQuota, onValueChange = { casualQuota = it }, label = "رصيد العارضة", modifier = Modifier.weight(1f))
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        DarkTextField(value = pinCode, onValueChange = { pinCode = it }, label = "الرقم السري (فارغ = بدون قفل)", modifier = Modifier.fillMaxWidth())
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { scope.launch { settingsStore.saveSettings(settings.copy(ownerName = ownerName.trim(), empCode = empCode.trim(), empDept = empDept.trim(), empBranch = empBranch.trim(), annualQuota = annualQuota.toIntOrNull() ?: 21, casualQuota = casualQuota.toIntOrNull() ?: 7, pinCode = pinCode.trim())); Toast.makeText(context, "تم حفظ الإعدادات", Toast.LENGTH_SHORT).show() } }, colors = ButtonDefaults.buttonColors(containerColor = TabColorSettings, contentColor = AppOuterBg), modifier = Modifier.weight(1f).height(40.dp)) { Text("حفظ الإعدادات", fontWeight = FontWeight.Bold) }
                            if (pinCode.isNotBlank()) OutlinedButton(onClick = onLockNow, border = BorderStroke(1.dp, TabColorPenalties), modifier = Modifier.height(40.dp)) { Text("قفل الآن", color = Color(0xFFE2A4B0), fontWeight = FontWeight.Bold) }
                        }
                    }
                }
                "alerts" -> item {
                    val ringtoneTitle = remember(customRingtoneUri) {
                        if (customRingtoneUri.isBlank()) "النغمة الافتراضية للجهاز"
                        else try { RingtoneManager.getRingtone(context, Uri.parse(customRingtoneUri))?.getTitle(context) ?: "نغمة مخصصة" } catch (_: Exception) { "نغمة مخصصة" }
                    }
                    SectionCard(title = "التنبيهات والإشعارات والأصوات", accentColor = TabColorSettings) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) { Text("تذكير تلقائي قبل بداية الشيفت", color = TabColorDaily, fontSize = 13.sp, fontWeight = FontWeight.Bold); Switch(checked = shiftReminderEnabled, onCheckedChange = { shiftReminderEnabled = it }) }
                        if (shiftReminderEnabled) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                                listOf(30, 60, 90).forEach { mins ->
                                    val active = shiftReminderMinutes == mins
                                    Box(
                                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(if (active) TabColorDaily else AppSurface2)
                                            .clickable { shiftReminderMinutes = mins }.padding(vertical = 7.dp),
                                        contentAlignment = Alignment.Center
                                    ) { Text("قبل $mins د", color = if (active) AppOuterBg else AppText, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                                }
                            }
                        }
                        HorizontalDivider(color = AppBorder, modifier = Modifier.padding(vertical = 4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) { Text("تنبيه حلاقة الذقن مساءً", color = AppText, fontSize = 13.sp); Switch(checked = shaveEnabled, onCheckedChange = { shaveEnabled = it }) }
                        DarkTextField(value = shaveTime, onValueChange = { shaveTime = it }, label = "موعد التنبيه (HH:mm)", modifier = Modifier.fillMaxWidth())
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) { Text("تفعيل صوت التنبيهات", color = AppText, fontSize = 13.sp); Switch(checked = alertSound, onCheckedChange = { alertSound = it }) }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) { Text("أصوات التفاعل (عند الحفظ والتوقيع)", color = AppText, fontSize = 13.sp); Switch(checked = uiSounds, onCheckedChange = { uiSounds = it }) }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) { Text("احترام وضع الصامت في الموبايل", color = AppText, fontSize = 13.sp); Switch(checked = respectSilent, onCheckedChange = { respectSilent = it }) }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) { Text("تنبيه تكرار أعطال المكن (30 يوم)", color = AppText, fontSize = 13.sp); Switch(checked = repeatAlert, onCheckedChange = { repeatAlert = it }) }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text("النغمة المختارة: $ringtoneTitle", color = TabColorDaily, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = {
                                val intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                                    putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
                                    putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "اختر نغمة التنبيه")
                                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                                    putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                    if (customRingtoneUri.isNotBlank()) putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(customRingtoneUri))
                                }
                                ringtoneLauncher.launch(intent)
                            },
                            border = BorderStroke(1.dp, TabColorDaily),
                            modifier = Modifier.fillMaxWidth().height(40.dp)
                        ) { Text("🔔 اختيار نغمة من الجهاز", color = TabColorDaily, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = {
                                    scope.launch {
                                        val updated = settings.copy(shaveEnabled = shaveEnabled, shaveTime = shaveTime, shiftReminderEnabled = shiftReminderEnabled, shiftReminderMinutes = shiftReminderMinutes, alertSoundEnabled = alertSound, customRingtoneUri = customRingtoneUri, uiSoundsEnabled = uiSounds, respectSilentMode = respectSilent, repeatMachineAlert = repeatAlert)
                                        settingsStore.saveSettings(updated)
                                        val upcoming = db.appDao().getUpcomingShifts(DomainLogic.todayIso())
                                        NotificationScheduler.scheduleShaveReminders(context, updated, upcoming, showToastMsg = !shiftReminderEnabled)
                                        NotificationScheduler.scheduleShiftStartReminders(context, updated, upcoming, shiftTemplates, showToastMsg = shiftReminderEnabled)
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = TabColorSettings, contentColor = AppOuterBg),
                                modifier = Modifier.weight(1f).height(40.dp)
                            ) { Text("حفظ التنبيهات", fontSize = 12.sp, fontWeight = FontWeight.Bold) }

                            OutlinedButton(
                                onClick = {
                                    try {
                                        val rUri = if (customRingtoneUri.isNotBlank()) Uri.parse(customRingtoneUri) else RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
                                        RingtoneManager.getRingtone(context, rUri)?.play()
                                    } catch (_: Exception) { DomainLogic.playAlertSound(settings.copy(alertSoundEnabled = true)) }
                                    NotificationScheduler.showImmediateNotification(context, 79999, "اختبار إشعارات مأمورية", "إشعارات أندرويد تعمل بنجاح الآن!")
                                },
                                border = BorderStroke(1.dp, TabColorSettings),
                                modifier = Modifier.weight(1f).height(40.dp)
                            ) { Text("اختبار التنبيه", color = TabColorSettings, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
                "dicts" -> item {
                    DictionariesAndLinesSection(settings = settings, settingsStore = settingsStore)
                }
                "backup" -> item {
                    val backupImporter = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
                        uri?.let { scope.launch { BackupManager.importFullBackup(context, it, db, settingsStore) } }
                    }
                    SectionCard(title = "النسخ الاحتياطي والاستعادة", accentColor = TabColorSettings) {
                        Text("احفظ نسخة احتياطية كاملة (التقارير، الشيفتات، المستندات، الجزاءات، والقواميس والخطوط) في ملف JSON أو استعدها في أي وقت.", color = AppSubtle, fontSize = 12.sp)
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(onClick = { scope.launch { BackupManager.exportFullBackup(context, db, settings) } }, colors = ButtonDefaults.buttonColors(containerColor = TabColorSettings, contentColor = AppOuterBg), modifier = Modifier.weight(1f).height(42.dp)) { Text("تصدير نسخة كاملة", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                            OutlinedButton(onClick = { backupImporter.launch("*/*") }, border = BorderStroke(1.dp, TabColorDaily), modifier = Modifier.weight(1f).height(42.dp)) { Text("استعادة نسخة", color = TabColorDaily, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                        }
                    }
                }
            }
        }
    }
}
@Composable
private fun DictionariesAndLinesSection(settings: UserSettings, settingsStore: SettingsStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var dictTab by remember { mutableStateOf("machines") }
    var newLineName by remember { mutableStateOf("") }
    var selectedTargetLine by remember { mutableStateOf("") }
    var mBulk by remember { mutableStateOf("") }
    var fBulk by remember { mutableStateOf("") }
    var dictSearch by remember { mutableStateOf("") }
    var editingMachineCode by remember { mutableStateOf<String?>(null) }
    var editMachineNewCode by remember { mutableStateOf("") }
    var editMachineNewName by remember { mutableStateOf("") }
    var editMachineLine by remember { mutableStateOf("") }
    var editingFaultOld by remember { mutableStateOf<String?>(null) }
    var editFaultNew by remember { mutableStateOf("") }

    val dictImporter = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? -> uri?.let { scope.launch { BackupManager.importDictsJson(context, it, settingsStore, settings) } } }

    val linesMap = remember(settings.linesDictJson) { DomainLogic.parseLinesMap(settings.linesDictJson) }
    val machinesMap = remember(settings.machinesDictJson) {
        val m = mutableMapOf<String, String>()
        try { val obj = JSONObject(settings.machinesDictJson); obj.keys().forEach { k -> m[k] = obj.optString(k) } } catch (_: Exception) { }
        m
    }
    val faultsList = remember(settings.faultsDictJson, dictSearch) {
        val list = mutableListOf<String>()
        try { val arr = JSONArray(settings.faultsDictJson); for (i in 0 until arr.length()) { val f = arr.getString(i); if (dictSearch.isBlank() || f.contains(dictSearch, true)) list.add(f) } } catch (_: Exception) { }
        list
    }

    fun saveLinesObj(map: Map<String, List<String>>): String {
        val obj = JSONObject()
        map.forEach { (ln, codes) -> obj.put(ln, JSONArray().apply { codes.distinct().forEach { put(it) } }) }
        return obj.toString()
    }

    SectionCard(title = "قواميس الماكينات والخطوط والأعطال", accentColor = TabColorSettings) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = { BackupManager.exportDictsJson(context, settings) }, modifier = Modifier.weight(1f), border = BorderStroke(1.dp, TabColorSettings)) { Text("تصدير القواميس JSON", color = TabColorSettings, fontSize = 11.sp) }
            OutlinedButton(onClick = { dictImporter.launch("*/*") }, modifier = Modifier.weight(1f), border = BorderStroke(1.dp, TabColorDaily)) { Text("استيراد القواميس JSON", color = TabColorDaily, fontSize = 11.sp) }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            listOf("machines" to "قسم الماكينات والخطوط", "faults" to "قسم الأعطال").forEach { (k, label) ->
                val active = dictTab == k
                Box(modifier = Modifier.weight(1f).clip(RoundedCornerShape(9.dp)).background(if (active) TabColorSettings else AppSurface2).clickable { dictTab = k }.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                    Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (active) AppOuterBg else AppText)
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        DarkTextField(value = dictSearch, onValueChange = { dictSearch = it }, label = "بحث سريع بالرقم أو الاسم أو الخط...", modifier = Modifier.fillMaxWidth())
        Spacer(modifier = Modifier.height(8.dp))
        if (dictTab == "machines") {
            Text("1) إدارة الخطوط (مثال: خط الإسكندرية، خط البحيرة):", color = TabColorDaily, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                DarkTextField(value = newLineName, onValueChange = { newLineName = it }, label = "اسم الخط الجديد", modifier = Modifier.weight(1f))
                MiniActionButton("+ إضافة خط", highlight = true) {
                    val clean = newLineName.trim()
                    if (clean.isNotBlank() && !linesMap.containsKey(clean)) {
                        val updated = linesMap.toMutableMap().apply { put(clean, emptyList()) }
                        scope.launch { settingsStore.saveSettings(settings.copy(linesDictJson = saveLinesObj(updated))) }
                        selectedTargetLine = clean; newLineName = ""
                        Toast.makeText(context, "تم إنشاء $clean", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            if (linesMap.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MiniActionButton("بدون خط", highlight = selectedTargetLine.isBlank()) { selectedTargetLine = "" }
                    linesMap.keys.forEach { ln -> MiniActionButton(ln, highlight = selectedTargetLine == ln) { selectedTargetLine = ln } }
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text("2) إضافة ماكينات ضمن (${selectedTargetLine.ifBlank { "بدون خط" }}):", color = AppSubtle, fontSize = 11.sp)
            DarkTextField(value = mBulk, onValueChange = { mBulk = it }, label = "1042,ماكينة صراف البنك", modifier = Modifier.fillMaxWidth())
            Spacer(modifier = Modifier.height(6.dp))
            MiniActionButton("حفظ الماكينات", highlight = true) {
                val obj = try { JSONObject(settings.machinesDictJson) } catch (_: Exception) { JSONObject() }
                val updatedLines = linesMap.mapValues { it.value.toMutableList() }.toMutableMap()
                var added = 0
                mBulk.lines().forEach { line ->
                    val parts = line.split(",", "،", "\t")
                    if (parts.size >= 2) {
                        val code = DomainLogic.normalizeCode(parts[0])
                        val nm = parts[1].trim()
                        if (code.isNotBlank() && nm.isNotBlank()) {
                            obj.put(code, nm)
                            if (selectedTargetLine.isNotBlank()) {
                                updatedLines.values.forEach { it.remove(code) }
                                updatedLines.getOrPut(selectedTargetLine) { mutableListOf() }.add(code)
                            }
                            added++
                        }
                    }
                }
                if (added > 0) {
                    scope.launch { settingsStore.saveSettings(settings.copy(machinesDictJson = obj.toString(), linesDictJson = saveLinesObj(updatedLines))) }
                    mBulk = ""; Toast.makeText(context, "تم حفظ $added ماكينة", Toast.LENGTH_SHORT).show()
                }
            }
            HorizontalDivider(color = AppBorder, modifier = Modifier.padding(vertical = 10.dp))
            val assignedCodes = linesMap.values.flatten().toSet()
            val unassignedCodes = machinesMap.keys.filter { it !in assignedCodes }
            val groups = buildList {
                linesMap.forEach { (ln, codes) -> add(ln to codes.filter { machinesMap.containsKey(it) }) }
                if (unassignedCodes.isNotEmpty()) add("ماكينات غير مصنفة بخط" to unassignedCodes)
            }
            groups.forEach { (groupTitle, codes) ->
                val filteredCodes = codes.filter { c ->
                    val nm = machinesMap[c].orEmpty()
                    dictSearch.isBlank() || c.contains(dictSearch, true) || nm.contains(dictSearch, true) || groupTitle.contains(dictSearch, true)
                }.sortedBy { it.toIntOrNull() ?: Int.MAX_VALUE }
                if (filteredCodes.isNotEmpty() || (dictSearch.isBlank() && groupTitle != "ماكينات غير مصنفة بخط")) {
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("📍 $groupTitle (${filteredCodes.size})", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = TabColorDaily)
                        if (groupTitle != "ماكينات غير مصنفة بخط") {
                            MiniActionButton("حذف الخط", isDanger = true) {
                                val updatedLines = linesMap.toMutableMap().apply { remove(groupTitle) }
                                scope.launch { settingsStore.saveSettings(settings.copy(linesDictJson = saveLinesObj(updatedLines))) }
                            }
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        filteredCodes.forEach { code ->
                            val name = machinesMap[code].orEmpty()
                            Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(AppSurfaceDark).border(1.dp, AppBorder, RoundedCornerShape(10.dp)).padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("#$code", fontWeight = FontWeight.ExtraBold, color = TabColorDaily, fontSize = 12.sp)
                                    Text(name, color = AppText, fontSize = 12.sp)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    MiniActionButton("تعديل") {
                                        editingMachineCode = code; editMachineNewCode = code; editMachineNewName = name
                                        editMachineLine = DomainLogic.findLineForMachine(code, settings.linesDictJson)
                                    }
                                    MiniActionButton("حذف", isDanger = true) {
                                        val obj = try { JSONObject(settings.machinesDictJson) } catch (_: Exception) { JSONObject() }
                                        obj.remove(code)
                                        val updatedLines = linesMap.mapValues { it.value.filter { c -> c != code } }
                                        scope.launch { settingsStore.saveSettings(settings.copy(machinesDictJson = obj.toString(), linesDictJson = saveLinesObj(updatedLines))) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Text("إضافة أعطال شائعة (عطل في كل سطر):", color = AppSubtle, fontSize = 11.sp)
            DarkTextField(value = fBulk, onValueChange = { fBulk = it }, label = "صيانة دورية\nتغيير كارت", modifier = Modifier.fillMaxWidth())
            Spacer(modifier = Modifier.height(6.dp))
            MiniActionButton("حفظ الأعطال", highlight = true) {
                val arr = try { JSONArray(settings.faultsDictJson) } catch (_: Exception) { JSONArray() }
                val existing = (0 until arr.length()).map { arr.getString(it) }.toMutableSet()
                var added = 0
                fBulk.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { if (existing.add(it)) { arr.put(it); added++ } }
                if (added > 0) { scope.launch { settingsStore.saveSettings(settings.copy(faultsDictJson = arr.toString())) }; fBulk = ""; Toast.makeText(context, "تم حفظ $added عطل", Toast.LENGTH_SHORT).show() }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text("الأعطال المسجلة (${faultsList.size}):", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFD6B67C))
            Spacer(modifier = Modifier.height(4.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                faultsList.forEach { fault ->
                    Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(AppSurfaceDark).border(1.dp, AppBorder, RoundedCornerShape(10.dp)).padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(fault, color = AppText, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            MiniActionButton("تعديل") { editingFaultOld = fault; editFaultNew = fault }
                            MiniActionButton("حذف", isDanger = true) {
                                val arr = JSONArray()
                                faultsList.filter { it != fault }.forEach { arr.put(it) }
                                scope.launch { settingsStore.saveSettings(settings.copy(faultsDictJson = arr.toString())) }
                            }
                        }
                    }
                }
            }
        }
    }
    if (editingMachineCode != null) {
        AlertDialog(
            onDismissRequest = { editingMachineCode = null }, containerColor = AppSurface,
            title = { Text("تعديل بيانات الماكينة", color = AppText, fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkTextField(value = editMachineNewCode, onValueChange = { editMachineNewCode = it }, label = "رقم الماكينة", modifier = Modifier.fillMaxWidth())
                    DarkTextField(value = editMachineNewName, onValueChange = { editMachineNewName = it }, label = "اسم الماكينة", modifier = Modifier.fillMaxWidth())
                    if (linesMap.isNotEmpty()) {
                        Text("الخط التابع له:", color = AppSubtle, fontSize = 11.sp)
                        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MiniActionButton("بدون خط", highlight = editMachineLine.isBlank()) { editMachineLine = "" }
                            linesMap.keys.forEach { ln -> MiniActionButton(ln, highlight = editMachineLine == ln) { editMachineLine = ln } }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val oldCode = editingMachineCode ?: return@TextButton
                    val newCode = DomainLogic.normalizeCode(editMachineNewCode)
                    val newName = editMachineNewName.trim()
                    if (newCode.isNotBlank() && newName.isNotBlank()) {
                        val obj = try { JSONObject(settings.machinesDictJson) } catch (_: Exception) { JSONObject() }
                        if (oldCode != newCode) obj.remove(oldCode)
                        obj.put(newCode, newName)
                        val updatedLines = linesMap.mapValues { it.value.filter { c -> c != oldCode && c != newCode }.toMutableList() }.toMutableMap()
                        if (editMachineLine.isNotBlank()) updatedLines.getOrPut(editMachineLine) { mutableListOf() }.add(newCode)
                        scope.launch { settingsStore.saveSettings(settings.copy(machinesDictJson = obj.toString(), linesDictJson = saveLinesObj(updatedLines))) }
                    }
                    editingMachineCode = null
                }) { Text("حفظ", color = TabColorDaily) }
            },
            dismissButton = { TextButton(onClick = { editingMachineCode = null }) { Text("إلغاء", color = AppSubtle) } }
        )
    }
    if (editingFaultOld != null) {
        AlertDialog(
            onDismissRequest = { editingFaultOld = null }, containerColor = AppSurface,
            title = { Text("تعديل العطل", color = AppText, fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = { DarkTextField(value = editFaultNew, onValueChange = { editFaultNew = it }, label = "اسم العطل", modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                TextButton(onClick = {
                    val oldF = editingFaultOld ?: return@TextButton
                    val newF = editFaultNew.trim()
                    if (newF.isNotBlank()) {
                        val arr = JSONArray()
                        try { val oldArr = JSONArray(settings.faultsDictJson); for (i in 0 until oldArr.length()) { val cur = oldArr.getString(i); arr.put(if (cur == oldF) newF else cur) } } catch (_: Exception) { }
                        scope.launch { settingsStore.saveSettings(settings.copy(faultsDictJson = arr.toString())) }
                    }
                    editingFaultOld = null
                }) { Text("حفظ", color = TabColorDaily) }
            },
            dismissButton = { TextButton(onClick = { editingFaultOld = null }) { Text("إلغاء", color = AppSubtle) } }
        )
    }
}
@Composable
fun GlobalSearchDialog(db: AppDatabase, onDismiss: () -> Unit) {
    val dao = db.appDao()
    val reports by dao.getAllReports().collectAsState(initial = emptyList())
    val docs by dao.getAllDocuments().collectAsState(initial = emptyList())
    val penalties by dao.getAllPenalties().collectAsState(initial = emptyList())
    val engineers by dao.getAllEngineerVisits().collectAsState(initial = emptyList())
    val leaves by dao.getAllLeaves().collectAsState(initial = emptyList())
    val incidents by dao.getAllIncidents().collectAsState(initial = emptyList())

    var q by remember { mutableStateOf("") }

    val results = remember(q, reports, docs, penalties, engineers, leaves, incidents) {
        val term = q.trim()
        if (term.length < 2) emptyList()
        else buildList {
            reports.filter {
                it.date.contains(term, true) || it.lineName.contains(term, true) ||
                    it.teamLeader.contains(term, true) || it.vehicleNumber.contains(term, true) ||
                    it.visitsJson.contains(term, true)
            }.forEach { r ->
                val ln = if (r.lineName.isNotBlank()) " [${r.lineName}]" else ""
                add("تقرير يومي: ${r.date}$ln (${r.teamLeader.ifBlank { "-" }})")
            }
            docs.filter { it.title.contains(term, true) || it.linkTag.contains(term, true) || it.date.contains(term, true) }
                .forEach { d -> add("مستند (${d.category}): ${d.title} - ${d.date}") }
            penalties.filter { it.reason.contains(term, true) || it.refNumber.contains(term, true) || it.date.contains(term, true) }
                .forEach { p -> add("${p.type} (${p.status}): ${p.date} - ${p.reason.ifBlank { p.refNumber }}") }
            engineers.filter { it.engineerName.contains(term, true) || it.machineNumber.contains(term, true) || it.notes.contains(term, true) }
                .forEach { e -> add("زيارة مهندس: ${e.engineerName} | مكنة ${e.machineNumber} (${e.date})") }
            leaves.filter { it.type.contains(term, true) || it.reason.contains(term, true) || it.date.contains(term, true) }
                .forEach { l -> add("إجازة/إذن (${l.type}): ${l.date} - ${l.reason}") }
            incidents.filter { it.description.contains(term, true) || it.placeOrMachine.contains(term, true) || it.date.contains(term, true) }
                .forEach { i -> add("حدث (${i.severity}): ${i.placeOrMachine} - ${i.description}") }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppSurface,
        title = { Text("بحث شامل في السجلات", color = AppText, fontSize = 15.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DarkTextField(value = q, onValueChange = { q = it }, label = "ابحث برقم مكنة، خط، اسم، تاريخ، قرار...", modifier = Modifier.fillMaxWidth())
                if (q.trim().length < 2) {
                    Text("اكتب حرفين على الأقل للبحث في جميع أقسام التطبيق.", color = AppSubtle, fontSize = 11.sp)
                } else if (results.isEmpty()) {
                    Text("لا توجد نتائج مطابقة.", color = AppSubtle, fontSize = 12.sp)
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(results) { hit ->
                            Box(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp))
                                    .background(AppSurfaceDark).border(1.dp, AppBorder, RoundedCornerShape(9.dp)).padding(8.dp)
                            ) {
                                Text(hit, color = AppText, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("إغلاق", color = TabColorDaily) } }
    )
}
@Composable
private fun DictionariesAndLinesSection(settings: UserSettings, settingsStore: SettingsStore) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var dictTab by remember { mutableStateOf("machines") }
    var newLineName by remember { mutableStateOf("") }
    var selectedTargetLine by remember { mutableStateOf("") }
    var mBulk by remember { mutableStateOf("") }
    var fBulk by remember { mutableStateOf("") }
    var dictSearch by remember { mutableStateOf("") }
    var showAssignDialog by remember { mutableStateOf(false) }
    var assignSearch by remember { mutableStateOf("") }
    val selectedForAssign = remember { mutableStateListOf<String>() }
    var editingMachineCode by remember { mutableStateOf<String?>(null) }
    var editMachineNewCode by remember { mutableStateOf("") }
    var editMachineNewName by remember { mutableStateOf("") }
    var editMachineLine by remember { mutableStateOf("") }
    var editingFaultOld by remember { mutableStateOf<String?>(null) }
    var editFaultNew by remember { mutableStateOf("") }

    val dictImporter = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? -> uri?.let { scope.launch { BackupManager.importDictsJson(context, it, settingsStore, settings) } } }

    val linesMap = remember(settings.linesDictJson) { DomainLogic.parseLinesMap(settings.linesDictJson) }
    val machinesMap = remember(settings.machinesDictJson) {
        val m = mutableMapOf<String, String>()
        try { val obj = JSONObject(settings.machinesDictJson); obj.keys().forEach { k -> m[k] = obj.optString(k) } } catch (_: Exception) { }
        m
    }
    val faultsList = remember(settings.faultsDictJson) {
        val list = mutableListOf<String>()
        try { val arr = JSONArray(settings.faultsDictJson); for (i in 0 until arr.length()) list.add(arr.getString(i)) } catch (_: Exception) { }
        list
    }

    fun saveLinesObj(map: Map<String, List<String>>): String {
        val obj = JSONObject()
        map.forEach { (ln, codes) -> obj.put(ln, JSONArray().apply { codes.distinct().forEach { put(it) } }) }
        return obj.toString()
    }

    SectionCard(title = "قواميس الماكينات والخطوط والأعطال", accentColor = TabColorSettings) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = { BackupManager.exportDictsJson(context, settings) }, modifier = Modifier.weight(1f), border = BorderStroke(1.dp, TabColorSettings)) { Text("تصدير القواميس JSON", color = TabColorSettings, fontSize = 11.sp) }
            OutlinedButton(onClick = { dictImporter.launch("*/*") }, modifier = Modifier.weight(1f), border = BorderStroke(1.dp, TabColorDaily)) { Text("استيراد القواميس JSON", color = TabColorDaily, fontSize = 11.sp) }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            listOf("machines" to "قسم الماكينات والخطوط", "faults" to "قسم الأعطال").forEach { (k, label) ->
                val active = dictTab == k
                Box(modifier = Modifier.weight(1f).clip(RoundedCornerShape(9.dp)).background(if (active) TabColorSettings else AppSurface2).clickable { dictTab = k }.padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                    Text(label, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = if (active) AppOuterBg else AppText)
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        if (dictTab == "machines") {
            DarkTextField(value = dictSearch, onValueChange = { dictSearch = it }, label = "بحث في الماكينات والخطوط...", modifier = Modifier.fillMaxWidth())
            Spacer(modifier = Modifier.height(8.dp))
            Text("1) إدارة الخطوط (مثال: خط الإسكندرية، خط البحيرة):", color = TabColorDaily, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                DarkTextField(value = newLineName, onValueChange = { newLineName = it }, label = "اسم الخط الجديد", modifier = Modifier.weight(1f))
                MiniActionButton("+ إضافة خط", highlight = true) {
                    val clean = newLineName.trim()
                    if (clean.isNotBlank() && !linesMap.containsKey(clean)) {
                        val updated = linesMap.toMutableMap().apply { put(clean, emptyList()) }
                        scope.launch { settingsStore.saveSettings(settings.copy(linesDictJson = saveLinesObj(updated))) }
                        selectedTargetLine = clean; newLineName = ""
                        Toast.makeText(context, "تم إنشاء $clean", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            if (linesMap.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MiniActionButton("بدون خط", highlight = selectedTargetLine.isBlank()) { selectedTargetLine = "" }
                    linesMap.keys.forEach { ln -> MiniActionButton(ln, highlight = selectedTargetLine == ln) { selectedTargetLine = ln } }
                }
            }
            if (selectedTargetLine.isNotBlank() && machinesMap.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedButton(
                    onClick = {
                        selectedForAssign.clear()
                        assignSearch = ""
                        showAssignDialog = true
                    },
                    border = BorderStroke(1.dp, TabColorDaily),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("+ ضم ماكينات مسجلة إلى ($selectedTargetLine) بدون كتابة", color = TabColorDaily, fontSize = 11.sp, fontWeight = FontWeight.Bold) }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text("2) إضافة ماكينات جديدة ضمن (${selectedTargetLine.ifBlank { "بدون خط" }}):", color = AppSubtle, fontSize = 11.sp)
            DarkTextField(value = mBulk, onValueChange = { mBulk = it }, label = "1042,ماكينة صراف البنك", modifier = Modifier.fillMaxWidth())
            Spacer(modifier = Modifier.height(6.dp))
            MiniActionButton("حفظ الماكينات", highlight = true) {
                val obj = try { JSONObject(settings.machinesDictJson) } catch (_: Exception) { JSONObject() }
                val updatedLines = linesMap.mapValues { it.value.toMutableList() }.toMutableMap()
                var added = 0
                mBulk.lines().forEach { line ->
                    val parts = line.split(",", "،", "\t")
                    if (parts.size >= 2) {
                        val code = DomainLogic.normalizeCode(parts[0])
                        val nm = parts[1].trim()
                        if (code.isNotBlank() && nm.isNotBlank()) {
                            obj.put(code, nm)
                            if (selectedTargetLine.isNotBlank()) {
                                updatedLines.values.forEach { it.remove(code) }
                                updatedLines.getOrPut(selectedTargetLine) { mutableListOf() }.add(code)
                            }
                            added++
                        }
                    }
                }
                if (added > 0) {
                    scope.launch { settingsStore.saveSettings(settings.copy(machinesDictJson = obj.toString(), linesDictJson = saveLinesObj(updatedLines))) }
                    mBulk = ""; Toast.makeText(context, "تم حفظ $added ماكينة", Toast.LENGTH_SHORT).show()
                }
            }
            HorizontalDivider(color = AppBorder, modifier = Modifier.padding(vertical = 10.dp))
            val assignedCodes = linesMap.values.flatten().toSet()
            val unassignedCodes = machinesMap.keys.filter { it !in assignedCodes }
            val groups = buildList {
                linesMap.forEach { (ln, codes) -> add(ln to codes.filter { machinesMap.containsKey(it) }) }
                if (unassignedCodes.isNotEmpty()) add("ماكينات غير مصنفة بخط" to unassignedCodes)
            }
            groups.forEach { (groupTitle, codes) ->
                val filteredCodes = codes.filter { c ->
                    val nm = machinesMap[c].orEmpty()
                    dictSearch.isBlank() || c.contains(dictSearch, true) || nm.contains(dictSearch, true) || groupTitle.contains(dictSearch, true)
                }.sortedBy { it.toIntOrNull() ?: Int.MAX_VALUE }
                if (filteredCodes.isNotEmpty() || (dictSearch.isBlank() && groupTitle != "ماكينات غير مصنفة بخط")) {
                    Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("📍 $groupTitle (${filteredCodes.size})", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = TabColorDaily)
                        if (groupTitle != "ماكينات غير مصنفة بخط") {
                            MiniActionButton("حذف الخط", isDanger = true) {
                                val updatedLines = linesMap.toMutableMap().apply { remove(groupTitle) }
                                scope.launch { settingsStore.saveSettings(settings.copy(linesDictJson = saveLinesObj(updatedLines))) }
                            }
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        filteredCodes.forEach { code ->
                            val name = machinesMap[code].orEmpty()
                            Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(AppSurfaceDark).border(1.dp, AppBorder, RoundedCornerShape(10.dp)).padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("#$code", fontWeight = FontWeight.ExtraBold, color = TabColorDaily, fontSize = 12.sp)
                                    Text(name, color = AppText, fontSize = 12.sp)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    MiniActionButton("تعديل") {
                                        editingMachineCode = code; editMachineNewCode = code; editMachineNewName = name
                                        editMachineLine = DomainLogic.findLineForMachine(code, settings.linesDictJson)
                                    }
                                    MiniActionButton("حذف", isDanger = true) {
                                        val obj = try { JSONObject(settings.machinesDictJson) } catch (_: Exception) { JSONObject() }
                                        obj.remove(code)
                                        val updatedLines = linesMap.mapValues { it.value.filter { c -> c != code } }
                                        scope.launch { settingsStore.saveSettings(settings.copy(machinesDictJson = obj.toString(), linesDictJson = saveLinesObj(updatedLines))) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            Text("إضافة أعطال شائعة (عطل في كل سطر):", color = AppSubtle, fontSize = 11.sp)
            DarkTextField(value = fBulk, onValueChange = { fBulk = it }, label = "صيانة دورية\nتغيير كارت", modifier = Modifier.fillMaxWidth())
            Spacer(modifier = Modifier.height(6.dp))
            MiniActionButton("حفظ الأعطال", highlight = true) {
                val arr = try { JSONArray(settings.faultsDictJson) } catch (_: Exception) { JSONArray() }
                val existing = (0 until arr.length()).map { arr.getString(it) }.toMutableSet()
                var added = 0
                fBulk.lines().map { it.trim() }.filter { it.isNotEmpty() }.forEach { if (existing.add(it)) { arr.put(it); added++ } }
                if (added > 0) { scope.launch { settingsStore.saveSettings(settings.copy(faultsDictJson = arr.toString())) }; fBulk = ""; Toast.makeText(context, "تم حفظ $added عطل", Toast.LENGTH_SHORT).show() }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text("الأعطال المسجلة (${faultsList.size}):", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFD6B67C))
            Spacer(modifier = Modifier.height(4.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                faultsList.forEach { fault ->
                    Row(modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(AppSurfaceDark).border(1.dp, AppBorder, RoundedCornerShape(10.dp)).padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(fault, color = AppText, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            MiniActionButton("تعديل") { editingFaultOld = fault; editFaultNew = fault }
                            MiniActionButton("حذف", isDanger = true) {
                                val arr = JSONArray()
                                faultsList.filter { it != fault }.forEach { arr.put(it) }
                                scope.launch { settingsStore.saveSettings(settings.copy(faultsDictJson = arr.toString())) }
                            }
                        }
                    }
                }
            }
        }
    }
    if (showAssignDialog && selectedTargetLine.isNotBlank()) {
        val currentLineCodes = linesMap[selectedTargetLine].orEmpty().toSet()
        val candidateMachines = machinesMap.entries
            .filter { (code, _) -> code !in currentLineCodes }
            .filter { (code, name) -> assignSearch.isBlank() || code.contains(assignSearch, true) || name.contains(assignSearch, true) }
            .sortedBy { it.key.toIntOrNull() ?: Int.MAX_VALUE }

        AlertDialog(
            onDismissRequest = { showAssignDialog = false }, containerColor = AppSurface,
            title = { Text("ضم ماكينات مسجلة إلى ($selectedTargetLine)", color = AppText, fontSize = 14.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkTextField(value = assignSearch, onValueChange = { assignSearch = it }, label = "بحث برقم أو اسم الماكينة...", modifier = Modifier.fillMaxWidth())
                    if (candidateMachines.isEmpty()) {
                        Text("لا توجد ماكينات متاحة للإضافة.", color = AppSubtle, fontSize = 12.sp)
                    } else {
                        LazyColumn(modifier = Modifier.heightIn(max = 280.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            items(candidateMachines, key = { it.key }) { (code, name) ->
                                val isChecked = code in selectedForAssign
                                val curLine = DomainLogic.findLineForMachine(code, settings.linesDictJson)
                                Row(
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp))
                                        .background(if (isChecked) TabColorDaily.copy(alpha = 0.16f) else AppSurfaceDark)
                                        .border(1.dp, if (isChecked) TabColorDaily else AppBorder, RoundedCornerShape(9.dp))
                                        .clickable { if (isChecked) selectedForAssign.remove(code) else selectedForAssign.add(code) }
                                        .padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("#$code - $name", color = AppText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                        if (curLine.isNotBlank()) Text("الخط الحالي: $curLine", color = Color(0xFFD6B67C), fontSize = 10.sp)
                                    }
                                    Text(if (isChecked) "✓ محدد" else "+ اختر", color = if (isChecked) TabColorDaily else AppSubtle, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = selectedForAssign.isNotEmpty(),
                    onClick = {
                        val updatedLines = linesMap.mapValues { it.value.toMutableList() }.toMutableMap()
                        selectedForAssign.forEach { code ->
                            updatedLines.values.forEach { it.remove(code) }
                            updatedLines.getOrPut(selectedTargetLine) { mutableListOf() }.add(code)
                        }
                        scope.launch { settingsStore.saveSettings(settings.copy(linesDictJson = saveLinesObj(updatedLines))) }
                        Toast.makeText(context, "تم ضم ${selectedForAssign.size} ماكينة إلى $selectedTargetLine", Toast.LENGTH_SHORT).show()
                        showAssignDialog = false
                    }
                ) { Text("ضم المحدد (${selectedForAssign.size})", color = TabColorDaily, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { showAssignDialog = false }) { Text("إلغاء", color = AppSubtle) } }
        )
    }
    if (editingMachineCode != null) {
        AlertDialog(
            onDismissRequest = { editingMachineCode = null }, containerColor = AppSurface,
            title = { Text("تعديل بيانات الماكينة", color = AppText, fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    DarkTextField(value = editMachineNewCode, onValueChange = { editMachineNewCode = it }, label = "رقم الماكينة", modifier = Modifier.fillMaxWidth())
                    DarkTextField(value = editMachineNewName, onValueChange = { editMachineNewName = it }, label = "اسم الماكينة", modifier = Modifier.fillMaxWidth())
                    if (linesMap.isNotEmpty()) {
                        Text("الخط التابع له:", color = AppSubtle, fontSize = 11.sp)
                        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            MiniActionButton("بدون خط", highlight = editMachineLine.isBlank()) { editMachineLine = "" }
                            linesMap.keys.forEach { ln -> MiniActionButton(ln, highlight = editMachineLine == ln) { editMachineLine = ln } }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val oldCode = editingMachineCode ?: return@TextButton
                    val newCode = DomainLogic.normalizeCode(editMachineNewCode)
                    val newName = editMachineNewName.trim()
                    if (newCode.isNotBlank() && newName.isNotBlank()) {
                        val obj = try { JSONObject(settings.machinesDictJson) } catch (_: Exception) { JSONObject() }
                        if (oldCode != newCode) obj.remove(oldCode)
                        obj.put(newCode, newName)
                        val updatedLines = linesMap.mapValues { it.value.filter { c -> c != oldCode && c != newCode }.toMutableList() }.toMutableMap()
                        if (editMachineLine.isNotBlank()) updatedLines.getOrPut(editMachineLine) { mutableListOf() }.add(newCode)
                        scope.launch { settingsStore.saveSettings(settings.copy(machinesDictJson = obj.toString(), linesDictJson = saveLinesObj(updatedLines))) }
                    }
                    editingMachineCode = null
                }) { Text("حفظ", color = TabColorDaily) }
            },
            dismissButton = { TextButton(onClick = { editingMachineCode = null }) { Text("إلغاء", color = AppSubtle) } }
        )
    }
    if (editingFaultOld != null) {
        AlertDialog(
            onDismissRequest = { editingFaultOld = null }, containerColor = AppSurface,
            title = { Text("تعديل العطل", color = AppText, fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = { DarkTextField(value = editFaultNew, onValueChange = { editFaultNew = it }, label = "اسم العطل", modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                TextButton(onClick = {
                    val oldF = editingFaultOld ?: return@TextButton
                    val newF = editFaultNew.trim()
                    if (newF.isNotBlank()) {
                        val arr = JSONArray()
                        try { val oldArr = JSONArray(settings.faultsDictJson); for (i in 0 until oldArr.length()) { val cur = oldArr.getString(i); arr.put(if (cur == oldF) newF else cur) } } catch (_: Exception) { }
                        scope.launch { settingsStore.saveSettings(settings.copy(faultsDictJson = arr.toString())) }
                    }
                    editingFaultOld = null
                }) { Text("حفظ", color = TabColorDaily) }
            },
            dismissButton = { TextButton(onClick = { editingFaultOld = null }) { Text("إلغاء", color = AppSubtle) } }
        )
    }
}
