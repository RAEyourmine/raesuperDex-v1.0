package id.rae.superdex

import android.Manifest
import android.app.AlertDialog
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.Editable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: RaePrefs
    private lateinit var liveBg: LiveBgView
    private lateinit var shizuku: ShizukuBridge
    private lateinit var displayManager: DisplayManager
    private lateinit var gridLayoutManager: GridLayoutManager
    private lateinit var telemetryText: TextView
    private lateinit var shizukuBadge: TextView
    private lateinit var btnRes: TextView
    private lateinit var btnScreenOff: TextView
    private lateinit var btnWallpaper: TextView
    private lateinit var btnHud: TextView
    private lateinit var emptyText: TextView
    private lateinit var recycler: RecyclerView
    private lateinit var adapter: AppAdapter
    private lateinit var tabGames: TextView
    private lateinit var tabFav: TextView
    private lateinit var tabAll: TextView

    private val bgExecutor = Executors.newSingleThreadExecutor()
    private val uiHandler = Handler(Looper.getMainLooper())

    private var allApps: List<AppItem> = emptyList()
    private var searchQuery: String = ""
    private var lastStickNavAt = 0L
    private var receiverRegistered = false

    private val pickVideoLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            prefs.videoUri = uri
            prefs.wpMode = LiveBgView.Mode.VIDEO
            applyWallpaperMode()
            toast("Video Live Wallpaper aktif")
        }
    }

    private val notifPermLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        syncSafetyNotification()
    }

    private val telemetryTick = object : Runnable {
        override fun run() {
            updateTelemetry()
            uiHandler.postDelayed(this, 2500L)
        }
    }

    private val actionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ACTION_RESTORE_SCREEN -> restoreScreenNow()
                ACTION_RESET_RES -> applyProfile(null)
            }
        }
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) {
            if (displayId == Display.DEFAULT_DISPLAY) return
            updateTelemetry()
            if (shizuku.isReady()) {
                if (prefs.auto16x9OnHdmi && !prefs.console16x9On) {
                    applyProfile(prefs.resProfile)
                }
                if (prefs.autoScreenOffOnHdmi && !prefs.screenOffOn) {
                    setScreenOff(true)
                }
            }
            toast("Monitor eksternal terhubung")
        }

        override fun onDisplayChanged(displayId: Int) {
            updateTelemetry()
        }

        override fun onDisplayRemoved(displayId: Int) {
            val hasExternal = hasExternalDisplay()
            updateTelemetry()
            if (!hasExternal && shizuku.isReady()) {
                if (prefs.console16x9On) applyProfile(null)
                if (prefs.screenOffOn) setScreenOff(false)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        prefs = RaePrefs(this)
        shizuku = ShizukuBridge(this, prefs) {
            updateShizukuBadge()
            syncSafetyNotification()
        }
        shizuku.init()

        displayManager = getSystemService(DISPLAY_SERVICE) as DisplayManager
        displayManager.registerDisplayListener(displayListener, uiHandler)
        registerSafetyReceiver()
        ensureNotificationChannel()

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (searchQuery.isNotEmpty()) {
                    searchQuery = ""
                    renderFilteredApps(focusFirst = true)
                    toast("Filter pencarian dibersihkan")
                } else if (recycler.hasFocus()) {
                    btnRes.requestFocus()
                } else {
                    recycler.post { recycler.getChildAt(0)?.requestFocus() }
                }
            }
        })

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
        updateToggleLabels()
        syncSafetyNotification()
    }

    override fun onPause() {
        liveBg.pauseRender()
        uiHandler.removeCallbacks(telemetryTick)
        super.onPause()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        setupImmersive()
        val targetSpan = calcSpanCount(newConfig.screenWidthDp)
        if (::gridLayoutManager.isInitialized && gridLayoutManager.spanCount != targetSpan) {
            gridLayoutManager.spanCount = targetSpan
            recycler.requestLayout()
        }
        updateTelemetry()
    }

    override fun onDestroy() {
        uiHandler.removeCallbacks(telemetryTick)
        runCatching { displayManager.unregisterDisplayListener(displayListener) }
        if (receiverRegistered) {
            runCatching { unregisterReceiver(actionReceiver) }
            receiverRegistered = false
        }
        shizuku.release()
        bgExecutor.shutdownNow()
        super.onDestroy()
    }

    override fun dispatchGenericMotionEvent(ev: MotionEvent): Boolean {
        if ((ev.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK &&
            ev.action == MotionEvent.ACTION_MOVE
        ) {
            val now = SystemClock.uptimeMillis()
            val device = ev.device
            val lx = getCenteredAxis(ev, device, MotionEvent.AXIS_X)
            val ly = getCenteredAxis(ev, device, MotionEvent.AXIS_Y)
            val ry = getCenteredAxis(ev, device, MotionEvent.AXIS_RZ)

            if (kotlin.math.abs(ry) > 0.55f) {
                recycler.scrollBy(0, (ry * dp(26)).toInt())
                return true
            }

            if (now - lastStickNavAt >= 175L) {
                val dpadCode = when {
                    lx < -0.55f -> KeyEvent.KEYCODE_DPAD_LEFT
                    lx > 0.55f -> KeyEvent.KEYCODE_DPAD_RIGHT
                    ly < -0.55f -> KeyEvent.KEYCODE_DPAD_UP
                    ly > 0.55f -> KeyEvent.KEYCODE_DPAD_DOWN
                    else -> 0
                }
                if (dpadCode != 0) {
                    lastStickNavAt = now
                    super.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, dpadCode, 0))
                    super.dispatchKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, dpadCode, 0))
                    return true
                }
            }
        }
        return super.dispatchGenericMotionEvent(ev)
    }

    private fun getCenteredAxis(ev: MotionEvent, device: InputDevice?, axis: Int): Float {
        val value = ev.getAxisValue(axis)
        val flat = device?.getMotionRange(axis, ev.source)?.flat ?: 0.15f
        return if (kotlin.math.abs(value) > flat.coerceAtLeast(0.15f)) value else 0f
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (event?.repeatCount == 0) {
            when (keyCode) {
                KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_F2 -> {
                    cycleResolution(); return true
                }
                KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_F3 -> {
                    toggleScreenOff(); return true
                }
                KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_F4 -> {
                    cycleWallpaper(); return true
                }
                KeyEvent.KEYCODE_F5 -> {
                    loadAppsAsync(); toast("Daftar aplikasi disegarkan"); return true
                }
                KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_F8 -> {
                    toggleCursor(); return true
                }
                KeyEvent.KEYCODE_F9 -> {
                    toggleHud(); return true
                }
                KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_F10 -> {
                    showSettingsDialog(); return true
                }
                KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_F1, KeyEvent.KEYCODE_SLASH -> {
                    showSearchDialog(); return true
                }
                KeyEvent.KEYCODE_BUTTON_THUMBL, KeyEvent.KEYCODE_MENU -> {
                    getFocusedAppItem()?.let { showAppActionDialog(it) } ?: showSettingsDialog()
                    return true
                }
                KeyEvent.KEYCODE_F7 -> {
                    cycleFilterTab(); return true
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun getFocusedAppItem(): AppItem? {
        val focused = currentFocus ?: return null
        val holder = runCatching { recycler.findContainingViewHolder(focused) }.getOrNull() ?: return null
        val pos = holder.bindingAdapterPosition
        return if (pos != RecyclerView.NO_POSITION) adapter.getItemAt(pos) else null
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
        liveBg.onVideoFallback = {
            prefs.wpMode = LiveBgView.Mode.TACTICAL
            prefs.videoUri = null
            updateToggleLabels()
            toast("Video gagal diputar → kembali ke TACTICAL")
        }
        root.addView(liveBg, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(8))
        }

        // Top Bar
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val brand = TextView(this).apply {
            val s = SpannableString("RAESUPERDEX")
            s.setSpan(ForegroundColorSpan(Color.parseColor("#FF6A00")), 3, 8, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            text = s
            setTextColor(Color.parseColor("#F2F2F5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            letterSpacing = 0.08f
        }
        topBar.addView(brand)

        topBar.addView(View(this).apply { layoutParams = LinearLayout.LayoutParams(0, 1, 1f) })

        telemetryText = TextView(this).apply {
            setTextColor(Color.parseColor("#B8B8C2"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.MONOSPACE
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = chipBg(false)
            isSingleLine = true
        }
        topBar.addView(telemetryText)

        shizukuBadge = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.DEFAULT_BOLD
            isFocusable = true
            isClickable = true
            setPadding(dp(10), dp(5), dp(10), dp(5))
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

        // Action Bar
        val scrollActions = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8); bottomMargin = dp(6) }
        }
        val actionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        btnRes = makeActionButton("RES [X]") { cycleResolution() }
        btnScreenOff = makeActionButton("SCREEN OFF [LB/F3]") { toggleScreenOff() }
        btnWallpaper = makeActionButton("WP [Y/F4]") { cycleWallpaper() }
        val btnPickMp4 = makeActionButton("MP4") { pickVideoLauncher.launch(arrayOf("video/*")) }
        val btnCursor = makeActionButton("CURSOR [RB/F8]") { toggleCursor() }
        btnHud = makeActionButton("HUD [F9]") { toggleHud() }
        val btnSearch = makeActionButton("CARI [F1]") { showSearchDialog() }
        val btnSettings = makeActionButton("MENU [START/F10]") { showSettingsDialog() }

        listOf(btnRes, btnScreenOff, btnWallpaper, btnPickMp4, btnCursor, btnHud, btnSearch, btnSettings).forEach {
            actionRow.addView(it)
        }
        scrollActions.addView(actionRow)
        col.addView(scrollActions)

        // Filter Tabs
        val filterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(4) }
        }
        tabGames = makeFilterTab("GAMES") { setFilterTab(FilterTab.GAMES) }
        tabFav = makeFilterTab("FAV") { setFilterTab(FilterTab.FAV) }
        tabAll = makeFilterTab("ALL") { setFilterTab(FilterTab.ALL) }
        filterRow.addView(tabGames)
        filterRow.addView(tabFav)
        filterRow.addView(tabAll)

        val rightHint = TextView(this).apply {
            text = "Tahan A / Enter / L3: Menu App"
            setTextColor(Color.parseColor("#888894"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            gravity = Gravity.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        filterRow.addView(rightHint)
        col.addView(filterRow)

        // App Grid Container
        val gridWrap = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }

        val spanCount = calcSpanCount(resources.configuration.screenWidthDp)
        gridLayoutManager = GridLayoutManager(this, spanCount)
        adapter = AppAdapter(
            onLaunch = { item -> launchApp(item) },
            onLongAction = { item -> showAppActionDialog(item) }
        )
        recycler = RecyclerView(this).apply {
            layoutManager = gridLayoutManager
            adapter = this@MainActivity.adapter
            descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            itemAnimator = null
            setItemViewCacheSize(24)
        }
        gridWrap.addView(recycler)

        emptyText = TextView(this).apply {
            text = "Tidak ada aplikasi di filter ini."
            setTextColor(Color.parseColor("#9A9AA8"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            gravity = Gravity.CENTER
            visibility = View.GONE
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }
        gridWrap.addView(emptyText)
        col.addView(gridWrap)

        val hints = TextView(this).apply {
            text = "[D-pad/Analog/Panah] Gerak  [A/Enter] Buka  [Select+Start/F8] Kursor  [L3+R3/F9] HUD  [Start/F10] Menu"
            setTextColor(Color.parseColor("#888894"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10f)
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(4), dp(4), dp(2))
        }
        col.addView(hints)

        root.addView(col, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))
        setContentView(root)
        updateTabStyles()
    }

    private fun calcSpanCount(widthDp: Int): Int =
        (widthDp / 140).coerceAtLeast(3).coerceAtMost(8)

    private fun makeActionButton(label: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(Color.parseColor("#F2F2F5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.DEFAULT_BOLD
            isFocusable = true
            isFocusableInTouchMode = false
            isClickable = true
            setPadding(dp(12), dp(7), dp(12), dp(7))
            background = chipBg(false)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = dp(7) }
            setOnClickListener { onClick() }
            setOnFocusChangeListener { v, focused ->
                v.background = chipBg(focused)
                (v as TextView).setTextColor(Color.parseColor(if (focused) "#FF6A00" else "#F2F2F5"))
            }
        }
    }

    private fun makeFilterTab(label: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.DEFAULT_BOLD
            isFocusable = true
            isFocusableInTouchMode = false
            isClickable = true
            setPadding(dp(12), dp(5), dp(12), dp(5))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = dp(6) }
            setOnClickListener { onClick() }
            setOnFocusChangeListener { _, _ -> updateTabStyles() }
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

    private fun updateTabStyles() {
        val activeTab = prefs.filterTab
        val pairs = listOf(
            tabGames to FilterTab.GAMES,
            tabFav to FilterTab.FAV,
            tabAll to FilterTab.ALL
        )
        pairs.forEach { (tv, tab) ->
            val selected = tab == activeTab
            val focused = tv.isFocused
            tv.setTextColor(
                Color.parseColor(
                    when {
                        selected && !focused -> "#0B0B0D"
                        focused -> "#FF6A00"
                        else -> "#C4C4D0"
                    }
                )
            )
            tv.background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(
                    Color.parseColor(
                        when {
                            focused -> "#221810"
                            selected -> "#FF6A00"
                            else -> "#AA15151B"
                        }
                    )
                )
                setStroke(
                    dp(if (focused) 2 else 1),
                    Color.parseColor(if (focused || selected) "#FF6A00" else "#2A2A34")
                )
            }
        }
    }

    private fun setFilterTab(tab: FilterTab) {
        prefs.filterTab = tab
        updateTabStyles()
        renderFilteredApps(focusFirst = false)
    }

    private fun cycleFilterTab() {
        val next = when (prefs.filterTab) {
            FilterTab.GAMES -> FilterTab.FAV
            FilterTab.FAV -> FilterTab.ALL
            FilterTab.ALL -> FilterTab.GAMES
        }
        setFilterTab(next)
        toast("Tab: ${next.label}")
    }

    private fun loadAppsAsync() {
        if (bgExecutor.isShutdown) return
        bgExecutor.execute {
            val pm = packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolves = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.queryIntentActivities(intent, 0)
                }
            }.getOrDefault(emptyList())

            val favs = prefs.favorites
            val forcedGames = prefs.forcedGames
            val lastPkg = prefs.lastLaunchedPkg
            val gameKeywords = listOf(
                "winlator", "monsterhunter", "outlanders", "mho", "mobile.legends",
                "deltaforce", "hok", "ppsspp", "aethersx", "nethersx", "dolphin",
                "retroarch", "citra", "yuzu", "sudachi", "duckstation", "vita3k",
                "moonlight", "sunshine", "chiaki", "psplay", "steam"
            )

            val list = resolves
                .mapNotNull { ri ->
                    val ai = ri.activityInfo?.applicationInfo ?: return@mapNotNull null
                    val pkg = ai.packageName
                    if (pkg == packageName) return@mapNotNull null
                    val label = runCatching { ri.loadLabel(pm)?.toString() }.getOrNull() ?: pkg
                    val icon = runCatching { ri.loadIcon(pm) }.getOrNull() ?: return@mapNotNull null
                    val lowerPkg = pkg.lowercase(Locale.US)
                    val lowerLabel = label.lowercase(Locale.US)
                    val isGame = forcedGames.contains(pkg) ||
                        ai.category == ApplicationInfo.CATEGORY_GAME ||
                        gameKeywords.any { lowerPkg.contains(it) || lowerLabel.contains(it) }
                    AppItem(
                        label = label,
                        pkg = pkg,
                        icon = icon,
                        isGame = isGame,
                        isFav = favs.contains(pkg),
                        isLast = pkg == lastPkg
                    )
                }
                .distinctBy { it.pkg }
                .sortedWith(
                    compareByDescending<AppItem> { it.isLast }
                        .thenByDescending { it.isFav }
                        .thenByDescending { it.isGame }
                        .thenBy { it.label.lowercase(Locale.US) }
                )

            uiHandler.post {
                allApps = list
                renderFilteredApps(focusFirst = true)
            }
        }
    }

    private fun refreshFlagsAndRender() {
        val favs = prefs.favorites
        val forcedGames = prefs.forcedGames
        val lastPkg = prefs.lastLaunchedPkg
        allApps = allApps
            .map {
                val baseGame = forcedGames.contains(it.pkg) || it.isGame
                it.copy(
                    isFav = favs.contains(it.pkg),
                    isGame = if (forcedGames.contains(it.pkg)) true else baseGame,
                    isLast = it.pkg == lastPkg
                )
            }
            .sortedWith(
                compareByDescending<AppItem> { it.isLast }
                    .thenByDescending { it.isFav }
                    .thenByDescending { it.isGame }
                    .thenBy { it.label.lowercase(Locale.US) }
            )
        renderFilteredApps(focusFirst = false)
    }

    private fun renderFilteredApps(focusFirst: Boolean) {
        val q = searchQuery.trim().lowercase(Locale.US)
        val tab = prefs.filterTab
        val filtered = allApps.filter { item ->
            val tabOk = when (tab) {
                FilterTab.GAMES -> item.isGame
                FilterTab.FAV -> item.isFav
                FilterTab.ALL -> true
            }
            val qOk = q.isEmpty() ||
                item.label.lowercase(Locale.US).contains(q) ||
                item.pkg.lowercase(Locale.US).contains(q)
            tabOk && qOk
        }
        adapter.submitList(filtered)
        emptyText.visibility = if (filtered.isEmpty()) View.VISIBLE else View.GONE
        emptyText.text = when {
            q.isNotEmpty() -> "Tidak ditemukan hasil untuk \"$searchQuery\"."
            tab == FilterTab.FAV -> "Belum ada favorit. Tahan A / Enter / L3 pada kartu app."
            else -> "Tidak ada aplikasi di filter ini."
        }
        if (focusFirst && filtered.isNotEmpty()) {
            recycler.post { recycler.getChildAt(0)?.requestFocus() }
        }
    }

    private fun launchApp(item: AppItem) {
        prefs.lastLaunchedPkg = item.pkg
        if (item.isGame && prefs.autoGamePerfMode && shizuku.isReady()) {
            shizuku.applyGamePerfHintAsync(item.pkg)
        }
        val launchIntent = packageManager.getLaunchIntentForPackage(item.pkg)
        if (launchIntent == null) {
            toast("Tidak bisa membuka ${item.label}")
            return
        }
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(launchIntent) }
            .onSuccess { refreshFlagsAndRender() }
            .onFailure { toast("Gagal membuka: ${it.message}") }
    }

    private fun cycleResolution() {
        if (!ensureShizuku()) return
        val next: ResProfile? = when {
            !prefs.console16x9On -> ResProfile.FHD_1080
            prefs.resProfile == ResProfile.FHD_1080 -> ResProfile.QHD_1440
            prefs.resProfile == ResProfile.QHD_1440 -> ResProfile.HD_720
            else -> null
        }
        applyProfile(next)
    }

    private fun applyProfile(profile: ResProfile?) {
        if (!ensureShizuku()) return
        shizuku.applyProfileAsync(profile) { ok, msg ->
            if (ok) {
                if (profile != null) {
                    prefs.resProfile = profile
                    prefs.console16x9On = true
                } else {
                    prefs.console16x9On = false
                }
                maybeRequestNotifPermission()
                syncSafetyNotification()
            }
            updateToggleLabels()
            toast(msg)
        }
    }

    private fun toggleScreenOff() {
        setScreenOff(!prefs.screenOffOn)
    }

    private fun setScreenOff(off: Boolean) {
        if (!ensureShizuku()) return
        shizuku.setScreenOffAsync(off) { res, msg ->
            when (res) {
                ScreenOffResult.DISPLAY_OFF -> {
                    prefs.screenOffOn = true
                    prefs.screenOffDimFallback = false
                    maybeRequestNotifPermission()
                }
                ScreenOffResult.DIM_FALLBACK -> {
                    prefs.screenOffOn = true
                    prefs.screenOffDimFallback = true
                    maybeRequestNotifPermission()
                }
                ScreenOffResult.DISPLAY_ON,
                ScreenOffResult.BRIGHTNESS_RESTORED -> {
                    prefs.screenOffOn = false
                    prefs.screenOffDimFallback = false
                }
                ScreenOffResult.FAILED -> {
                    // Keep existing state honest
                }
            }
            syncSafetyNotification()
            updateToggleLabels()
            toast(msg)
        }
    }

    private fun restoreScreenNow() {
        if (shizuku.isReady()) {
            setScreenOff(false)
        } else {
            toast("Aktifkan Shizuku untuk menyalakan layar")
        }
    }

    private fun cycleWallpaper() {
        val next = when (prefs.wpMode) {
            LiveBgView.Mode.TACTICAL -> if (prefs.videoUri != null) LiveBgView.Mode.VIDEO else LiveBgView.Mode.SYSTEM
            LiveBgView.Mode.VIDEO -> LiveBgView.Mode.SYSTEM
            LiveBgView.Mode.SYSTEM -> LiveBgView.Mode.OFF
            LiveBgView.Mode.OFF -> LiveBgView.Mode.TACTICAL
        }
        prefs.wpMode = next
        applyWallpaperMode()
        toast("Wallpaper: ${next.name}")
    }

    private fun applyWallpaperMode() {
        val mode = prefs.wpMode
        if (mode == LiveBgView.Mode.SYSTEM) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
            window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
            window.setBackgroundDrawable(ColorDrawable(Color.parseColor("#0B0B0D")))
        }
        liveBg.configure(mode, prefs.videoUri)
        updateToggleLabels()
    }

    private fun toggleCursor() {
        val svc = CursorOverlayService.instance
        if (svc != null) {
            svc.toggleCursor()
        } else {
            toast("Aktifkan 'raesuperDex' di Pengaturan Aksesibilitas")
            runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }
    }

    private fun toggleHud() {
        val svc = CursorOverlayService.instance
        if (svc != null) {
            svc.toggleHud()
            updateToggleLabels()
        } else {
            toast("Aktifkan 'raesuperDex' di Aksesibilitas untuk Mini Gaming HUD")
            runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }
    }

    private fun showSearchDialog() {
        val input = EditText(this).apply {
            setText(searchQuery)
            hint = "Ketik nama game / paket..."
            setTextColor(Color.parseColor("#F2F2F5"))
            setHintTextColor(Color.parseColor("#7A7A88"))
            setSingleLine(true)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = chipBg(true)
        }
        val dialog = buildStyledDialog("CARI APLIKASI / GAME", input)
            .setPositiveButton("BUKA / TERAPKAN") { _, _ ->
                searchQuery = input.text?.toString().orEmpty()
                renderFilteredApps(focusFirst = true)
            }
            .setNeutralButton("BERSIHKAN") { _, _ ->
                searchQuery = ""
                renderFilteredApps(focusFirst = true)
            }
            .setNegativeButton("TUTUP", null)
            .create()

        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                searchQuery = s?.toString().orEmpty()
                renderFilteredApps(focusFirst = false)
            }
            override fun afterTextChanged(s: Editable?) {}
        })
        input.setOnEditorActionListener { _, _, _ ->
            dialog.dismiss()
            val first = adapter.getItemAt(0)
            if (first != null && searchQuery.isNotBlank()) launchApp(first)
            true
        }
        styleAndShow(dialog)
        input.requestFocus()
    }

    private fun showAppActionDialog(item: AppItem) {
        val favLabel = if (item.isFav) "Hapus dari Favorit (★)" else "Tambahkan ke Favorit (★)"
        val gameLabel = if (prefs.forcedGames.contains(item.pkg)) {
            "Hapus tanda Game manual"
        } else {
            "Tandai sebagai GAME"
        }
        val options = arrayOf(
            "Buka ${item.label}",
            favLabel,
            gameLabel,
            "Info Aplikasi Android"
        )
        val dialog = buildStyledDialog(item.label, null)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> launchApp(item)
                    1 -> {
                        val added = prefs.toggleFavorite(item.pkg)
                        refreshFlagsAndRender()
                        toast(if (added) "Ditambah ke Favorit" else "Dihapus dari Favorit")
                    }
                    2 -> {
                        val added = prefs.toggleForcedGame(item.pkg)
                        loadAppsAsync()
                        toast(if (added) "Ditandai sebagai GAME" else "Tanda GAME manual dihapus")
                    }
                    3 -> {
                        runCatching {
                            startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.fromParts("package", item.pkg, null)
                                }
                            )
                        }
                    }
                }
            }
            .setNegativeButton("BATAL", null)
            .create()
        styleAndShow(dialog)
    }

    private fun showSettingsDialog() {
        val scroll = ScrollView(this)
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        scroll.addView(body)

        val dialogHolder = arrayOfNulls<AlertDialog>(1)

        fun addRow(label: String, onClick: (TextView) -> Unit) {
            val tv = makeActionButton(label) { }
            tv.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(8) }
            tv.setOnClickListener { onClick(tv) }
            body.addView(tv)
        }

        addRow("Auto 16:9 saat HDMI colok: ${onOff(prefs.auto16x9OnHdmi)}") { tv ->
            prefs.auto16x9OnHdmi = !prefs.auto16x9OnHdmi
            tv.text = "Auto 16:9 saat HDMI colok: ${onOff(prefs.auto16x9OnHdmi)}"
        }
        addRow("Auto Screen-Off saat HDMI colok: ${onOff(prefs.autoScreenOffOnHdmi)}") { tv ->
            prefs.autoScreenOffOnHdmi = !prefs.autoScreenOffOnHdmi
            tv.text = "Auto Screen-Off saat HDMI colok: ${onOff(prefs.autoScreenOffOnHdmi)}"
        }
        addRow("Auto Game Performance Mode: ${onOff(prefs.autoGamePerfMode)}") { tv ->
            prefs.autoGamePerfMode = !prefs.autoGamePerfMode
            tv.text = "Auto Game Performance Mode: ${onOff(prefs.autoGamePerfMode)}"
        }
        addRow("Preset Resolusi Default: ${prefs.resProfile.label}") { tv ->
            val next = when (prefs.resProfile) {
                ResProfile.FHD_1080 -> ResProfile.QHD_1440
                ResProfile.QHD_1440 -> ResProfile.HD_720
                ResProfile.HD_720 -> ResProfile.FHD_1080
            }
            prefs.resProfile = next
            tv.text = "Preset Resolusi Default: ${next.label}"
        }
        addRow("Posisi Mini Gaming HUD: ${prefs.hudPos.label}") { tv ->
            val next = when (prefs.hudPos) {
                HudPos.TOP_RIGHT -> HudPos.TOP_LEFT
                HudPos.TOP_LEFT -> HudPos.BOT_RIGHT
                HudPos.BOT_RIGHT -> HudPos.BOT_LEFT
                HudPos.BOT_LEFT -> HudPos.TOP_RIGHT
            }
            prefs.hudPos = next
            CursorOverlayService.instance?.refreshHudConfig()
            tv.text = "Posisi Mini Gaming HUD: ${next.label}"
        }
        addRow("Kecepatan Kursor Virtual: ${prefs.cursorSpeed.label}") { tv ->
            val next = when (prefs.cursorSpeed) {
                CursorSpeed.FINE -> CursorSpeed.MED
                CursorSpeed.MED -> CursorSpeed.FAST
                CursorSpeed.FAST -> CursorSpeed.FINE
            }
            prefs.cursorSpeed = next
            tv.text = "Kecepatan Kursor Virtual: ${next.label}"
        }
        addRow("Diagnostik Display (Cek ID INTERNAL/EXTERNAL)") {
            dialogHolder[0]?.dismiss()
            showDiagnosticsDialog()
        }
        addRow("Reset Darurat (Resolusi Bawaan + Screen ON)") {
            dialogHolder[0]?.dismiss()
            if (shizuku.isReady()) {
                applyProfile(null)
                setScreenOff(false)
            } else {
                toast("Shizuku belum aktif")
            }
            prefs.hudEnabled = false
            CursorOverlayService.instance?.refreshHudConfig()
            updateToggleLabels()
        }
        addRow("Refresh Daftar Aplikasi") {
            dialogHolder[0]?.dismiss()
            loadAppsAsync()
            toast("Daftar aplikasi disegarkan")
        }
        addRow("Buka Pengaturan Aksesibilitas") {
            dialogHolder[0]?.dismiss()
            runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }
        addRow("Buka Pengaturan Android") {
            dialogHolder[0]?.dismiss()
            runCatching { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }

        val dialog = buildStyledDialog("RAESUPERDEX v${BuildConfig.VERSION_NAME}", scroll)
            .setNegativeButton("TUTUP", null)
            .create()
        dialogHolder[0] = dialog
        styleAndShow(dialog)
    }

    private fun showDiagnosticsDialog() {
        val textView = TextView(this).apply {
            text = "Membaca status display via Shizuku..."
            setTextColor(Color.parseColor("#E8E8F0"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            typeface = Typeface.MONOSPACE
            setPadding(dp(14), dp(10), dp(14), dp(10))
        }
        val scroll = ScrollView(this).apply { addView(textView) }
        val dialog = buildStyledDialog("DIAGNOSTIK DISPLAY", scroll)
            .setPositiveButton("TUTUP", null)
            .create()
        styleAndShow(dialog)
        shizuku.fetchDisplayReportAsync { report ->
            textView.text = report
        }
    }

    private fun buildStyledDialog(title: String, customView: View?): AlertDialog.Builder {
        val titleView = TextView(this).apply {
            text = title
            setTextColor(Color.parseColor("#FF6A00"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(18), dp(16), dp(18), dp(8))
        }
        val builder = AlertDialog.Builder(this).setCustomTitle(titleView)
        if (customView != null) builder.setView(customView)
        return builder
    }

    private fun styleAndShow(dialog: AlertDialog) {
        dialog.show()
        dialog.window?.setBackgroundDrawable(GradientDrawable().apply {
            cornerRadius = dp(16).toFloat()
            setColor(Color.parseColor("#141419"))
            setStroke(dp(1), Color.parseColor("#FF6A00"))
        })
        listOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL).forEach { id ->
            dialog.getButton(id)?.apply {
                setTextColor(Color.parseColor("#FF6A00"))
                typeface = Typeface.DEFAULT_BOLD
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

    private fun hasExternalDisplay(): Boolean =
        runCatching { displayManager.displays.any { it.displayId != Display.DEFAULT_DISPLAY } }.getOrDefault(false)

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
        if (!::btnRes.isInitialized) return
        btnRes.text = if (prefs.console16x9On) "${prefs.resProfile.label} [X]" else "RES OFF [X]"
        btnScreenOff.text = if (prefs.screenOffOn) "SCREEN ON [LB/F3]" else "SCREEN OFF [LB/F3]"
        btnWallpaper.text = "WP: ${prefs.wpMode.name} [Y]"
        val hudOn = CursorOverlayService.hudActive || prefs.hudEnabled
        btnHud.text = if (hudOn) "HUD ON [F9]" else "HUD OFF [F9]"
    }

    private fun updateTelemetry() {
        val snap = TelemetryHelper.sample(this)
        telemetryText.text = snap.formatBar()
        telemetryText.setTextColor(Color.parseColor(snap.tempColorHex()))
        if (::btnHud.isInitialized) {
            val hudOn = CursorOverlayService.hudActive || prefs.hudEnabled
            btnHud.text = if (hudOn) "HUD ON [F9]" else "HUD OFF [F9]"
        }
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val ch = NotificationChannel(
            NOTIF_CHANNEL_ID,
            "raesuperDex Kontrol Cepat",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Tombol darurat untuk menyalakan layar fisik atau reset resolusi 16:9."
            setShowBadge(false)
        }
        nm.createNotificationChannel(ch)
    }

    private fun maybeRequestNotifPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            runCatching { notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }

    private fun syncSafetyNotification() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (!prefs.screenOffOn && !prefs.console16x9On) {
            runCatching { nm.cancel(NOTIF_ID) }
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val piFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val openPi = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), piFlags
        )
        val screenOnPi = PendingIntent.getBroadcast(
            this, 1, Intent(ACTION_RESTORE_SCREEN).setPackage(packageName), piFlags
        )
        val resetResPi = PendingIntent.getBroadcast(
            this, 2, Intent(ACTION_RESET_RES).setPackage(packageName), piFlags
        )

        val statusParts = mutableListOf<String>()
        if (prefs.console16x9On) statusParts.add(prefs.resProfile.label)
        if (prefs.screenOffOn) statusParts.add(if (prefs.screenOffDimFallback) "Layar Redup" else "Layar Fisik OFF")

        val notif = NotificationCompat.Builder(this, NOTIF_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_raesuperdex)
            .setContentTitle("raesuperDex Aktif")
            .setContentText(statusParts.joinToString(" • "))
            .setContentIntent(openPi)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, "SCREEN ON", screenOnPi)
            .addAction(0, "RESET RES", resetResPi)
            .build()
        runCatching { nm.notify(NOTIF_ID, notif) }
    }

    private fun registerSafetyReceiver() {
        val filter = IntentFilter().apply {
            addAction(ACTION_RESTORE_SCREEN)
            addAction(ACTION_RESET_RES)
        }
        runCatching {
            ContextCompat.registerReceiver(this, actionReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            receiverRegistered = true
        }
    }

    private fun onOff(v: Boolean): String = if (v) "ON" else "OFF"

    private fun dp(v: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics
    ).toInt()

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val NOTIF_CHANNEL_ID = "raesuperdex_quick"
        private const val NOTIF_ID = 7001
        private const val ACTION_RESTORE_SCREEN = "id.rae.superdex.ACTION_RESTORE_SCREEN"
        private const val ACTION_RESET_RES = "id.rae.superdex.ACTION_RESET_RES"
    }
}
