package id.rae.superdex.shizuku

import android.os.Build
import android.os.IBinder
import android.os.Process
import android.os.SystemClock
import id.rae.superdex.IRaeService
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

class RaeUserService : IRaeService.Stub() {

    override fun destroy() {
        exitProcess(0)
    }

    override fun exit() {
        destroy()
    }

    override fun execShell(command: String?): String {
        if (command.isNullOrBlank()) return ""
        return try {
            val process = ProcessBuilder("sh", "-c", command)
                .redirectErrorStream(true)
                .start()
            val reader = BufferedReader(InputStreamReader(process.inputStream))
            val output = StringBuilder()
            var line: String?
            while (reader.readLine().also { line = it } != null) {
                output.append(line).append('\n')
            }
            process.waitFor(8, TimeUnit.SECONDS)
            output.toString().trim()
        } catch (e: Exception) {
            "ERR: ${e.message}"
        }
    }

    override fun setPhysicalDisplayPower(mode: Int): Boolean {
        // mode 0 = power off internal panel (saves heat/battery on Fold 5), mode 2 = power on
        val targetMode = if (mode == 0) 0 else 2
        val commands = listOf(
            "cmd display set-user-preferred-display-mode 0 0 0; service call SurfaceFlinger 1035 i32 $targetMode",
            "dumpsys display set-match-content-frame-rate-pref 0"
        )
        val result = execShell(commands[0])
        return !result.startsWith("ERR:")
    }

    override fun setDisplayResolution(width: Int, height: Int, density: Int): Boolean {
        val safeW = width.coerceIn(1280, 3840)
        val safeH = height.coerceIn(720, 2160)
        val safeDpi = density.coerceIn(120, 480)
        val res = execShell("wm size ${safeW}x${safeH} && wm density $safeDpi")
        return !res.startsWith("ERR:")
    }

    override fun resetDisplayResolution(): Boolean {
        val res = execShell("wm size reset && wm density reset")
        return !res.startsWith("ERR:")
    }

    override fun injectTap(x: Float, y: Float) {
        val safeX = x.coerceAtLeast(0f).toInt()
        val safeY = y.coerceAtLeast(0f).toInt()
        execShell("input tap $safeX $safeY")
    }

    override fun injectKeyEvent(keyCode: Int) {
        if (keyCode > 0) {
            execShell("input keyevent $keyCode")
        }
    }

    override fun getServiceInfo(): String {
        val uid = Process.myUid()
        val pid = Process.myPid()
        val uptimeMin = SystemClock.elapsedRealtime() / 60000L
        val wmSize = execShell("wm size").ifBlank { "default" }
        val wmDensity = execShell("wm density").ifBlank { "default" }
        val selinux = execShell("getenforce").ifBlank { "Unknown" }
        return buildString {
            appendLine("raesuperDex Privileged UserService v2.1.0-stable")
            appendLine("UID: $uid (${if (uid == 0) "ROOT" else "ADB_SHELL"}) | PID: $pid")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("SELinux: $selinux | Uptime: ${uptimeMin}m")
            appendLine("Window Size: $wmSize")
            appendLine("Window Density: $wmDensity")
        }.trim()
    }

    @Suppress("unused")
    fun getServiceBinder(): IBinder = this
}
