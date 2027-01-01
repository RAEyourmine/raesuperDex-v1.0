package id.rae.superdex

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Monitor
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import id.rae.superdex.service.CursorOverlayService
import id.rae.superdex.shizuku.ShizukuBridge
import id.rae.superdex.shizuku.ShizukuStatus
import id.rae.superdex.ui.components.LiveBgView
import id.rae.superdex.ui.theme.RaeAmber
import id.rae.superdex.ui.theme.RaeBorderSubtle
import id.rae.superdex.ui.theme.RaeCrimson
import id.rae.superdex.ui.theme.RaeEmerald
import id.rae.superdex.ui.theme.RaeOrange
import id.rae.superdex.ui.theme.RaeSuperDexTheme
import id.rae.superdex.ui.theme.RaeSurfaceCard
import id.rae.superdex.ui.theme.RaeSurfaceDark
import id.rae.superdex.ui.theme.RaeSurfaceElevated
import id.rae.superdex.ui.theme.RaeTextMuted
import id.rae.superdex.ui.theme.RaeTextPrimary
import id.rae.superdex.ui.theme.RaeTextSecondary
import id.rae.superdex.util.HardwareTelemetry
import id.rae.superdex.util.TelemetryHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DesktopAppItem(
    val label: String,
    val packageName: String,
    val icon: ImageBitmap,
    val category: AppCategory
)

enum class AppCategory(val title: String) {
    ALL("Semua"),
    GAMING("Gaming & Emu"),
    TOOLS("System & Dev")
}

class MainActivity : ComponentActivity() {

