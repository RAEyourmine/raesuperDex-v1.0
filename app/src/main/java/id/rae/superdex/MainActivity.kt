package id.rae.superdex

import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: android.content.SharedPreferences
    private lateinit var liveBg: LiveBgView
    private lateinit var shizuku: ShizukuBridge
    private lateinit var displayManager: DisplayManager
    private lateinit var telemetryText: TextView
    private lateinit var shizukuBadge: TextView
    private lateinit var btn16x9: TextView
    private lateinit var btnScreenOff: TextView
    private lateinit var btnWallpaper: TextView
    private lateinit var recycler: RecyclerView
    private lateinit var adapter: AppAdapter

    private val bgExecutor = Executors.newSingleThreadExecutor()
    private val uiHandler = Handler(Looper.getMainLooper())

    private var console16x9On = false
    private var screenOffOn = false
    private var wpMode = LiveBgView.Mode.TACTICAL
    private var videoUri: Uri? = null

    private val pickVideoLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Throwable) {
            }
            videoUri = uri
            wpMode = LiveBgView.Mode.VIDEO
            prefs.edit()
                .putString("video_uri", uri.toString())
                .putString("wp_mode", wpMode.name)
                .apply()
            applyWallpaperMode()
            toast("Video Live Wallpaper aktif")
        }
    }

    private val telemetryTick = object : Runnable {
        override fun run() {
            updateTelemetry()
            uiHandler.postDelayed(this, 3000L)
        }
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {}
        override fun onDisplayChanged(displayId: Int) {}
        override fun onDisplayRemoved(displayId: Int) {
            val hasExternal = displayManager.displays.any { it.displayId != Display.DEFAULT_DISPLAY }
            if (!hasExternal && console16x9On && shizuku.isReady()) {
                console16x9On = false
                shizuku.setConsole16x9Async(false) { _, _ -> updateToggleLabels() }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        prefs = getSharedPreferences("raesuperdex_prefs", MODE_PRIVATE)
        wpMode = try {
            LiveBgView.Mode.valueOf(prefs.getString("wp_mode", LiveBgView.Mode.TACTICAL.name) ?: "TACTICAL")
        } catch (_: Throwable) {
            LiveBgView.Mode.TACTICAL
        }
        videoUri = prefs.getString("video_uri", null)?.let {
            try { Uri.parse(it) } catch (_: Throwable) { null }
        }

        shizuku = ShizukuBridge(this) { updateShizukuBadge() }
        shizuku.init()

        displayManager = getSystemService(DISPLAY_SERVICE) as DisplayManager
        displayManager.registerDisplayListener(displayListener, uiHandler)

        setupImmersive()
        buildUi()
        applyWallpaperMode()
        updateShizukuBadge()
        updateToggleLabels()
        loadAppsAsync()
    }

    override fun onResume() {
        super.onResume()
        setupImmersive()
        liveBg.resumeRender()
        uiHandler.removeCallbacks(telemetryTick)
        uiHandler.post(telemetryTick)
        updateShizukuBadge()
    }

    override fun onPause() {
        liveBg.pauseRender()
        uiHandler.removeCallbacks(telemetryTick)
        super.onPause()
    }

    override fun onDestroy() {
        uiHandler.removeCallbacks(telemetryTick)
        try {
            displayManager.unregisterDisplayListener(displayListener)
        } catch (_: Throwable) {
        }
        shizuku.release()
        bgExecutor.shutdownNow()
        super.onDestroy()
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (event?.repeatCount == 0) {
            when (keyCode) {
                KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_X -> {
                    toggle16x9(); return true
                }
                KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_Y -> {
                    cycleWallpaper(); return true
                }
                KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_B -> {
                    toggleScreenOff(); return true
                }
                KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_C -> {
                    toggleCursor(); return true
                }
                KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_R -> {
                    loadAppsAsync(); toast("Daftar aplikasi disegarkan"); return true
                }
                KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_M -> {
                    try { startActivity(Intent(Settings.ACTION_SETTINGS)) } catch (_: Throwable) {}
                    return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun setupImmersive() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    private fun buildUi() {
        val root = FrameLayout(this)

        liveBg = LiveBgView(this)
        root.addView(liveBg, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(14), dp(20), dp(10))
        }

        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val brand = TextView(this).apply {
            val s = SpannableString("RAESUPERDEX")
            s.setSpan(ForegroundColorSpan(Color.parseColor("#FF6A00")), 3, 8, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            text = s
            setTextColor(Color.parseColor("#F2F2F5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            letterSpacing = 0.08f
        }
        topBar.addView(brand)

        val spacer = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
        }
        topBar.addView(spacer)

        telemetryText = TextView(this).apply {
            setTextColor(Color.parseColor("#B8B8C2"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.MONOSPACE
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = chipBg(false)
        }
        topBar.addView(telemetryText)

        shizukuBadge = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            isFocusable = true
            isClickable = true
            setPadding(dp(12), dp(6), dp(12), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = dp(8) }
            setOnClickListener {
                if (!shizuku.isAvailable()) {
                    toast("Jalankan aplikasi Shizuku terlebih dahulu")
                } else {
                    shizuku.requestPermission()
                }
            }
            setOnFocusChangeListener { v, focused ->
                v.background = chipBg(focused)
            }
        }
        topBar.addView(shizukuBadge)
        col.addView(topBar)

        val scrollActions = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10); bottomMargin = dp(8) }
        }
        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        btn16x9 = makeActionButton("16:9 MODE [X]") { toggle16x9() }
        btnScreenOff = makeActionButton("SCREEN OFF [LB/B]") { toggleScreenOff() }
        btnWallpaper = makeActionButton("WALLPAPER [Y]") { cycleWallpaper() }
        val btnPickMp4 = makeActionButton("PILIH MP4") {
            pickVideoLauncher.launch(arrayOf("video/*"))
        }
        val btnCursor = makeActionButton("CURSOR [RB/C]") { toggleCursor() }
        val btnRefresh = makeActionButton("REFRESH") {
            loadAppsAsync(); toast("Daftar aplikasi disegarkan")
        }

        listOf(btn16x9, btnScreenOff, btnWallpaper, btnPickMp4, btnCursor, btnRefresh).forEach {
            actionRow.addView(it)
        }
        scrollActions.addView(actionRow)
        col.addView(scrollActions)

        val spanCount = (resources.configuration.screenWidthDp / 145).coerceAtLeast(3).coerceAtMost(7)
        adapter = AppAdapter { item -> launchApp(item) }
        recycler = RecyclerView(this).apply {
            layoutManager = GridLayoutManager(this@MainActivity, spanCount)
            adapter = this@MainActivity.adapter
            descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
            itemAnimator = null
        }
        col.addView(recycler)

        val hints = TextView(this).apply {
            text = "[D-pad/Panah] Navigasi   [A/Enter] Buka   [Select+Start / F8] Kursor Dalam Game   [LB/B] Screen Off   [Y] Wallpaper"
            setTextColor(Color.parseColor("#888894"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(6), dp(4), dp(2))
        }
        col.addView(hints)

        root.addView(col, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
        setContentView(root)
    }

    private fun makeActionButton(label: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(Color.parseColor("#F2F2F5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            typeface = Typeface.DEFAULT_BOLD
            isFocusable = true
            isFocusableInTouchMode = false
            isClickable = true
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = chipBg(false)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = dp(8) }
            setOnClickListener { onClick() }
            setOnFocusChangeListener { v, focused ->
                v.background = chipBg(focused)
                (v as TextView).setTextColor(Color.parseColor(if (focused) "#FF6A00" else "#F2F2F5"))
            }
        }
    }

    private fun chipBg(focused: Boolean): GradientDrawable {
        return GradientDrawable().apply {
            cornerRadius = dp(10).toFloat()
            setColor(Color.parseColor(if (focused) "#221810" else "#CC17171D"))
            setStroke(
                dp(if (focused) 2 else 1),
                Color.parseColor(if (focused) "#FF6A00" else "#2C2C36")
            )
        }
    }

    private fun loadAppsAsync() {
        bgExecutor.execute {
            val pm = packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolves = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }

            val gameKeywords = listOf("winlator", "monsterhunter", "mho", "mobile.legends", "ppsspp", "aether", "dolphin", "retroarch")
            val list = resolves
                .mapNotNull { ri ->
                    val ai = ri.activityInfo?.applicationInfo ?: return@mapNotNull null
                    val pkg = ai.packageName
                    if (pkg == packageName) return@mapNotNull null
                    val label = ri.loadLabel(pm)?.toString() ?: pkg
                    val icon = ri.loadIcon(pm)
                    val isGame = ai.category == ApplicationInfo.CATEGORY_GAME ||
                        gameKeywords.any { pkg.lowercase(Locale.US).contains(it) || label.lowercase(Locale.US).contains(it) }
                    AppItem(label, pkg, icon, isGame)
                }
                .distinctBy { it.pkg }
                .sortedWith(compareByDescending<AppItem> { it.isGame }.thenBy { it.label.lowercase(Locale.US) })

            uiHandler.post {
                adapter.submitList(list)
                if (list.isNotEmpty()) {
                    recycler.post { recycler.getChildAt(0)?.requestFocus() }
                }
            }
        }
    }

    private fun launchApp(item: AppItem) {
        if (item.isGame && shizuku.isReady()) {
            shizuku.applyGamePerfHintAsync(item.pkg)
        }
        val launchIntent = packageManager.getLaunchIntentForPackage(item.pkg)
        if (launchIntent == null) {
            toast("Tidak bisa membuka ${item.label}")
            return
        }
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(launchIntent)
        } catch (t: Throwable) {
            toast("Gagal membuka: ${t.message}")
        }
    }

    private fun toggle16x9() {
        if (!ensureShizuku()) return
        val target = !console16x9On
        shizuku.setConsole16x9Async(target) { ok, msg ->
            if (ok) console16x9On = target
            updateToggleLabels()
            toast(msg)
        }
    }

    private fun toggleScreenOff() {
        if (!ensureShizuku()) return
        val target = !screenOffOn
        shizuku.setScreenOffAsync(target) { _, msg ->
            screenOffOn = target
            updateToggleLabels()
            toast(msg)
        }
    }

    private fun cycleWallpaper() {
        wpMode = when (wpMode) {
            LiveBgView.Mode.TACTICAL -> if (videoUri != null) LiveBgView.Mode.VIDEO else LiveBgView.Mode.SYSTEM
            LiveBgView.Mode.VIDEO -> LiveBgView.Mode.SYSTEM
            LiveBgView.Mode.SYSTEM -> LiveBgView.Mode.OFF
            LiveBgView.Mode.OFF -> LiveBgView.Mode.TACTICAL
        }
        prefs.edit().putString("wp_mode", wpMode.name).apply()
        applyWallpaperMode()
        toast("Wallpaper: ${wpMode.name}")
    }

    private fun applyWallpaperMode() {
        if (wpMode == LiveBgView.Mode.SYSTEM) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
            window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
            window.setBackgroundDrawable(ColorDrawable(Color.parseColor("#0B0B0D")))
        }
        liveBg.configure(wpMode, videoUri)
        updateToggleLabels()
    }

    private fun toggleCursor() {
        val svc = CursorOverlayService.instance
        if (svc != null) {
            svc.toggleCursor()
        } else {
            toast("Aktifkan 'raesuperDex' di Pengaturan Aksesibilitas")
            try {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } catch (_: Throwable) {
            }
        }
    }

    private fun ensureShizuku(): Boolean {
        if (!shizuku.isAvailable()) {
            toast("Buka & aktifkan Shizuku dulu")
            return false
        }
        if (!shizuku.hasPermission()) {
            shizuku.requestPermission()
            toast("Izinkan akses Shizuku terlebih dahulu")
            return false
        }
        if (!shizuku.isReady()) {
            shizuku.requestPermission()
            toast("Menghubungkan service Shizuku, coba lagi 1 detik")
            return false
        }
        return true
    }

    private fun updateShizukuBadge() {
        val (text, color) = when {
            shizuku.isReady() -> "SHIZUKU OK" to "#3CE07A"
            shizuku.isAvailable() -> "IZINKAN SHIZUKU" to "#FFB020"
            else -> "SHIZUKU OFF" to "#FF5555"
        }
        shizukuBadge.text = text
        shizukuBadge.setTextColor(Color.parseColor(color))
        shizukuBadge.background = chipBg(shizukuBadge.isFocused)
    }

    private fun updateToggleLabels() {
        btn16x9.text = if (console16x9On) "RESET 16:9 [X]" else "16:9 MODE [X]"
        btnScreenOff.text = if (screenOffOn) "SCREEN ON [LB/B]" else "SCREEN OFF [LB/B]"
        btnWallpaper.text = "WP: ${wpMode.name} [Y]"
    }

    private fun updateTelemetry() {
        val intent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val tempC = (intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = (intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100).coerceAtLeast(1)
        val pct = if (level >= 0) (level * 100) / scale else 0
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val tag = if (status == BatteryManager.BATTERY_STATUS_CHARGING) "CHG" else "BAT"
        telemetryText.text = String.format(Locale.US, "%.1f°C • %d%% %s", tempC, pct, tag)
    }

    private fun dp(v: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics
    ).toInt()

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
