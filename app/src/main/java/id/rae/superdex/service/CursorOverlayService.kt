package id.rae.superdex.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import id.rae.superdex.R
import id.rae.superdex.shizuku.ShizukuBridge
import id.rae.superdex.util.TelemetryHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

class CursorOverlayService : Service() {

    companion object {
        const val ACTION_TOGGLE_HUD = "id.rae.superdex.ACTION_TOGGLE_HUD"
        const val ACTION_TOGGLE_CURSOR = "id.rae.superdex.ACTION_TOGGLE_CURSOR"
        const val ACTION_RESET_CURSOR = "id.rae.superdex.ACTION_RESET_CURSOR"
        private const val CHANNEL_ID = "rae_superdex_hud_channel"
        private const val NOTIF_ID = 2101

        private val _hudEnabled = MutableStateFlow(false)
        val hudEnabled: StateFlow<Boolean> = _hudEnabled.asStateFlow()

        private val _cursorEnabled = MutableStateFlow(false)
        val cursorEnabled: StateFlow<Boolean> = _cursorEnabled.asStateFlow()

        fun startCommand(context: Context, action: String) {
            if (!Settings.canDrawOverlays(context)) return
            val intent = Intent(context, CursorOverlayService::class.java).apply {
                this.action = action
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var windowManager: WindowManager? = null
    private var hudView: View? = null
    private var hudTextView: TextView? = null
    private var hudParams: WindowManager.LayoutParams? = null
    private var telemetryJob: Job? = null

    private var cursorView: View? = null
    private var cursorParams: WindowManager.LayoutParams? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
        val notification = buildNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIF_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIF_ID, notification)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        when (intent?.action) {
            ACTION_TOGGLE_HUD -> {
                if (_hudEnabled.value) removeHudOverlay() else showHudOverlay()
            }
            ACTION_TOGGLE_CURSOR -> {
                if (_cursorEnabled.value) removeCursorOverlay() else showCursorOverlay()
            }
            ACTION_RESET_CURSOR -> {
                resetCursorToCenter()
            }
        }

        if (!_hudEnabled.value && !_cursorEnabled.value) {
            stopSelf()
        }
        return START_STICKY
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showHudOverlay() {
        if (hudView != null) return

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(24, 12, 24, 12)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#E6101217"))
                cornerRadius = 24f
                setStroke(2, Color.parseColor("#FFFF6B00"))
            }
        }

        val dot = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(14, 14).apply {
                marginEnd = 14
            }
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#FF00E5A0"))
            }
        }

        val label = TextView(this).apply {
            setTextColor(Color.parseColor("#FFF3F4F6"))
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            text = "HUD INIT..."
        }

        container.addView(dot)
        container.addView(label)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 36
            y = 28
        }

        var initialX = 0
        var initialY = 0
        var initialTouchX = 0f
        var initialTouchY = 0f

        container.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = (initialX - (event.rawX - initialTouchX)).toInt().coerceAtLeast(8)
                    params.y = (initialY + (event.rawY - initialTouchY)).toInt().coerceAtLeast(8)
                    try {
                        windowManager?.updateViewLayout(container, params)
                    } catch (_: Exception) {
                    }
                    true
                }
                else -> false
            }
        }

        try {
            windowManager?.addView(container, params)
            hudView = container
            hudTextView = label
            hudParams = params
            _hudEnabled.value = true
            startTelemetryLoop()
        } catch (_: Exception) {
        }
    }

    private fun startTelemetryLoop() {
        telemetryJob?.cancel()
        telemetryJob = serviceScope.launch {
            while (isActive && _hudEnabled.value) {
                val stats = TelemetryHelper.readTelemetry(applicationContext)
                val socStr = if (stats.socTempC > 0f) {
                    String.format(Locale.US, "%.1f°C", stats.socTempC)
                } else {
                    String.format(Locale.US, "BAT %.1f°C", stats.batteryTempC)
                }
                val wattStr = String.format(Locale.US, "%.1fW", stats.powerWatts)
                val ramFree = (stats.ramTotalGb - stats.ramUsedGb).coerceAtLeast(0f)
                val ramStr = String.format(Locale.US, "%.1fG", ramFree)
                hudTextView?.text = "DEX HUD │ $socStr │ $wattStr │ FREE $ramStr"
                delay(1500L)
            }
        }
    }

    private fun removeHudOverlay() {
        telemetryJob?.cancel()
        hudView?.let { view ->
            try {
                windowManager?.removeView(view)
            } catch (_: Exception) {
            }
        }
        hudView = null
        hudTextView = null
        hudParams = null
        _hudEnabled.value = false
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showCursorOverlay() {
        if (cursorView != null) return

        val pointer = ImageView(this).apply {
            setImageResource(R.drawable.ic_tactical_cursor)
            setPadding(4, 4, 4, 4)
        }

        val dm = resources.displayMetrics
        val params = WindowManager.LayoutParams(
            64,
            64,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (dm.widthPixels / 2).coerceAtLeast(100)
            y = (dm.heightPixels / 2).coerceAtLeast(100)
        }

        var startX = 0
        var startY = 0
        var downX = 0f
        var downY = 0f
        var moved = false

        pointer.setOnTouchListener { _, event ->
            val maxW = (resources.displayMetrics.widthPixels - 64).coerceAtLeast(100)
            val maxH = (resources.displayMetrics.heightPixels - 64).coerceAtLeast(100)

            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = params.x
                    startY = params.y
                    downX = event.rawX
                    downY = event.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (dx * dx + dy * dy > 25f) moved = true
                    // Anti-stuck clamping keeps cursor strictly inside visible bounds
                    params.x = (startX + dx).toInt().coerceIn(8, maxW - 8)
                    params.y = (startY + dy).toInt().coerceIn(8, maxH - 8)
                    try {
                        windowManager?.updateViewLayout(pointer, params)
                    } catch (_: Exception) {
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        ShizukuBridge.injectTap(params.x + 8f, params.y + 8f)
                    }
                    true
                }
                else -> false
            }
        }

        try {
            windowManager?.addView(pointer, params)
            cursorView = pointer
            cursorParams = params
            _cursorEnabled.value = true
        } catch (_: Exception) {
        }
    }

    private fun resetCursorToCenter() {
        val pointer = cursorView ?: return
        val params = cursorParams ?: return
        val dm = resources.displayMetrics
        params.x = (dm.widthPixels / 2).coerceAtLeast(100)
        params.y = (dm.heightPixels / 2).coerceAtLeast(100)
        try {
            windowManager?.updateViewLayout(pointer, params)
        } catch (_: Exception) {
        }
    }

    private fun removeCursorOverlay() {
        cursorView?.let { view ->
            try {
                windowManager?.removeView(view)
            } catch (_: Exception) {
            }
        }
        cursorView = null
        cursorParams = null
        _cursorEnabled.value = false
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "raesuperDex Overlay & HUD",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Menjaga Gaming HUD dan Kursor Virtual DeX tetap aktif"
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("raesuperDex v2.1 Active")
            .setContentText("Gaming HUD & Virtual Cursor siap di mode DeX")
            .setSmallIcon(R.drawable.ic_tactical_cursor)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        removeHudOverlay()
        removeCursorOverlay()
        serviceScope.cancel()
        super.onDestroy()
    }
}
