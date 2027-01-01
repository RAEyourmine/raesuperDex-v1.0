package id.rae.superdex

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast

class CursorOverlayService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: CursorOverlayService? = null
            private set

        @Volatile
        var cursorActive: Boolean = false
            private set
    }

    private lateinit var wm: WindowManager
    private var cursorView: View? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private val handler = Handler(Looper.getMainLooper())

    private var screenW = 1920
    private var screenH = 1080
    private var cursorX = 960f
    private var cursorY = 540f
    private var dirX = 0
    private var dirY = 0
    private var selectDown = false
    private var startDown = false

    private val moveRunnable = object : Runnable {
        override fun run() {
            if (!cursorActive || (dirX == 0 && dirY == 0)) return
            cursorX = (cursorX + dirX * 14f).coerceIn(0f, screenW.toFloat() - 1f)
            cursorY = (cursorY + dirY * 14f).coerceIn(0f, screenH.toFloat() - 1f)
            updateCursorPosition()
            handler.postDelayed(this, 16L)
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        refreshBounds()
        createCursorView()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        refreshBounds()
        cursorX = cursorX.coerceIn(0f, screenW.toFloat() - 1f)
        cursorY = cursorY.coerceIn(0f, screenH.toFloat() - 1f)
        updateCursorPosition()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {
        setCursorActive(false)
    }

    override fun onDestroy() {
        handler.removeCallbacks(moveRunnable)
        cursorView?.let {
            try {
                wm.removeView(it)
            } catch (_: Throwable) {
            }
        }
        cursorView = null
        cursorActive = false
        instance = null
        super.onDestroy()
    }

    fun toggleCursor() {
        setCursorActive(!cursorActive)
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
            Toast.makeText(this, "Kursor Virtual: ON (D-pad/Panah, A/Enter klik, B/Esc keluar)", Toast.LENGTH_SHORT).show()
        } else {
            cursorView?.visibility = View.GONE
            Toast.makeText(this, "Kursor Virtual: OFF", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        val isDown = event.action == KeyEvent.ACTION_DOWN

        if (code == KeyEvent.KEYCODE_F8 && isDown && event.repeatCount == 0) {
            toggleCursor()
            return true
        }
        if (code == KeyEvent.KEYCODE_BUTTON_SELECT) {
            selectDown = isDown
            if (isDown && startDown && event.repeatCount == 0) {
                toggleCursor()
                return true
            }
        }
        if (code == KeyEvent.KEYCODE_BUTTON_START) {
            startDown = isDown
            if (isDown && selectDown && event.repeatCount == 0) {
                toggleCursor()
                return true
            }
        }

        if (!cursorActive) return false

        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> {
                dirX = if (isDown) -1 else if (dirX == -1) 0 else dirX
                syncMoveLoop()
                return true
            }
            KeyEvent.KEYCODE_DPAD_RIGHT -> {
                dirX = if (isDown) 1 else if (dirX == 1) 0 else dirX
                syncMoveLoop()
                return true
            }
            KeyEvent.KEYCODE_DPAD_UP -> {
                dirY = if (isDown) -1 else if (dirY == -1) 0 else dirY
                syncMoveLoop()
                return true
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                dirY = if (isDown) 1 else if (dirY == 1) 0 else dirY
                syncMoveLoop()
                return true
            }
            KeyEvent.KEYCODE_BUTTON_A,
            KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                if (isDown && event.repeatCount == 0) performTap(cursorX, cursorY)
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

    private fun syncMoveLoop() {
        handler.removeCallbacks(moveRunnable)
        if (dirX != 0 || dirY != 0) {
            handler.post(moveRunnable)
        }
    }

    private fun performTap(x: Float, y: Float) {
        val path = Path().apply {
            moveTo(x, y)
            lineTo(x + 0.5f, y)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 35L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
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
        val sizePx = (22 * resources.displayMetrics.density).toInt()
        val view = View(this).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.argb(210, 255, 106, 0))
                setStroke((2 * resources.displayMetrics.density).toInt(), Color.WHITE)
            }
            visibility = View.GONE
        }
        val lp = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }
        cursorView = view
        layoutParams = lp
        try {
            wm.addView(view, lp)
        } catch (_: Throwable) {
            cursorView = null
        }
    }

    private fun updateCursorPosition() {
        val v = cursorView ?: return
        val lp = layoutParams ?: return
        val half = lp.width / 2
        lp.x = (cursorX - half).toInt()
        lp.y = (cursorY - half).toInt()
        try {
            wm.updateViewLayout(v, lp)
        } catch (_: Throwable) {
        }
    }
}