    private val appsState = mutableStateOf<List<DesktopAppItem>>(emptyList())
    private val telemetryState = mutableStateOf<HardwareTelemetry?>(null)
    private val diagnosticsDialogText = mutableStateOf<String?>(null)

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Permission handled gracefully */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Prevent desktop launcher exit on accidental back press
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // Intentionally retained as desktop root
            }
        })

        requestPostNotificationsIfNeeded()
        ShizukuBridge.init()
        loadInstalledAppsSafe()
        startTelemetryMonitor()

        setContent {
            RaeSuperDexTheme {
                val apps by appsState
                val telemetry by telemetryState
                val diagnostics by diagnosticsDialogText
                val shizukuStatus by ShizukuBridge.status.collectAsState()
                val innerScreenOff by ShizukuBridge.innerScreenOff.collectAsState()
                val statusLog by ShizukuBridge.lastLog.collectAsState()
                val hudActive by CursorOverlayService.hudEnabled.collectAsState()
                val cursorActive by CursorOverlayService.cursorEnabled.collectAsState()

                RaeDesktopScreen(
                    apps = apps,
                    telemetry = telemetry,
                    shizukuStatus = shizukuStatus,
                    innerScreenOff = innerScreenOff,
                    statusLog = statusLog,
                    hudActive = hudActive,
                    cursorActive = cursorActive,
                    diagnosticsText = diagnostics,
                    onDismissDiagnostics = { diagnosticsDialogText.value = null },
                    onShizukuHeaderClick = { ShizukuBridge.requestPermissionOrBind() },
                    onToggleInnerScreen = { ShizukuBridge.togglePhysicalInnerScreen() },
                    onToggleHud = {
                        if (ensureOverlayPermission()) {
                            CursorOverlayService.startCommand(
                                this,
                                CursorOverlayService.ACTION_TOGGLE_HUD
                            )
                        }
                    },
                    onToggleCursor = {
                        if (ensureOverlayPermission()) {
                            CursorOverlayService.startCommand(
                                this,
                                CursorOverlayService.ACTION_TOGGLE_CURSOR
                            )
                        }
                    },
                    onResetCursor = {
                        CursorOverlayService.startCommand(
                            this,
                            CursorOverlayService.ACTION_RESET_CURSOR
                        )
                    },
                    onApplyResolution = { w, h, dpi ->
                        ShizukuBridge.applyResolution(w, h, dpi)
                    },
                    onResetResolution = {
                        ShizukuBridge.resetResolution()
                    },
                    onOpenDiagnostics = {
                        ShizukuBridge.fetchDiagnostics { info ->
                            if (!isDestroyed && !isFinishing) {
                                diagnosticsDialogText.value = info
                            }
                        }
                    },
                    onRefreshApps = { loadInstalledAppsSafe() },
                    onLaunchApp = { pkg -> launchPackageSafe(pkg) }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!isDestroyed && !isFinishing) {
            ShizukuBridge.refreshState()
        }
    }

    private fun requestPostNotificationsIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            if (ContextCompat.checkSelfPermission(
                    this,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    private fun ensureOverlayPermission(): Boolean {
        if (Settings.canDrawOverlays(this)) return true
        Toast.makeText(
            this,
            "Aktifkan izin 'Muncul di atas aplikasi lain' untuk raesuperDex",
            Toast.LENGTH_LONG
        ).show()
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:$packageName")
        )
        startActivity(intent)
        return false
    }

    private fun startTelemetryMonitor() {
        lifecycleScope.launch {
            while (isActive && !isDestroyed && !isFinishing) {
                val snapshot = withContext(Dispatchers.IO) {
                    TelemetryHelper.readTelemetry(applicationContext)
                }
                if (!isDestroyed && !isFinishing) {
                    telemetryState.value = snapshot
                }
                delay(2000L)
            }
        }
    }

    private fun loadInstalledAppsSafe() {
        lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                val pm = packageManager
                val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
                    addCategory(Intent.CATEGORY_LAUNCHER)
                }
                val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.queryIntentActivities(
                        mainIntent,
                        PackageManager.ResolveInfoFlags.of(0L)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    pm.queryIntentActivities(mainIntent, 0)
                }

                resolveInfos
                    .asSequence()
                    .filter { it.activityInfo.packageName != packageName }
                    .distinctBy { it.activityInfo.packageName }
                    .map { info ->
                        val pkg = info.activityInfo.packageName
                        val label = info.loadLabel(pm)?.toString()?.trim().orEmpty().ifBlank { pkg }
                        val iconBitmap = drawableToImageBitmap(info.loadIcon(pm))
                        DesktopAppItem(
                            label = label,
                            packageName = pkg,
                            icon = iconBitmap,
                            category = classifyPackage(pkg, label)
                        )
                    }
                    .sortedBy { it.label.lowercase(Locale.US) }
                    .toList()
            }

            // Lifecycle guard prevents state writes on destroyed Activity
            if (!isDestroyed && !isFinishing) {
                appsState.value = loaded
            }
        }
    }

    private fun classifyPackage(pkg: String, label: String): AppCategory {
        val lower = "$pkg $label".lowercase(Locale.US)
        return when {
            lower.contains("winlator") ||
                lower.contains("legends") ||
                lower.contains("monster") ||
                lower.contains("game") ||
                lower.contains("delta") ||
                lower.contains("ppsspp") ||
                lower.contains("dolphin") ||
                lower.contains("aether") ||
                lower.contains("moonlight") -> AppCategory.GAMING

            lower.contains("termux") ||
                lower.contains("shizuku") ||
                lower.contains("settings") ||
                lower.contains("adb") ||
                lower.contains("files") ||
                lower.contains("monitor") ||
                lower.contains("cpu") -> AppCategory.TOOLS

            else -> AppCategory.ALL
        }
    }

    private fun drawableToImageBitmap(drawable: Drawable): ImageBitmap {
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            return drawable.bitmap.asImageBitmap()
        }
        val w = drawable.intrinsicWidth.coerceIn(48, 128)
        val h = drawable.intrinsicHeight.coerceIn(48, 128)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, canvas.width, canvas.height)
        drawable.draw(canvas)
        return bitmap.asImageBitmap()
    }

    private fun launchPackageSafe(pkg: String) {
        if (isDestroyed || isFinishing) return
        try {
            val launchIntent = packageManager.getLaunchIntentForPackage(pkg)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(launchIntent)
            } else {
                Toast.makeText(this, "Tidak bisa membuka $pkg", Toast.LENGTH_SHORT).show()
            }
        } catch (e: Exception) {
            Toast.makeText(this, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
private fun RaeDesktopScreen(
    apps: List<DesktopAppItem>,
    telemetry: HardwareTelemetry?,
    shizukuStatus: ShizukuStatus,
    innerScreenOff: Boolean,
    statusLog: String,
    hudActive: Boolean,
    cursorActive: Boolean,
    diagnosticsText: String?,
    onDismissDiagnostics: () -> Unit,
    onShizukuHeaderClick: () -> Unit,
    onToggleInnerScreen: () -> Unit,
    onToggleHud: () -> Unit,
    onToggleCursor: () -> Unit,
    onResetCursor: () -> Unit,
    onApplyResolution: (Int, Int, Int) -> Unit,
    onResetResolution: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onRefreshApps: () -> Unit,
    onLaunchApp: (String) -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(AppCategory.ALL) }
    var ecoStaticBg by remember { mutableStateOf(false) }
    var showResolutionDialog by remember { mutableStateOf(false) }
    var clockText by remember { mutableStateOf("--:--") }

    LaunchedEffect(Unit) {
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        while (true) {
            clockText = fmt.format(Date())
            delay(1000L)
        }
    }

    val filteredApps = remember(apps, searchQuery, selectedCategory) {
        apps.filter { item ->
            val matchesCat = selectedCategory == AppCategory.ALL || item.category == selectedCategory
            val matchesQuery = searchQuery.isBlank() ||
                item.label.contains(searchQuery, ignoreCase = true) ||
                item.packageName.contains(searchQuery, ignoreCase = true)
            matchesCat && matchesQuery
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LiveBgView(ecoStaticMode = ecoStaticBg)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 12.dp)
        ) {
            // 1. Tactical Top Header with Shizuku Quick-Control & Telemetry
            TacticalHeaderBar(
                clockText = clockText,
                telemetry = telemetry,
                shizukuStatus = shizukuStatus,
                innerScreenOff = innerScreenOff,
                hudActive = hudActive,
                cursorActive = cursorActive,
                onShizukuClick = onShizukuHeaderClick,
                onToggleInnerScreen = onToggleInnerScreen,
                onToggleHud = onToggleHud,
                onToggleCursor = onToggleCursor,
                onOpenResolution = { showResolutionDialog = true },
                onOpenDiagnostics = onOpenDiagnostics
            )

            Spacer(modifier = Modifier.height(12.dp))

            // 2. Search + Category Filter + Quick Action Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    placeholder = {
                        Text(
                            text = "Cari aplikasi / emulator / package...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = RaeTextMuted
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Search",
                            tint = RaeOrange
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear",
                                    tint = RaeTextSecondary
                                )
                            }
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = RaeSurfaceCard,
                        unfocusedContainerColor = RaeSurfaceDark,
                        focusedBorderColor = RaeOrange,
                        unfocusedBorderColor = RaeBorderSubtle,
                        focusedTextColor = RaeTextPrimary,
                        unfocusedTextColor = RaeTextPrimary
                    )
                )

                AppCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat.title, style = MaterialTheme.typography.labelMedium) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = RaeOrange,
                            selectedLabelColor = Color.Black,
                            containerColor = RaeSurfaceCard,
                            labelColor = RaeTextSecondary
                        )
                    )
                }

                IconButton(
                    onClick = onRefreshApps,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(RaeSurfaceCard)
                        .border(1.dp, RaeBorderSubtle, RoundedCornerShape(10.dp))
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh Apps",
                        tint = RaeTextPrimary
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 3. Desktop App Grid (Optimized for wide DeX monitors & D-pad/Mouse)
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                color = RaeSurfaceDark.copy(alpha = 0.86f),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, RaeBorderSubtle)
            ) {
                if (filteredApps.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (apps.isEmpty()) "Memuat daftar aplikasi..." else "Tidak ada aplikasi yang cocok",
                            color = RaeTextSecondary,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 112.dp),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(filteredApps, key = { it.packageName }) { app ->
                            DesktopAppTile(
                                app = app,
                                onClick = { onLaunchApp(app.packageName) }
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 4. Bottom Tactical Status & Quick Utility Dock
            BottomTacticalDock(
                statusLog = statusLog,
                ecoStaticBg = ecoStaticBg,
                cursorActive = cursorActive,
                onToggleEcoBg = { ecoStaticBg = !ecoStaticBg },
                onResetCursor = onResetCursor,
                onOpenSystemSettings = { onLaunchApp("com.android.settings") },
                onOpenTermux = { onLaunchApp("com.termux") },
                onOpenShizukuApp = { onLaunchApp("moe.shizuku.privileged.api") }
            )
        }
    }

    if (showResolutionDialog) {
        ResolutionPresetsDialog(
            onDismiss = { showResolutionDialog = false },
            onSelectPreset = { w, h, dpi ->
                onApplyResolution(w, h, dpi)
                showResolutionDialog = false
            },
            onReset = {
                onResetResolution()
                showResolutionDialog = false
            }
        )
    }

    if (diagnosticsText != null) {
        AlertDialog(
            onDismissRequest = onDismissDiagnostics,
            containerColor = RaeSurfaceCard,
            title = {
                Text(
                    text = "Diagnostik Sistem & Shizuku",
                    color = RaeOrange,
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Text(
                    text = diagnosticsText,
                    color = RaeTextPrimary,
                    style = MaterialTheme.typography.labelMedium
                )
            },
            confirmButton = {
                TextButton(onClick = onDismissDiagnostics) {
                    Text("TUTUP", color = RaeOrange)
                }
            }
        )
    }
}

@Composable
private fun TacticalHeaderBar(
    clockText: String,
    telemetry: HardwareTelemetry?,
    shizukuStatus: ShizukuStatus,
    innerScreenOff: Boolean,
    hudActive: Boolean,
    cursorActive: Boolean,
    onShizukuClick: () -> Unit,
    onToggleInnerScreen: () -> Unit,
    onToggleHud: () -> Unit,
    onToggleCursor: () -> Unit,
    onOpenResolution: () -> Unit,
    onOpenDiagnostics: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = RaeSurfaceCard.copy(alpha = 0.94f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, RaeBorderSubtle)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Left: Brand + Version + Display Mode
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(RaeOrange)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "raesuperDex",
                            color = RaeTextPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 16.sp
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "v2.1.0-STABLE",
                            color = RaeOrange,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier
                                .background(RaeOrange.copy(alpha = 0.14f), RoundedCornerShape(4.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = telemetry?.displaySummary ?: "SAMSUNG DEX WORKSPACE",
                        color = RaeTextSecondary,
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }

            // Center: Hardware Telemetry Chips
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val tempVal = telemetry?.let {
                    if (it.socTempC > 0f) it.socTempC else it.batteryTempC
                } ?: 0f
                val tempColor = when {
                    tempVal >= 45f -> RaeCrimson
                    tempVal >= 38f -> RaeAmber
                    else -> RaeEmerald
                }

                TelemetryPill(
                    icon = Icons.Rounded.Thermostat,
                    text = if (tempVal > 0f) String.format(Locale.US, "%.1f°C", tempVal) else "--°C",
                    accent = tempColor
                )
                TelemetryPill(
                    icon = Icons.Rounded.Bolt,
                    text = telemetry?.let {
                        String.format(Locale.US, "%.1fW (%d%%)", it.powerWatts, it.batteryLevel)
                    } ?: "--W",
                    accent = RaeAmber
                )
                TelemetryPill(
                    icon = Icons.Rounded.Memory,
                    text = telemetry?.let {
                        String.format(Locale.US, "%.1f/%.0fGB", it.ramUsedGb, it.ramTotalGb)
                    } ?: "--GB",
                    accent = RaeTextPrimary
                )
            }

            // Right: Shizuku Quick-Control Button + DeX Controls + Clock
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val (shizukuLabel, shizukuColor) = when (shizukuStatus) {
                    ShizukuStatus.READY -> "SHIZUKU OK" to RaeEmerald
                    ShizukuStatus.CONNECTING -> "BINDING..." to RaeAmber
                    ShizukuStatus.PERMISSION_REQUIRED -> "IZIN SHIZUKU" to RaeOrange
                    ShizukuStatus.BINDER_DEAD -> "SHIZUKU OFF" to RaeCrimson
                    ShizukuStatus.NOT_INSTALLED -> "NO SHIZUKU" to RaeCrimson
                }

                // Shizuku Quick-Control Button in Header
                Surface(
                    onClick = onShizukuClick,
                    color = shizukuColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, shizukuColor)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = "Shizuku Status",
                            tint = shizukuColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = shizukuLabel,
                            color = shizukuColor,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }

                HeaderToggleButton(
                    icon = Icons.Rounded.PhoneAndroid,
                    label = if (innerScreenOff) "LAYAR OFF" else "LAYAR ON",
                    active = innerScreenOff,
                    onClick = onToggleInnerScreen
                )

                HeaderToggleButton(
                    icon = Icons.Rounded.Speed,
                    label = "HUD",
                    active = hudActive,
                    onClick = onToggleHud
                )

                HeaderToggleButton(
                    icon = Icons.Rounded.Mouse,
                    label = "CURSOR",
                    active = cursorActive,
                    onClick = onToggleCursor
                )

                HeaderToggleButton(
                    icon = Icons.Rounded.AspectRatio,
                    label = "RES",
                    active = false,
                    onClick = onOpenResolution
                )

                IconButton(
                    onClick = onOpenDiagnostics,
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Build,
                        contentDescription = "Diagnostics",
                        tint = RaeTextSecondary,
                        modifier = Modifier.size(16.dp)
                    )
                }

                Text(
                    text = clockText,
                    color = RaeTextPrimary,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun TelemetryPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    accent: Color
) {
    Row(
        modifier = Modifier
            .background(RaeSurfaceElevated, RoundedCornerShape(8.dp))
            .border(1.dp, RaeBorderSubtle, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(13.dp)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = text,
            color = accent,
            style = MaterialTheme.typography.labelSmall
        )
    }
}

