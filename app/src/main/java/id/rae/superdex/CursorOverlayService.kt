package id.rae.superdex

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.TextView
import android.widget.Toast

class CursorOverlayService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: CursorOverlayService? = null
            private set

        @Volatile
        var cursorActive: Boolean = false
            private set

        @Volatile
        var hudActive: Boolean = false
            private set
    }

    private lateinit var wm: WindowManager
    private lateinit var prefs: RaePrefs
    private var cursorView: View? = null
    private var cursorLp: WindowManager.LayoutParams? = null
    private var hudView: TextView? = null
    private var hudLp: WindowManager.LayoutParams? = null

    private val handler = Handler(Looper.getMainLooper())

    private var screenW = 1920
    private var screenH = 1080
    private var cursorX = 960f
    private var cursorY = 540f
    private var dirX = 0
    private var dirY = 0
    private var moveStartedAt = 0L

    // Chord tracking with strict timeout so buttons never stay stuck
    private var selectDownAt = 0L
    private var startDownAt = 0L
    private var l3DownAt = 0L
    private var r3DownAt = 0L
    private val chordWindowMs = 600L

    private val moveRunnable = object : Runnable {
        override fun run() {
            if (!cursorActive || (dirX == 0 && dirY == 0)) return
            val speed = prefs.cursorSpeed
            val heldMs = (SystemClock.uptimeMillis() - moveStartedAt).coerceAtLeast(0L)
            val accel = (heldMs / 350f).coerceIn(0f, 1f)
            val scale = (screenW / 1920f).coerceIn(0.65f, 1.5f)
            val step = (speed.basePx + (speed.maxPx - speed.basePx) * accel) * scale

            cursorX = (cursorX + dirX * step).coerceIn(1f, (screenW - 2).toFloat().coerceAtLeast(1f))
            cursorY = (cursorY + dirY * step).coerceIn(1f, (screenH - 2).toFloat().coerceAtLeast(1f))
            updateCursorPosition()
            handler.postDelayed(this, 16L)
        }
    }

    private val hudRunnable = object : Runnable {
        override fun run() {
            if (!hudActive) return
            updateHudText()
            handler.postDelayed(this, 2000L)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        prefs = RaePrefs(this)
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        refreshBounds()
        createCursorView()
        createHudView()
        if (prefs.hudEnabled) {
            setHudActive(true, silent = true)
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        refreshBounds()
        cursorX = cursorX.coerceIn(1f, (screenW - 2).toFloat().coerceAtLeast(1f))
        cursorY = cursorY.coerceIn(1f, (screenH - 2).toFloat().coerceAtLeast(1f))
        updateCursorPosition()
        applyHudPosition()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Clear any potentially missed UP state across window transitions
        if (event?.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            selectDownAt = 0L
            startDownAt = 0L
            l3DownAt = 0L
            r3DownAt = 0L
        }
    }

    override fun onInterrupt() {
        setCursorActive(false)
        setHudActive(false, silent = true)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        cursorView?.let { runCatching { wm.removeView(it) } }
        hudView?.let { runCatching { wm.removeView(it) } }
        cursorView = null
        hudView = null
        cursorActive = false
        hudActive = false
        instance = null
        super.onDestroy()
    }

    fun toggleCursor() {
        setCursorActive(!cursorActive)
    }

    fun toggleHud() {
        setHudActive(!hudActive, silent = false)
    }

    fun refreshHudConfig() {
        applyHudPosition()
        if (hudActive != prefs.hudEnabled) {
            setHudActive(prefs.hudEnabled, silent = true)
        } else if (hudActive) {
            updateHudText()
        }
    }

    private fun setCursorActive(active: Boolean) {
        cursorActive = active
        dirX = 0
        dirY = 0
        handler.removeCallbacks(moveRunnable)
        if (active) {
            refreshBounds()
            cursorX = screenW / 2f
            cursorY = screenH / 2f
            updateCursorPosition()
            cursorView?.visibility = View.VISIBLE
            toast("Kursor: ON (${prefs.cursorSpeed.label}) • D-pad/Panah | A/Enter klik | LB/RB scroll | X speed | Y back | B/Esc tutup")
        } else {
            cursorView?.visibility = View.GONE
            toast("Kursor: OFF")
        }
    }

    private fun setHudActive(active: Boolean, silent: Boolean) {
        hudActive = active
        prefs.hudEnabled = active
        handler.removeCallbacks(hudRunnable)
        if (active) {
            applyHudPosition()
            hudView?.visibility = View.VISIBLE
            updateHudText()
            handler.postDelayed(hudRunnable, 2000L)
            if (!silent) toast("Gaming HUD: ON")
        } else {
            hudView?.visibility = View.GONE
            if (!silent) toast("Gaming HUD: OFF")
        }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        val isDown = event.action == KeyEvent.ACTION_DOWN
        val isUpOrCancel = event.action == KeyEvent.ACTION_UP || event.action == KeyEvent.ACTION_CANCEL
        val now = SystemClock.uptimeMillis()

        // Global keyboard toggles (zero cost)
        if (isDown && event.repeatCount == 0) {
            if (code == KeyEvent.KEYCODE_F8) {
                toggleCursor()
                return true
            }
            if (code == KeyEvent.KEYCODE_F9) {
                toggleHud()
                return true
            }
        }

        // Gamepad chord: Select + Start -> Virtual Cursor
        if (code == KeyEvent.KEYCODE_BUTTON_SELECT) {
            if (isDown && event.repeatCount == 0) {
                selectDownAt = now
                if (startDownAt > 0L && now - startDownAt <= chordWindowMs) {
                    selectDownAt = 0L
                    startDownAt = 0L
                    toggleCursor()
                    return true
                }
            } else if (isUpOrCancel) {
                selectDownAt = 0L
            }
        } else if (code == KeyEvent.KEYCODE_BUTTON_START) {
            if (isDown && event.repeatCount == 0) {
                startDownAt = now
                if (selectDownAt > 0L && now - selectDownAt <= chordWindowMs) {
                    selectDownAt = 0L
                    startDownAt = 0L
                    toggleCursor()
                    return true
                }
            } else if (isUpOrCancel) {
                startDownAt = 0L
            }
        } else if (code == KeyEvent.KEYCODE_BUTTON_THUMBL) {
            // Gamepad chord: L3 + R3 -> Gaming HUD
            if (isDown && event.repeatCount == 0) {
                l3DownAt = now
                if (r3DownAt > 0L && now - r3DownAt <= chordWindowMs) {
                    l3DownAt = 0L
                    r3DownAt = 0L
                    toggleHud()
                    return true
                }
            } else if (isUpOrCancel) {
                l3DownAt = 0L
            }
        } else if (code == KeyEvent.KEYCODE_BUTTON_THUMBR) {
            if (isDown && event.repeatCount == 0) {
                r3DownAt = now
                if (l3DownAt > 0L && now - l3DownAt <= chordWindowMs) {
                    l3DownAt = 0L
                    r3DownAt = 0L
                    toggleHud()
                    return true
                }
            } else if (isUpOrCancel) {
                r3DownAt = 0L
            }
        }

        // Fast zero-latency passthrough when cursor is OFF
        if (!cursorActive) return false

        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                val prev = dirX
                dirX = if (isDown) -1 else if (dirX == -1) 0 else dirX
                syncMoveLoop(prev != dirX)
                return true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                val prev = dirX
                dirX = if (isDown) 1 else if (dirX == 1) 0 else dirX
                syncMoveLoop(prev != dirX)
                return true
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                val prev = dirY
                dirY = if (isDown) -1 else if (dirY == -1) 0 else dirY
                syncMoveLoop(prev != dirY)
                return true
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                val prev = dirY
                dirY = if (isDown) 1 else if (dirY == 1) 0 else dirY
                syncMoveLoop(prev != dirY)
                return true
            }
            KeyEvent.KEYCODE_BUTTON_A,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (isDown && event.repeatCount == 0) performTap(cursorX, cursorY)
                return true
            }
            KeyEvent.KEYCODE_BUTTON_L1,
            KeyEvent.KEYCODE_PAGE_UP -> {
                if (isDown && event.repeatCount == 0) performScroll(scrollDown = false)
                return true
            }
            KeyEvent.KEYCODE_BUTTON_R1,
            KeyEvent.KEYCODE_PAGE_DOWN -> {
                if (isDown && event.repeatCount == 0) performScroll(scrollDown = true)
                return true
            }
            KeyEvent.KEYCODE_BUTTON_X,
            KeyEvent.KEYCODE_SHIFT_LEFT,
            KeyEvent.KEYCODE_SHIFT_RIGHT -> {
                if (isDown && event.repeatCount == 0) cycleSpeed()
                return true
            }
            KeyEvent.KEYCODE_BUTTON_Y -> {
                if (isDown && event.repeatCount == 0) {
                    runCatching { performGlobalAction(GLOBAL_ACTION_BACK) }
                }
                return true
            }
            KeyEvent.KEYCODE_BUTTON_B,
            KeyEvent.KEYCODE_ESCAPE -> {
                if (isDown && event.repeatCount == 0) setCursorActive(false)
                return true
            }
        }
        return false
    }

    private fun cycleSpeed() {
        val next = when (prefs.cursorSpeed) {
            CursorSpeed.FINE -> CursorSpeed.MED
            CursorSpeed.MED -> CursorSpeed.FAST
            CursorSpeed.FAST -> CursorSpeed.FINE
        }
        prefs.cursorSpeed = next
        toast("Kecepatan Kursor: ${next.label}")
    }

    private fun syncMoveLoop(directionChanged: Boolean) {
        if (dirX == 0 && dirY == 0) {
            handler.removeCallbacks(moveRunnable)
            return
        }
        if (directionChanged) {
            moveStartedAt = SystemClock.uptimeMillis()
        }
        handler.removeCallbacks(moveRunnable)
        handler.post(moveRunnable)
    }

    private fun performTap(x: Float, y: Float) {
        runCatching {
            val safeX = x.coerceIn(1f, (screenW - 2).toFloat().coerceAtLeast(1f))
            val safeY = y.coerceIn(1f, (screenH - 2).toFloat().coerceAtLeast(1f))
            val path = Path().apply {
                moveTo(safeX, safeY)
                lineTo(safeX + 0.5f, safeY)
            }
            val stroke = GestureDescription.StrokeDescription(path, 0L, 35L)
            dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
        }
    }

    private fun performScroll(scrollDown: Boolean) {
        runCatching {
            val x = cursorX.coerceIn(10f, (screenW - 10).toFloat().coerceAtLeast(10f))
            val delta = (screenH * 0.28f).coerceAtLeast(140f)
            val startY = cursorY.coerceIn(delta * 0.5f, (screenH - delta * 0.5f).coerceAtLeast(delta * 0.5f))
            val endY = if (scrollDown) {
                (startY - delta).coerceAtLeast(10f)
            } else {
                (startY + delta).coerceAtMost((screenH - 10).toFloat())
            }
            if (kotlin.math.abs(endY - startY) < 10f) return
            val path = Path().apply {
                moveTo(x, startY)
                lineTo(x, endY)
            }
            val stroke = GestureDescription.StrokeDescription(path, 0L, 180L)
            dispatchGesture(GestureDescription.Builder().addStroke(stroke).build(), null, null)
        }
    }

    private fun refreshBounds() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = wm.currentWindowMetrics.bounds
            screenW = b.width().coerceAtLeast(1)
            screenH = b.height().coerceAtLeast(1)
        } else {
            val pt = Point()
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealSize(pt)
            screenW = pt.x.coerceAtLeast(1)
            screenH = pt.y.coerceAtLeast(1)
        }
    }

    private fun createCursorView() {
        val sizePx = dp(24)
        val view = CursorPointerView(this).apply {
            visibility = View.GONE
        }
        val lp = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        cursorView = view
        cursorLp = lp
        runCatching { wm.addView(view, lp) }.onFailure { cursorView = null }
    }

    private fun createHudView() {
        val view = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#F2F2F5"))
            setPadding(dp(10), dp(4), dp(10), dp(4))
            background = GradientDrawable().apply {
                cornerRadius = dp(8).toFloat()
                setColor(Color.argb(190, 11, 11, 13))
                setStroke(dp(1), Color.argb(190, 255, 106, 0))
            }
            visibility = View.GONE
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            x = dp(12)
            y = dp(24)
            gravity = hudGravity(prefs.hudPos)
        }
        hudView = view
        hudLp = lp
        runCatching { wm.addView(view, lp) }.onFailure { hudView = null }
    }

    private fun applyHudPosition() {
        val v = hudView ?: return
        val lp = hudLp ?: return
        lp.gravity = hudGravity(prefs.hudPos)
        lp.x = dp(12)
        lp.y = dp(24)
        runCatching { wm.updateViewLayout(v, lp) }
    }

    private fun hudGravity(pos: HudPos): Int = when (pos) {
        HudPos.TOP_RIGHT -> Gravity.TOP or Gravity.END
        HudPos.TOP_LEFT -> Gravity.TOP or Gravity.START
        HudPos.BOT_RIGHT -> Gravity.BOTTOM or Gravity.END
        HudPos.BOT_LEFT -> Gravity.BOTTOM or Gravity.START
    }

    private fun updateHudText() {
        val tv = hudView ?: return
        val snap = TelemetryHelper.sample(this)
        tv.text = snap.formatHud()
        tv.setTextColor(Color.parseColor(snap.tempColorHex()))
    }

    private fun updateCursorPosition() {
        val v = cursorView ?: return
        val lp = cursorLp ?: return
        // Tip of arrow sits exactly at top-left (cursorX, cursorY)
        lp.x = cursorX.toInt()
        lp.y = cursorY.toInt()
        runCatching { wm.updateViewLayout(v, lp) }
    }

    private fun dp(v: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics
    ).toInt()

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private class CursorPointerView(context: Context) : View(context) {
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FF6A00")
            style = Paint.Style.FILL
        }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = 3f
            strokeJoin = Paint.Join.ROUND
        }
        private val arrowPath = Path()

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            val wf = w.toFloat()
            val hf = h.toFloat()
            arrowPath.reset()
            arrowPath.moveTo(1.5f, 1.5f)
            arrowPath.lineTo(1.5f, hf * 0.80f)
            arrowPath.lineTo(wf * 0.30f, hf * 0.58f)
            arrowPath.lineTo(wf * 0.52f, hf * 0.90f)
            arrowPath.lineTo(wf * 0.66f, hf * 0.82f)
            arrowPath.lineTo(wf * 0.44f, hf * 0.50f)
            arrowPath.lineTo(wf * 0.80f, hf * 0.48f)
            arrowPath.close()
        }

        override fun onDraw(canvas: Canvas) {
            canvas.drawPath(arrowPath, fillPaint)
            canvas.drawPath(arrowPath, strokePaint)
        }
    }
}
