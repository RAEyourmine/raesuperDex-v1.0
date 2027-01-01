package id.rae.superdex.shizuku

import android.content.ComponentName
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.IBinder
import id.rae.superdex.BuildConfig
import id.rae.superdex.IRaeService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku

enum class ShizukuStatus {
    NOT_INSTALLED,
    BINDER_DEAD,
    PERMISSION_REQUIRED,
    CONNECTING,
    READY
}

object ShizukuBridge {
    private const val REQ_CODE_SHIZUKU = 2104

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _status = MutableStateFlow(ShizukuStatus.BINDER_DEAD)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    private val _innerScreenOff = MutableStateFlow(false)
    val innerScreenOff: StateFlow<Boolean> = _innerScreenOff.asStateFlow()

    private val _lastLog = MutableStateFlow("Menunggu koneksi Shizuku...")
    val lastLog: StateFlow<String> = _lastLog.asStateFlow()

    @Volatile
    private var raeService: IRaeService? = null

    @Volatile
    private var listenersRegistered = false

    private val userServiceArgs = Shizuku.UserServiceArgs(
        ComponentName(BuildConfig.APPLICATION_ID, RaeUserService::class.java.name)
    )
        .daemon(false)
        .processNameSuffix("rae_dex_service")
        .debuggable(BuildConfig.DEBUG)
        .version(BuildConfig.VERSION_CODE)

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            if (binder != null && binder.pingBinder()) {
                raeService = IRaeService.Stub.asInterface(binder)
                _status.value = ShizukuStatus.READY
                _lastLog.value = "Shizuku UserService aktif (v2.1)"
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            raeService = null
            refreshState()
        }
    }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refreshState()
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        raeService = null
        _status.value = ShizukuStatus.BINDER_DEAD
        _lastLog.value = "Binder Shizuku terputus"
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == REQ_CODE_SHIZUKU) {
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    bindUserService()
                } else {
                    _status.value = ShizukuStatus.PERMISSION_REQUIRED
                    _lastLog.value = "Izin Shizuku ditolak"
                }
            }
        }

    fun init() {
        if (!listenersRegistered) {
            try {
                Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
                Shizuku.addBinderDeadListener(binderDeadListener)
                Shizuku.addRequestPermissionResultListener(permissionResultListener)
                listenersRegistered = true
            } catch (_: Throwable) {
                _status.value = ShizukuStatus.NOT_INSTALLED
            }
        }
        refreshState()
    }

    fun refreshState() {
        try {
            if (!Shizuku.pingBinder()) {
                raeService = null
                _status.value = ShizukuStatus.BINDER_DEAD
                _lastLog.value = "Shizuku belum berjalan"
                return
            }
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                _status.value = ShizukuStatus.PERMISSION_REQUIRED
                _lastLog.value = "Perlu izin Shizuku"
                return
            }
            if (raeService?.asBinder()?.pingBinder() == true) {
                _status.value = ShizukuStatus.READY
            } else {
                bindUserService()
            }
        } catch (_: Throwable) {
            _status.value = ShizukuStatus.NOT_INSTALLED
            _lastLog.value = "Aplikasi Shizuku tidak terdeteksi"
        }
    }

    fun requestPermissionOrBind() {
        try {
            if (!Shizuku.pingBinder()) {
                _status.value = ShizukuStatus.BINDER_DEAD
                _lastLog.value = "Buka Shizuku & aktifkan Wireless ADB dulu"
                return
            }
            if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
                Shizuku.requestPermission(REQ_CODE_SHIZUKU)
            } else {
                bindUserService()
            }
        } catch (t: Throwable) {
            _lastLog.value = "Gagal akses Shizuku: ${t.message}"
        }
    }

    private fun bindUserService() {
        try {
            _status.value = ShizukuStatus.CONNECTING
            _lastLog.value = "Menghubungkan RaeUserService..."
            Shizuku.bindUserService(userServiceArgs, serviceConnection)
        } catch (t: Throwable) {
            _status.value = ShizukuStatus.BINDER_DEAD
            _lastLog.value = "Bind gagal: ${t.message}"
        }
    }

    fun togglePhysicalInnerScreen() {
        scope.launch {
            val svc = raeService
            if (svc == null) {
                _lastLog.value = "Shizuku belum siap"
                return@launch
            }
            val nextOff = !_innerScreenOff.value
            val ok = svc.setPhysicalDisplayPower(if (nextOff) 0 else 2)
            if (ok) {
                _innerScreenOff.value = nextOff
                _lastLog.value = if (nextOff) {
                    "Layar dalam Fold 5 dimatikan (Hemat suhu)"
                } else {
                    "Layar fisik diaktifkan kembali"
                }
            } else {
                _lastLog.value = "Gagal ubah power layar fisik"
            }
        }
    }

    fun applyResolution(width: Int, height: Int, density: Int) {
        scope.launch {
            val svc = raeService ?: run {
                _lastLog.value = "Shizuku belum terhubung"
                return@launch
            }
            val ok = svc.setDisplayResolution(width, height, density)
            _lastLog.value = if (ok) {
                "Resolusi DeX diatur ke ${width}x${height} (${density} DPI)"
            } else {
                "Gagal menerapkan resolusi"
            }
        }
    }

    fun resetResolution() {
        scope.launch {
            val svc = raeService ?: run {
                _lastLog.value = "Shizuku belum terhubung"
                return@launch
            }
            val ok = svc.resetDisplayResolution()
            _lastLog.value = if (ok) "Resolusi & DPI dikembalikan ke default" else "Gagal reset resolusi"
        }
    }

    fun injectTap(x: Float, y: Float) {
        scope.launch {
            try {
                raeService?.injectTap(x, y)
            } catch (_: Throwable) {
            }
        }
    }

    fun fetchDiagnostics(onResult: (String) -> Unit) {
        scope.launch(Dispatchers.Main) {
            val info = kotlinx.coroutines.withContext(Dispatchers.IO) {
                try {
                    raeService?.serviceInfo ?: "UserService belum terhubung. Klik tombol Shizuku di header untuk konek."
                } catch (t: Throwable) {
                    "Gagal membaca diagnostik: ${t.message}"
                }
            }
            onResult(info)
        }
    }
}
