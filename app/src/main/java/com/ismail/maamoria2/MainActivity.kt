package com.ismail.maamoria2

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ismail.maamoria2.data.AppDatabase
import com.ismail.maamoria2.data.SettingsStore
import com.ismail.maamoria2.data.UserSettings
import com.ismail.maamoria2.ui.screens.*
import com.ismail.maamoria2.ui.theme.*

class MainActivity : ComponentActivity() {
    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ -> }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        val db = AppDatabase.getDatabase(this)
        val settingsStore = SettingsStore(this)

        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaamoriaAppRoot(db = db, settingsStore = settingsStore)
            }
        }
    }
}

@Composable
fun MaamoriaAppRoot(db: AppDatabase, settingsStore: SettingsStore) {
    val settings by settingsStore.settingsFlow.collectAsState(initial = UserSettings())
    var activeTab by remember { mutableStateOf("daily") }
    var initializedTab by remember { mutableStateOf(false) }

    LaunchedEffect(settings.defaultStartTab) {
        if (!initializedTab && settings.defaultStartTab.isNotBlank()) {
            activeTab = settings.defaultStartTab
            initializedTab = true
        }
    }

    var isLocked by remember(settings.pinCode) {
        mutableStateOf(settings.pinCode.isNotBlank())
    }
    var showGlobalSearch by remember { mutableStateOf(false) }
    val frameColor = getTabAccentColor(activeTab)
    MaamoriaTheme(activeTab = activeTab) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(AppOuterBg)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(8.dp)
        ) {
            if (isLocked && settings.pinCode.isNotBlank()) {
                PinLockScreen(expectedPin = settings.pinCode, onUnlocked = { isLocked = false })
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(20.dp))
                        .background(AppBg)
                        .border(1.5.dp, frameColor, RoundedCornerShape(20.dp))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(AppBg)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            BrandLogoIcon(modifier = Modifier.size(28.dp))
                            Column {
                                Text("مأمورية", fontSize = 17.sp, fontWeight = FontWeight.ExtraBold, color = frameColor)
                                Text(
                                    text = if (settings.ownerName.isNotBlank()) settings.ownerName else "سجلك الشخصي",
                                    fontSize = 12.sp,
                                    color = AppSubtle
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(AppSurfaceDark)
                                .border(1.dp, frameColor, RoundedCornerShape(10.dp))
                                .clickable { showGlobalSearch = true },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.Search, contentDescription = "بحث شامل", tint = frameColor, modifier = Modifier.size(19.dp))
                        }
                    }

                    HorizontalDivider(color = AppBorder, thickness = 1.dp)

                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        when (activeTab) {
                            "daily" -> DailyTabScreen(db = db, settings = settings, onNavigateToDocs = { activeTab = "docs" })
                            "shifts" -> ShiftsTabScreen(db = db, settings = settings, onOpenReportDate = { activeTab = "daily" })
                            "docs" -> DocsTabScreen(db = db)
                            "penalties" -> PenaltiesTabScreen(db = db)
                            "settings" -> SettingsTabScreen(
                                db = db,
                                settings = settings,
                                settingsStore = settingsStore,
                                onLockNow = { if (settings.pinCode.isNotBlank()) isLocked = true }
                            )
                        }
                    }

                    BottomNavigationBar(activeTab = activeTab, onSelectTab = { activeTab = it })
                }
            }

            if (showGlobalSearch) {
                GlobalSearchDialog(db = db, onDismiss = { showGlobalSearch = false })
            }
        }
    }
}

