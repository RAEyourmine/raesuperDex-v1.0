import id.rae.superdex.ui.theme.RaeSuperDexTheme
package id.rae.superdex

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.rae.superdex.service.CursorOverlayService
import id.rae.superdex.shizuku.ShizukuBridge
import id.rae.superdex.ui.components.LiveBgView
import id.rae.superdex.util.TelemetryHelper
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.*

data class WinAppItem(val label: String, val packageName: String)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ShizukuBridge.init()
        setContent {
            RaeSuperDexTheme {
                Win11DesktopScreen(
                    onToggleHud = { toggleOverlayService("id.rae.superdex.ACTION_TOGGLE_HUD") },
                    onToggleCursor = { toggleOverlayService("id.rae.superdex.ACTION_TOGGLE_CURSOR") },
                    onOpenOverlaySettings = { packageName ->
                        startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        ShizukuBridge.refreshState()
    }

    private fun toggleOverlayService(action: String) {
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Aktifkan izin overlay dulu", Toast.LENGTH_SHORT).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        val intent = Intent(this, CursorOverlayService::class.java).apply { this.action = action }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent) else startService(intent)
    }
}

@Composable
fun Win11DesktopScreen(
    onToggleHud: () -> Unit,
    onToggleCursor: () -> Unit,
    onOpenOverlaySettings: () -> Unit
) {
    val context = LocalContext.current
    val shizukuStatus by ShizukuBridge.status.collectAsState()
    val innerScreenOff by ShizukuBridge.innerScreenOff.collectAsState()
    val lastLog by ShizukuBridge.lastLog.collectAsState()

    var showStartMenu by remember { mutableStateOf(false) }
    var showQuickSettings by remember { mutableStateOf(false) }
    var showGameBar by remember { mutableStateOf(false) }
    var ecoWallpaper by remember { mutableStateOf(false) }
    var diagText by remember { mutableStateOf("Tap Refresh untuk diagnostik") }
    var currentTime by remember { mutableStateOf("00:00") }
    var currentDate by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var telemetry by remember { mutableStateOf(TelemetryHelper.readTelemetry(context)) }

    LaunchedEffect(Unit) {
        val timeFmt = SimpleDateFormat("HH:mm", Locale.getDefault())
        val dateFmt = SimpleDateFormat("dd/MM/yyyy", Locale.getDefault())
        while (true) {
            val now = Date()
            currentTime = timeFmt.format(now)
            currentDate = dateFmt.format(now)
            telemetry = TelemetryHelper.readTelemetry(context)
            delay(2000)
        }
    }

    val installedApps = remember {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .map { WinAppItem(it.loadLabel(pm).toString(), it.activityInfo.packageName) }
            .distinctBy { it.packageName }
            .sortedBy { it.label.lowercase() }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isCompact = maxWidth < 600.dp
        LiveBgView(ecoMode = ecoWallpaper)
        Box(modifier = Modifier.fillMaxSize().clickable(interactionSource = null, indication = null) {
            showStartMenu = false; showQuickSettings = false
        })

        Column(
            modifier = Modifier.align(Alignment.TopStart).padding(top = 24.dp, start = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            DesktopShortcut("Game Bar", Icons.Rounded.Gamepad, Color(0xFF00E5A0)) { showGameBar = !showGameBar }
            DesktopShortcut("DeX Panel", Icons.Rounded.Monitor, Color(0xFF38BDF8)) { showQuickSettings = !showQuickSettings; showStartMenu = false }
            DesktopShortcut("Mouse", Icons.Rounded.Mouse, Color(0xFFFBBF24)) { onToggleCursor() }
            DesktopShortcut(if (innerScreenOff) "Layar ON" else "Layar OFF", Icons.Rounded.PhoneAndroid, Color(0xFFFF6B00)) {
                ShizukuBridge.togglePhysicalInnerScreen()
            }
        }

        AnimatedVisibility(visible = showGameBar, enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 20.dp, start = 16.dp, end = 16.dp)
        ) {
            Surface(color = Color(0xE6141820), shape = RoundedCornerShape(16.dp),
                modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth().border(1.dp, Color(0x44FFFFFF), RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("WINDOWS GAME BAR", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        IconButton(onClick = { showGameBar = false }, modifier = Modifier.size(24.dp)) {
                            Icon(Icons.Rounded.Close, null, tint = Color.LightGray, modifier = Modifier.size(16.dp))
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        GameBarStat("SoC", "${((readTelemetryValue(telemetry, "socTempC", "socTemp", "cpuTempC") as? Number)?.toInt() ?: 0)}°C", Color(0xFFFF6B00))
                        GameBarStat("CPU", "${((readTelemetryValue(telemetry, "maxCpuMhz", "cpuMaxMhz", "maxFreqMhz") as? Number)?.toInt() ?: 0)}MHz", Color(0xFF38BDF8))
                        GameBarStat("RAM", String.format("%.1f/%.0fG", (readTelemetryValue(telemetry, "ramUsedGb", "usedRamGb") as? Number)?.toFloat() ?: 0f, (readTelemetryValue(telemetry, "ramTotalGb", "totalRamGb") as? Number)?.toFloat() ?: 0f), Color(0xFF00E5A0))
                        GameBarStat("BAT", "${((readTelemetryValue(telemetry, "batteryLevel", "batteryPct", "level") as? Number)?.toInt() ?: 0)}%", Color(0xFFFBBF24))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(onClick = onToggleHud, modifier = Modifier.weight(1f).height(36.dp), contentPadding = PaddingValues(0.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0078D4))) { Text("Toggle HUD", fontSize = 11.sp) }
                        Button(onClick = onToggleCursor, modifier = Modifier.weight(1f).height(36.dp), contentPadding = PaddingValues(0.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1F2937))) { Text("Cursor DeX", fontSize = 11.sp) }
                    }
                }
            }
        }

        AnimatedVisibility(visible = showStartMenu, enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 66.dp, start = 12.dp, end = 12.dp)
        ) {
            Surface(color = Color(0xE8181D27), shape = RoundedCornerShape(16.dp),
                modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth().heightIn(max = if (isCompact) 420.dp else 480.dp)
                    .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(value = searchQuery, onValueChange = { searchQuery = it },
                        placeholder = { Text("Cari aplikasi...", fontSize = 12.sp, color = Color.Gray) },
                        singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Color(0xFF0078D4),
                            unfocusedBorderColor = Color(0x44FFFFFF), focusedTextColor = Color.White, unfocusedTextColor = Color.White))
                    val filtered = remember(searchQuery, installedApps) {
                        if (searchQuery.isBlank()) installedApps
                        else installedApps.filter { it.label.contains(searchQuery, true) || it.packageName.contains(searchQuery, true) }
                    }
                    LazyVerticalGrid(columns = GridCells.Fixed(if (isCompact) 3 else 5), modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(filtered) { app ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable {
                                    context.packageManager.getLaunchIntentForPackage(app.packageName)?.let {
                                        context.startActivity(it); showStartMenu = false
                                    }
                                }.padding(8.dp)) {
                                Box(modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(Color(0xFF0078D4).copy(alpha = 0.25f)),
                                    contentAlignment = Alignment.Center) {
                                    Text(app.label.take(1).uppercase(), color = Color(0xFF7DD3FC), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(app.label, color = Color.White, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                            }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("v3.0.0-win11", color = Color.Gray, fontSize = 11.sp)
                        Row {
                            TextButton(onClick = { ecoWallpaper = !ecoWallpaper }) { Text(if (ecoWallpaper) "BG: ECO" else "BG: LIVE", color = Color(0xFF38BDF8), fontSize = 11.sp) }
                            TextButton(onClick = onOpenOverlaySettings) { Text("Overlay", color = Color(0xFF00E5A0), fontSize = 11.sp) }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(visible = showQuickSettings, enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier.align(if (isCompact) Alignment.BottomCenter else Alignment.BottomEnd).padding(bottom = 66.dp, start = 12.dp, end = 12.dp)
        ) {
            Surface(color = Color(0xEE181D27), shape = RoundedCornerShape(16.dp),
                modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth().border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(16.dp))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("SamDex Quick Settings", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        AssistChip(onClick = { ShizukuBridge.requestPermissionOrBind() }, label = { Text(shizukuStatus.name, fontSize = 10.sp) })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        PresetBtn("1080p", Modifier.weight(1f)) { ShizukuBridge.applyResolution(1920, 1080, 160) }
                        PresetBtn("1440p", Modifier.weight(1f)) { ShizukuBridge.applyResolution(2560, 1440, 200) }
                        PresetBtn("3440p", Modifier.weight(1f)) { ShizukuBridge.applyResolution(3440, 1440, 210) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { ShizukuBridge.resetResolution() }, modifier = Modifier.weight(1f).height(36.dp),
                            contentPadding = PaddingValues(0.dp)) { Text("Reset", fontSize = 11.sp, color = Color.White) }
                        Button(onClick = { ShizukuBridge.togglePhysicalInnerScreen() }, modifier = Modifier.weight(1f).height(36.dp),
                            contentPadding = PaddingValues(0.dp), colors = ButtonDefaults.buttonColors(containerColor = if (innerScreenOff) Color(0xFF10B981) else Color(0xFFFF6B00))) {
                            Text(if (innerScreenOff) "Layar ON" else "Layar OFF", fontSize = 11.sp)
                        }
                    }
                    Text("Log: $lastLog", color = Color(0xFF94A3B8), fontSize = 10.sp, maxLines = 2)
                    TextButton(onClick = { ShizukuBridge.fetchDiagnostics { diagText = it } }, contentPadding = PaddingValues(0.dp)) {
                        Text("Refresh Diagnostik", fontSize = 11.sp, color = Color(0xFF38BDF8))
                    }
                    Text(diagText, color = Color(0xFFCBD5E1), fontSize = 9.sp, maxLines = 3)
                }
            }
        }

        Surface(color = Color(0xCC12161F), modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(54.dp).border(0.5.dp, Color(0x33FFFFFF))) {
            Row(modifier = Modifier.fillMaxSize().padding(horizontal = if (isCompact) 8.dp else 16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape)
                    .background(if (shizukuStatus.name.contains("READY") || shizukuStatus.name.contains("OK")) Color(0xFF00E5A0) else Color(0xFFFF6B00)))
                Row(horizontalArrangement = Arrangement.spacedBy(if (isCompact) 6.dp else 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    TaskbarIcon(Icons.Rounded.GridView, Color(0xFF38BDF8), showStartMenu) { showStartMenu = !showStartMenu; showQuickSettings = false }
                    TaskbarIcon(Icons.Rounded.Gamepad, Color(0xFF00E5A0), showGameBar) { showGameBar = !showGameBar }
                    TaskbarIcon(Icons.Rounded.Mouse, Color(0xFFFBBF24), false) { onToggleCursor() }
                    TaskbarIcon(Icons.Rounded.Tune, Color.White, showQuickSettings) { showQuickSettings = !showQuickSettings; showStartMenu = false }
                }
                Column(horizontalAlignment = Alignment.End, modifier = Modifier.clickable { showQuickSettings = !showQuickSettings; showStartMenu = false }) {
                    Text(currentTime, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                    if (!isCompact) Text(currentDate, color = Color.LightGray, fontSize = 9.sp)
                }
            }
        }
    }
}

@Composable
private fun DesktopShortcut(label: String, icon: ImageVector, tint: Color, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.width(68.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 6.dp)) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, color = Color.White, fontSize = 10.sp, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun TaskbarIcon(icon: ImageVector, tint: Color, active: Boolean, onClick: () -> Unit) {
    Box(modifier = Modifier.size(38.dp).clip(RoundedCornerShape(8.dp))
        .background(if (active) Color(0x33FFFFFF) else Color.Transparent).clickable(onClick = onClick),
        contentAlignment = Alignment.Center) { Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp)) }
}

@Composable
private fun GameBarStat(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = Color.Gray, fontSize = 10.sp)
        Text(value, color = color, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}

@Composable
private fun PresetBtn(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = modifier.height(34.dp), contentPadding = PaddingValues(0.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF1F2937))) {
        Text(label, fontSize = 11.sp, color = Color.White)
    }
}

private fun readTelemetryValue(obj: Any?, vararg names: String): Any? {
    if (obj == null) return null
    for (name in names) {
        try {
            val getter = obj.javaClass.methods.firstOrNull {
                it.name == "get" + name.replaceFirstChar { c -> c.uppercase() } || it.name == name
            }
            if (getter != null) return getter.invoke(obj)
            val field = obj.javaClass.getDeclaredField(name).apply { isAccessible = true }
            return field.get(obj)
        } catch (_: Throwable) {
        }
    }
    return null
}
