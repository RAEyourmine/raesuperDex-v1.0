package id.rae.superdex

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.os.SystemClock
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import kotlin.math.sin

class LiveBgView(context: Context) : FrameLayout(context) {

    enum class Mode { TACTICAL, VIDEO, SYSTEM, OFF }

    var onVideoFallback: (() -> Unit)? = null

    private var mode = Mode.TACTICAL
    private var videoUri: Uri? = null
    private var active = true
    private var videoPrepared = false

    private val tacticalView = TacticalCanvasView(context)
    private var textureView: TextureView? = null
    private var mediaPlayer: MediaPlayer? = null
    private var pendingSurface: Surface? = null

    init {
        setBackgroundColor(Color.parseColor("#0B0B0D"))
        addView(tacticalView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    fun configure(newMode: Mode, customVideoUri: Uri?) {
        mode = newMode
        videoUri = customVideoUri

        releaseVideo()
        tacticalView.visibility = View.GONE

        when (mode) {
            Mode.TACTICAL -> {
                setBackgroundColor(Color.parseColor("#0B0B0D"))
                tacticalView.visibility = View.VISIBLE
                tacticalView.setRunning(active)
            }
            Mode.VIDEO -> {
                setBackgroundColor(Color.parseColor("#0B0B0D"))
                val targetUri = videoUri
                if (targetUri != null) {
                    setupVideoView(targetUri)
                } else {
                    fallbackToTactical()
                }
            }
            Mode.SYSTEM -> {
                tacticalView.setRunning(false)
                setBackgroundColor(Color.TRANSPARENT)
            }
            Mode.OFF -> {
                tacticalView.setRunning(false)
                setBackgroundColor(Color.parseColor("#0B0B0D"))
            }
        }
    }

    fun pauseRender() {
        active = false
        tacticalView.setRunning(false)
        if (videoPrepared) {
            runCatching {
                mediaPlayer?.takeIf { it.isPlaying }?.pause()
            }
        }
    }

    fun resumeRender() {
        active = true
        if (mode == Mode.TACTICAL) {
            tacticalView.setRunning(true)
        } else if (mode == Mode.VIDEO && videoPrepared) {
            runCatching {
                mediaPlayer?.start()
            }
        }
    }

    private fun fallbackToTactical() {
        releaseVideo()
        mode = Mode.TACTICAL
        videoUri = null
        setBackgroundColor(Color.parseColor("#0B0B0D"))
        tacticalView.visibility = View.VISIBLE
        tacticalView.setRunning(active)
        onVideoFallback?.invoke()
    }

    private fun setupVideoView(uri: Uri) {
        val tv = TextureView(context)
        textureView = tv
        tv.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                startMediaPlayer(st, uri)
            }
            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                releaseMediaPlayerOnly()
                return true
            }
            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
        }
        addView(tv, 0, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    private fun startMediaPlayer(st: SurfaceTexture, uri: Uri) {
        releaseMediaPlayerOnly()
        val surf = Surface(st)
        pendingSurface = surf
        try {
            val mp = MediaPlayer()
            mediaPlayer = mp
            videoPrepared = false
            mp.setDataSource(context, uri)
            mp.setSurface(surf)
            mp.isLooping = true
            mp.setVolume(0f, 0f)
            mp.setOnPreparedListener {
                videoPrepared = true
                runCatching {
                    it.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING)
                }
                if (active) runCatching { it.start() }
            }
            mp.setOnErrorListener { _, _, _ ->
                videoPrepared = false
                post { fallbackToTactical() }
                true
            }
            mp.prepareAsync()
        } catch (_: Throwable) {
            videoPrepared = false
            post { fallbackToTactical() }
        }
    }

    private fun releaseMediaPlayerOnly() {
        videoPrepared = false
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        runCatching { pendingSurface?.release() }
        pendingSurface = null
    }

    private fun releaseVideo() {
        releaseMediaPlayerOnly()
        textureView?.let { removeView(it) }
        textureView = null
    }

    override fun onDetachedFromWindow() {
        pauseRender()
        releaseVideo()
        super.onDetachedFromWindow()
    }

    private class TacticalCanvasView(context: Context) : View(context) {
        private var running = true
        private var tick = 0f
        private var lastFrameMs = 0L

        private val gridPaint = Paint().apply {
            color = Color.parseColor("#181822")
            strokeWidth = 1.5f
            style = Paint.Style.STROKE
        }
        private val horizonPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val emberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val emberX = FloatArray(16) { (it * 0.064f + 0.03f) % 1f }
        private val emberY = FloatArray(16) { (it * 0.137f) % 1f }
        private val emberSpeed = FloatArray(16) { 0.035f + (it % 4) * 0.018f }
        private val emberSize = FloatArray(16) { 2.4f + (it % 3) * 1.4f }
        private val emberAlpha = IntArray(16) { (65 + (it % 5) * 24).coerceAtMost(175) }

        fun setRunning(value: Boolean) {
            val changed = running != value
            running = value
            if (running && changed) {
                lastFrameMs = SystemClock.uptimeMillis()
                postInvalidateOnAnimation()
            }
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            if (w > 0 && h > 0) {
                horizonPaint.shader = RadialGradient(
                    w * 0.5f,
                    h * 1.05f,
                    w * 0.65f,
                    Color.argb(38, 255, 106, 0),
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP
                )
            }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            val now = SystemClock.uptimeMillis()
            val rawDt = if (lastFrameMs == 0L) 0.033f else (now - lastFrameMs) / 1000f
            val dt = rawDt.coerceIn(0f, 0.1f)
            lastFrameMs = now
            tick += dt

            if (horizonPaint.shader != null) canvas.drawRect(0f, 0f, w, h, horizonPaint)

            val step = (w / 14f).coerceAtLeast(64f)
            val offset = (tick * 18f) % step
            var x = offset - step
            while (x < w + step) {
                canvas.drawLine(x, 0f, x, h, gridPaint)
                x += step
            }
            var y = (offset * 0.5f) - step
            while (y < h + step) {
                canvas.drawLine(0f, y, w, y, gridPaint)
                y += step
            }

            for (i in emberX.indices) {
                emberY[i] -= emberSpeed[i] * dt
                if (emberY[i] < -0.02f) emberY[i] = 1.02f
                val sway = sin((tick * 1.4f) + i) * 10f
                emberPaint.color = Color.argb(emberAlpha[i], 255, 106, 0)
                canvas.drawCircle(emberX[i] * w + sway, emberY[i] * h, emberSize[i], emberPaint)
            }

            if (running) {
                // Cap redraw around ~30 FPS to cut idle GPU/battery load on 60/120Hz displays.
                postInvalidateDelayed(33L)
            }
        }
    }
}
