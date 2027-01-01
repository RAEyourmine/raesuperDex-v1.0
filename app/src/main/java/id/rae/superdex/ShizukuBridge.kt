package id.rae.superdex

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.DeadObjectException
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import rikka.shizuku.Shizuku
import java.util.concurrent.Executors

enum class ScreenOffResult {
    DISPLAY_OFF,
    DISPLAY_ON,
    DIM_FALLBACK,
    BRIGHTNESS_RESTORED,
    FAILED
}

class ShizukuBridge(
    private val context: Context,
    private val prefs: RaePrefs,
    private val onStateChanged: () -> Unit
) {
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pkgRegex = Regex("^[a-zA-Z0-9._]+$")
    private val sizeRegex = Regex("^\\d{3,4}x\\d{3,4}$")

    @Volatile
    private var service: IRaeService? = null
    @Volatile
    private var bound = false
    @Volatile
    private var bindStartedAt = 0L

    private val args by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(context.packageName, RaeUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("rae_service")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            service = if (binder != null && binder.pingBinder()) {
                IRaeService.Stub.asInterface(binder)
            } else null
            bound = service != null
            bindStartedAt = 0L
            mainHandler.post { onStateChanged() }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            bound = false
            bindStartedAt = 0L
            mainHandler.post { onStateChanged() }
        }
    }

    private val binderListener = Shizuku.OnBinderReceivedListener {
        if (hasPermission()) bindService(force = false)
        mainHandler.post { onStateChanged() }
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        service = null
        bound = false
        bindStartedAt = 0L
        mainHandler.post { onStateChanged() }
    }

    private val permissionListener = Shizuku.OnRequestPermissionResultListener { _, result ->
        if (result == PackageManager.PERMISSION_GRANTED) bindService(force = true)
        mainHandler.post { onStateChanged() }
    }

    fun init() {
        runCatching {
            Shizuku.addBinderReceivedListenerSticky(binderListener)
            Shizuku.addBinderDeadListener(binderDeadListener)
            Shizuku.addRequestPermissionResultListener(permissionListener)
            if (isAvailable() && hasPermission()) {
                bindService(force = false)
            }
        }
    }

    fun release() {
        runCatching {
            Shizuku.removeBinderReceivedListener(binderListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
            Shizuku.removeRequestPermissionResultListener(permissionListener)
            if (bound) {
                Shizuku.unbindUserService(args, connection, true)
            }
        }
        service = null
        bound = false
        bindStartedAt = 0L
        executor.shutdownNow()
    }

    fun isAvailable(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun hasPermission(): Boolean = runCatching {
        isAvailable() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    }.getOrDefault(false)

    fun isReady(): Boolean {
        val svc = service ?: return false
        return runCatching { svc.asBinder().pingBinder() }.getOrDefault(false)
    }

    fun requestPermission() {
        runCatching {
            when {
                isAvailable() && !hasPermission() -> Shizuku.requestPermission(1001)
                hasPermission() && !isReady() -> bindService(force = true)
            }
        }
    }

    private fun bindService(force: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (!force && bound && (isReady() || now - bindStartedAt < 5000L)) return
        if (force && bound && !isReady()) {
            runCatching { Shizuku.unbindUserService(args, connection, false) }
            bound = false
        }
        runCatching {
            bindStartedAt = now
            Shizuku.bindUserService(args, connection)
            bound = true
        }.onFailure {
            bound = false
            bindStartedAt = 0L
        }
    }

    private fun getActiveService(): IRaeService? {
        val svc = service ?: return null
        return if (runCatching { svc.asBinder().pingBinder() }.getOrDefault(false)) {
            svc
        } else {
            service = null
            bound = false
            mainHandler.post { onStateChanged() }
            null
        }
    }

    fun applyProfileAsync(profile: ResProfile?, onDone: (Boolean, String) -> Unit) {
        val svc = getActiveService() ?: run {
            mainHandler.post { onDone(false, "Shizuku belum terhubung") }
            return
        }
        if (profile != null && !sizeRegex.matches(profile.wmSize)) {
            mainHandler.post { onDone(false, "Format resolusi tidak valid") }
            return
        }
        val cmd = if (profile != null) {
            "wm size ${profile.wmSize} && wm density ${profile.density}"
        } else {
            "wm size reset && wm density reset"
        }
        runSafe {
            val out = svc.exec(cmd)
            val ok = !out.startsWith("ERR:")
            val msg = if (ok) {
                if (profile != null) "${profile.label} (DPI ${profile.density}) aktif"
                else "Resolusi & DPI direset ke bawaan"
            } else {
                out
            }
            mainHandler.post { onDone(ok, msg) }
        }
    }

    fun setScreenOffAsync(off: Boolean, onDone: (ScreenOffResult, String) -> Unit) {
        val svc = getActiveService() ?: run {
            mainHandler.post { onDone(ScreenOffResult.FAILED, "Shizuku belum terhubung") }
            return
        }
        runSafe {
            val hardwareOk = runCatching { svc.setInternalDisplaysOff(off) }.getOrDefault(false)
            if (hardwareOk) {
                if (!off && prefs.screenOffDimFallback) {
                    restoreBrightnessIfSaved(svc)
                }
                val result = if (off) ScreenOffResult.DISPLAY_OFF else ScreenOffResult.DISPLAY_ON
                val msg = if (off) "Layar fisik HP dimatikan" else "Layar fisik HP dinyalakan"
                mainHandler.post { onDone(result, msg) }
                return@runSafe
            }

            if (off) {
                // Save original brightness & mode before dimming fallback
                if (prefs.savedBrightness < 0) {
                    val curBri = svc.exec("settings get system screen_brightness").toIntOrNull()
                    if (curBri != null && curBri in 0..255) prefs.savedBrightness = curBri
                }
                if (prefs.savedBrightnessMode < 0) {
                    val curMode = svc.exec("settings get system screen_brightness_mode").toIntOrNull()
                    if (curMode != null && curMode in 0..1) prefs.savedBrightnessMode = curMode
                }
                val dimOut = svc.exec("settings put system screen_brightness_mode 0 && settings put system screen_brightness 1")
                val ok = !dimOut.startsWith("ERR:")
                mainHandler.post {
                    if (ok) onDone(ScreenOffResult.DIM_FALLBACK, "Display-off dibatasi patch → layar diredupkan (min)")
                    else onDone(ScreenOffResult.FAILED, "Gagal mematikan/meredupkan layar: $dimOut")
                }
            } else {
                val ok = restoreBrightnessIfSaved(svc)
                mainHandler.post {
                    if (ok) onDone(ScreenOffResult.BRIGHTNESS_RESTORED, "Kecerahan layar asli dipulihkan")
                    else onDone(ScreenOffResult.FAILED, "Gagal memulihkan layar")
                }
            }
        }
    }

    private fun restoreBrightnessIfSaved(svc: IRaeService): Boolean {
        val bri = prefs.savedBrightness.takeIf { it in 1..255 } ?: 120
        val mode = prefs.savedBrightnessMode.takeIf { it in 0..1 } ?: 1
        val out = svc.exec("settings put system screen_brightness $bri && settings put system screen_brightness_mode $mode")
        prefs.savedBrightness = -1
        prefs.savedBrightnessMode = -1
        return !out.startsWith("ERR:")
    }

    fun applyGamePerfHintAsync(pkg: String) {
        if (!pkgRegex.matches(pkg)) return
        val svc = getActiveService() ?: return
        runSafe {
            runCatching { svc.exec("cmd game mode performance $pkg") }
        }
    }

    fun fetchDisplayReportAsync(onDone: (String) -> Unit) {
        val svc = getActiveService() ?: run {
            mainHandler.post { onDone("Shizuku belum aktif / belum terhubung.") }
            return
        }
        runSafe {
            val report = runCatching { svc.getDisplayReport() }.getOrElse { "ERR: ${it.message}" }
            mainHandler.post { onDone(report) }
        }
    }

    private fun runSafe(block: () -> Unit) {
        if (executor.isShutdown) return
        runCatching {
            executor.execute {
                try {
                    block()
                } catch (_: DeadObjectException) {
                    service = null
                    bound = false
                    mainHandler.post { onStateChanged() }
                } catch (_: Throwable) {
                }
            }
        }
    }
}