@Composable
fun BrandLogoIcon(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawRoundRect(color = Color(0xFF1A1B26), size = Size(w, h), cornerRadius = CornerRadius(w * 0.22f, h * 0.22f))
        drawRoundRect(color = Color(0xFF7AA2F7), size = Size(w * 0.9f, h * 0.9f), topLeft = Offset(w * 0.05f, h * 0.05f), cornerRadius = CornerRadius(w * 0.2f, h * 0.2f), style = Stroke(width = w * 0.055f))
        drawRoundRect(color = Color(0xFF7AA2F7), topLeft = Offset(w * 0.25f, h * 0.23f), size = Size(w * 0.4f, h * 0.53f), cornerRadius = CornerRadius(w * 0.06f, h * 0.06f), style = Stroke(width = w * 0.05f))
        drawRoundRect(color = Color(0xFFBB9AF7), topLeft = Offset(w * 0.36f, h * 0.16f), size = Size(w * 0.18f, h * 0.1f), cornerRadius = CornerRadius(w * 0.03f, h * 0.03f), style = Stroke(width = w * 0.045f))
        drawLine(color = Color(0xFFC0CAF5), start = Offset(w * 0.34f, h * 0.39f), end = Offset(w * 0.56f, h * 0.39f), strokeWidth = w * 0.045f, cap = StrokeCap.Round)
        drawLine(color = Color(0xFF9ECE6A), start = Offset(w * 0.34f, h * 0.51f), end = Offset(w * 0.48f, h * 0.51f), strokeWidth = w * 0.045f, cap = StrokeCap.Round)
        val cCenter = Offset(w * 0.66f, h * 0.66f)
        val cRad = w * 0.16f
        drawCircle(color = Color(0xFF1A1B26), radius = cRad, center = cCenter)
        drawCircle(color = Color(0xFF9ECE6A), radius = cRad, center = cCenter, style = Stroke(width = w * 0.048f))
        val path = Path().apply {
            moveTo(cCenter.x, cCenter.y - cRad * 0.45f)
            lineTo(cCenter.x, cCenter.y)
            lineTo(cCenter.x + cRad * 0.4f, cCenter.y + cRad * 0.22f)
        }
        drawPath(path, color = Color(0xFF9ECE6A), style = Stroke(width = w * 0.045f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
@Composable
fun BottomNavigationBar(activeTab: String, onSelectTab: (String) -> Unit) {
    data class NavItem(val key: String, val label: String, val icon: ImageVector, val mutedColor: Color)
    val items = listOf(
        NavItem("daily", "Reports", Icons.Outlined.Description, Color(0xFF4E6963)),
        NavItem("shifts", "Shifts", Icons.Outlined.CalendarMonth, Color(0xFF5D5575)),
        NavItem("docs", "Docs", Icons.Outlined.FolderOpen, Color(0xFF4F647A)),
        NavItem("penalties", "Penalties", Icons.Outlined.Gavel, Color(0xFF704C55)),
        NavItem("settings", "Settings", Icons.Outlined.Settings, Color(0xFF616C78))
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF0D161B))
            .border(BorderStroke(1.dp, AppBorder))
            .padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly
    ) {
        items.forEach { item ->
            val isSelected = activeTab == item.key
            val activeColor = getTabAccentColor(item.key)
            val tint = if (isSelected) activeColor else item.mutedColor

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onSelectTab(item.key) }
                    .padding(vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(11.dp))
                        .background(if (isSelected) Color(0x1F94A3B8) else Color.Transparent)
                        .border(1.dp, if (isSelected) activeColor else Color.Transparent, RoundedCornerShape(11.dp))
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(imageVector = item.icon, contentDescription = item.label, tint = tint, modifier = Modifier.size(20.dp))
                }
                Text(text = item.label, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = tint)
            }
        }
    }
}

@Composable
fun PinLockScreen(expectedPin: String, onUnlocked: () -> Unit) {
    var inputPin by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf("") }

    Box(modifier = Modifier.fillMaxSize().background(AppOuterBg), contentAlignment = Alignment.Center) {
        Card(
            modifier = Modifier.fillMaxWidth(0.88f),
            colors = CardDefaults.cardColors(containerColor = AppSurface),
            border = BorderStroke(1.5.dp, TabColorDaily),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BrandLogoIcon(modifier = Modifier.size(48.dp))
                Text("قفل التطبيق", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = AppText)
                OutlinedTextField(
                    value = inputPin,
                    onValueChange = { inputPin = it; errorMsg = "" },
                    label = { Text("الرقم السري") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        if (inputPin == expectedPin) onUnlocked()
                        else errorMsg = "الرقم السري غير صحيح"
                    },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = TabColorDaily, contentColor = AppOuterBg)
                ) {
                    Text("فتح", fontWeight = FontWeight.Bold)
                }
                if (errorMsg.isNotEmpty()) {
                    Text(errorMsg, color = BtnPdfColor, fontSize = 12.sp)
                }
            }
        }
    }
}
