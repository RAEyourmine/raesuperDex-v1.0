package id.rae.superdex

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import rikka.shizuku.Shizuku
import java.util.concurrent.Executors

class ShizukuBridge(
    private val context: Context,
    private val onStateChanged: () -> Unit
) {
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pkgRegex = Regex("^[a-zA-Z0-9._]+$")

    @Volatile
    private var service: IRaeService? = null
    private var bound = false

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
            mainHandler.post { onStateChanged() }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            service = null
            bound = false
            mainHandler.post { onStateChanged() }
        }
    }

    private val binderListener = Shizuku.OnBinderReceivedListener {
        if (hasPermission()) bindService()
        mainHandler.post { onStateChanged() }
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        service = null
        bound = false
        mainHandler.post { onStateChanged() }
    }

    private val permissionListener = Shizuku.OnRequestPermissionResultListener { _, result ->
        if (result == PackageManager.PERMISSION_GRANTED) bindService()
        mainHandler.post { onStateChanged() }
    }

    fun init() {
        Shizuku.addBinderReceivedListenerSticky(binderListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionListener)
        if (isAvailable() && hasPermission()) {
            bindService()
        }
    }

    fun release() {
        try {
            Shizuku.removeBinderReceivedListener(binderListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
            Shizuku.removeRequestPermissionResultListener(permissionListener)
            if (bound) {
                Shizuku.unbindUserService(args, connection, true)
                bound = false
            }
        } catch (_: Throwable) {
        }
        executor.shutdownNow()
    }

    fun isAvailable(): Boolean = try {
        Shizuku.pingBinder()
    } catch (_: Throwable) {
        false
    }

    fun hasPermission(): Boolean = try {
        isAvailable() && Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) {
        false
    }

    fun isReady(): Boolean = service != null && service?.asBinder()?.pingBinder() == true

    fun requestPermission() {
        try {
            if (isAvailable() && !hasPermission()) {
                Shizuku.requestPermission(1001)
            } else if (hasPermission() && !isReady()) {
                bindService()
            }
        } catch (_: Throwable) {
        }
    }

    private fun bindService() {
        if (bound) return
        try {
            Shizuku.bindUserService(args, connection)
            bound = true
        } catch (_: Throwable) {
            bound = false
        }
    }

    fun setConsole16x9Async(enable: Boolean, onDone: (Boolean, String) -> Unit) {
        val svc = service ?: return onDone(false, "Shizuku belum terhubung")
        executor.execute {
            val cmd = if (enable) {
                "wm size 1080x1920 && wm density 240"
            } else {
                "wm size reset && wm density reset"
            }
            val out = try {
                svc.exec(cmd)
            } catch (t: Throwable) {
                "ERR: ${t.message}"
            }
            val ok = !out.startsWith("ERR:")
            val msg = if (ok) {
                if (enable) "Mode 16:9 (1080p) aktif" else "Resolusi & DPI direset"
            } else out
            mainHandler.post { onDone(ok, msg) }
        }
    }

    fun setScreenOffAsync(off: Boolean, onDone: (Boolean, String) -> Unit) {
        val svc = service ?: return onDone(false, "Shizuku belum terhubung")
        executor.execute {
            val ok = try {
                svc.setInternalDisplaysOff(off)
            } catch (_: Throwable) {
                false
            }
            val msg = if (ok) {
                if (off) "Layar fisik HP dimatikan" else "Layar fisik HP dinyalakan"
            } else {
                try {
                    if (off) {
                        svc.exec("settings put system screen_brightness_mode 0 && settings put system screen_brightness 1")
                    } else {
                        svc.exec("settings put system screen_brightness 120")
                    }
                } catch (_: Throwable) {
                }
                if (off) "Display-off dibatasi patch, layar diredupkan (min)" else "Kecerahan layar dipulihkan"
            }
            mainHandler.post { onDone(ok, msg) }
        }
    }

    fun applyGamePerfHintAsync(pkg: String) {
        if (!pkgRegex.matches(pkg)) return
        val svc = service ?: return
        executor.execute {
            try {
                svc.exec("cmd game mode performance $pkg")
            } catch (_: Throwable) {
            }
        }
    }
}