@Composable
private fun HeaderToggleButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val bg = if (active) RaeOrange else RaeSurfaceElevated
    val fg = if (active) Color.Black else RaeTextPrimary
    val borderCol = if (active) RaeOrange else RaeBorderSubtle

    Surface(
        onClick = onClick,
        color = bg,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, borderCol)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = fg,
                modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = label,
                color = fg,
                style = MaterialTheme.typography.labelSmall
            )
        }
    }
}

@Composable
private fun DesktopAppTile(
    app: DesktopAppItem,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .focusable()
            .clickable(onClick = onClick),
        color = RaeSurfaceCard,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, RaeBorderSubtle)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                bitmap = app.icon,
                contentDescription = app.label,
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(10.dp))
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = app.label,
                color = RaeTextPrimary,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun BottomTacticalDock(
    statusLog: String,
    ecoStaticBg: Boolean,
    cursorActive: Boolean,
    onToggleEcoBg: () -> Unit,
    onResetCursor: () -> Unit,
    onOpenSystemSettings: () -> Unit,
    onOpenTermux: () -> Unit,
    onOpenShizukuApp: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = RaeSurfaceCard.copy(alpha = 0.94f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, RaeBorderSubtle)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Monitor,
                    contentDescription = null,
                    tint = RaeOrange,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = statusLog,
                    color = RaeTextSecondary,
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (cursorActive) {
                    OutlinedButton(
                        onClick = onResetCursor,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        border = BorderStroke(1.dp, RaeOrange)
                    ) {
                        Text("CENTER CURSOR", color = RaeOrange, style = MaterialTheme.typography.labelSmall)
                    }
                }

                OutlinedButton(
                    onClick = onToggleEcoBg,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    border = BorderStroke(1.dp, RaeBorderSubtle)
                ) {
                    Text(
                        text = if (ecoStaticBg) "BG: ECO STATIC" else "BG: TACTICAL SCAN",
                        color = RaeTextPrimary,
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                OutlinedButton(
                    onClick = onOpenTermux,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    border = BorderStroke(1.dp, RaeBorderSubtle)
                ) {
                    Icon(Icons.Rounded.Gamepad, contentDescription = null, tint = RaeEmerald, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("TERMUX", color = RaeTextPrimary, style = MaterialTheme.typography.labelSmall)
                }

                OutlinedButton(
                    onClick = onOpenShizukuApp,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    border = BorderStroke(1.dp, RaeBorderSubtle)
                ) {
                    Text("SHIZUKU APP", color = RaeTextPrimary, style = MaterialTheme.typography.labelSmall)
                }

                OutlinedButton(
                    onClick = onOpenSystemSettings,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    border = BorderStroke(1.dp, RaeBorderSubtle)
                ) {
                    Icon(Icons.Rounded.Settings, contentDescription = null, tint = RaeOrange, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("SETTINGS", color = RaeTextPrimary, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun ResolutionPresetsDialog(
    onDismiss: () -> Unit,
    onSelectPreset: (Int, Int, Int) -> Unit,
    onReset: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = RaeSurfaceCard,
        title = {
            Text(
                text = "Preset Resolusi & DPI DeX (via Shizuku)",
                color = RaeOrange,
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { onSelectPreset(1920, 1080, 160) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = RaeSurfaceElevated)
                ) {
                    Text("1080p FHD (1920x1080 @ 160 DPI) — Ringan & 60FPS", color = RaeTextPrimary)
                }
                Button(
                    onClick = { onSelectPreset(2560, 1440, 200) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = RaeSurfaceElevated)
                ) {
                    Text("1440p QHD (2560x1440 @ 200 DPI) — Tajam", color = RaeTextPrimary)
                }
                Button(
                    onClick = { onSelectPreset(3440, 1440, 210) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = RaeSurfaceElevated)
                ) {
                    Text("Ultrawide (3440x1440 @ 210 DPI) — Luas", color = RaeTextPrimary)
                }
                OutlinedButton(
                    onClick = onReset,
                    modifier = Modifier.fillMaxWidth(),
                    border = BorderStroke(1.dp, RaeOrange)
                ) {
                    Text("RESET KE DEFAULT BAWAAN", color = RaeOrange)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("BATAL", color = RaeTextSecondary)
            }
        }
    )
}
