package id.rae.superdex

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.net.Uri
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import kotlin.math.sin

class LiveBgView(context: Context) : FrameLayout(context) {

    enum class Mode { TACTICAL, VIDEO, SYSTEM, OFF }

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
                if (videoUri != null) {
                    setupVideoView(videoUri!!)
                } else {
                    mode = Mode.TACTICAL
                    tacticalView.visibility = View.VISIBLE
                    tacticalView.setRunning(active)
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
            try {
                mediaPlayer?.takeIf { it.isPlaying }?.pause()
            } catch (_: Throwable) {
            }
        }
    }

    fun resumeRender() {
        active = true
        if (mode == Mode.TACTICAL) {
            tacticalView.setRunning(true)
        } else if (mode == Mode.VIDEO && videoPrepared) {
            try {
                mediaPlayer?.start()
            } catch (_: Throwable) {
            }
        }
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
            mp.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING)
            mp.setOnPreparedListener {
                videoPrepared = true
                if (active) it.start()
            }
            mp.setOnErrorListener { _, _, _ ->
                videoPrepared = false
                post { configure(Mode.TACTICAL, null) }
                true
            }
            mp.prepareAsync()
        } catch (_: Throwable) {
            videoPrepared = false
            configure(Mode.TACTICAL, null)
        }
    }

    private fun releaseMediaPlayerOnly() {
        videoPrepared = false
        try {
            mediaPlayer?.stop()
        } catch (_: Throwable) {
        }
        try {
            mediaPlayer?.release()
        } catch (_: Throwable) {
        }
        mediaPlayer = null
        try {
            pendingSurface?.release()
        } catch (_: Throwable) {
        }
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

        private val gridPaint = Paint().apply {
            color = Color.parseColor("#181820")
            strokeWidth = 1.5f
            style = Paint.Style.STROKE
        }
        private val emberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val emberX = FloatArray(18) { (it * 0.057f + 0.03f) % 1f }
        private val emberY = FloatArray(18) { (it * 0.131f) % 1f }
        private val emberSpeed = FloatArray(18) { 0.0009f + (it % 4) * 0.00045f }
        private val emberSize = FloatArray(18) { 2.5f + (it % 3) * 1.4f }

        fun setRunning(value: Boolean) {
            val changed = running != value
            running = value
            if (running && changed) postInvalidateOnAnimation()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            val step = (w / 14f).coerceAtLeast(60f)
            val offset = (tick * 0.6f) % step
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
                emberY[i] -= emberSpeed[i]
                if (emberY[i] < -0.02f) emberY[i] = 1.02f
                val sway = sin((tick * 0.03f) + i) * 10f
                val alpha = (70 + (i % 5) * 24).coerceAtMost(180)
                emberPaint.color = Color.argb(alpha, 255, 106, 0)
                canvas.drawCircle(emberX[i] * w + sway, emberY[i] * h, emberSize[i], emberPaint)
            }

            if (running) {
                tick += 1f
                postInvalidateOnAnimation()
            }
        }
    }
}
