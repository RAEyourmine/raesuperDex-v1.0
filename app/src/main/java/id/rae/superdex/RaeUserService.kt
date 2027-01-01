package id.rae.superdex

import android.os.IBinder
import dalvik.system.PathClassLoader
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

class RaeUserService : IRaeService.Stub() {

    override fun destroy() {
        exitProcess(0)
    }

    override fun exec(cmd: String): String {
        return try {
            val proc = ProcessBuilder("sh", "-c", cmd)
                .redirectErrorStream(true)
                .start()
            val out = StringBuilder()
            val readerThread = Thread {
                try {
                    BufferedReader(InputStreamReader(proc.inputStream)).use { br ->
                        var line: String?
                        while (br.readLine().also { line = it } != null) {
                            out.append(line).append('\n')
                        }
                    }
                } catch (_: Throwable) {
                }
            }
            readerThread.start()
            val finished = proc.waitFor(8, TimeUnit.SECONDS)
            if (!finished) {
                proc.destroyForcibly()
                readerThread.join(300)
                return "ERR: timeout"
            }
            readerThread.join(500)
            val exitCode = proc.exitValue()
            val text = out.toString().trim()
            if (exitCode != 0 && !text.startsWith("ERR:")) {
                if (text.isEmpty()) "ERR: exit $exitCode" else "ERR: $text"
            } else {
                text
            }
        } catch (t: Throwable) {
            "ERR: ${t.message}"
        }
    }

    override fun setInternalDisplaysOff(off: Boolean): Boolean {
        val mode = if (off) 0 else 2
        return try {
            val scClass = Class.forName("android.view.SurfaceControl")
            val setPower = scClass.getMethod(
                "setDisplayPowerMode",
                IBinder::class.java,
                Int::class.javaPrimitiveType
            )

            val dumpsys = exec("dumpsys display")
            val internalIds = Regex("""uniqueId="local:(\d+)"[^\n]*type INTERNAL""", RegexOption.IGNORE_CASE)
                .findAll(dumpsys)
                .mapNotNull { it.groupValues[1].toLongOrNull() }
                .distinct()
                .toList()

            val tokens = ArrayList<IBinder>()
            if (internalIds.isNotEmpty()) {
                val dcClass = tryLoadDisplayControl()
                val getTokenMethod = when {
                    dcClass != null -> try {
                        dcClass.getMethod("getPhysicalDisplayToken", Long::class.javaPrimitiveType)
                    } catch (_: Throwable) {
                        scClass.getMethod("getPhysicalDisplayToken", Long::class.javaPrimitiveType)
                    }
                    else -> scClass.getMethod("getPhysicalDisplayToken", Long::class.javaPrimitiveType)
                }
                for (id in internalIds) {
                    val tok = getTokenMethod.invoke(null, id) as? IBinder
                    if (tok != null) tokens.add(tok)
                }
            }

            if (tokens.isEmpty()) {
                try {
                    val m = scClass.getMethod("getInternalDisplayToken")
                    (m.invoke(null) as? IBinder)?.let { tokens.add(it) }
                } catch (_: Throwable) {
                    val dcClass = tryLoadDisplayControl()
                    if (dcClass != null) {
                        val ids = dcClass.getMethod("getPhysicalDisplayIds").invoke(null) as? LongArray
                        val getTok = dcClass.getMethod("getPhysicalDisplayToken", Long::class.javaPrimitiveType)
                        if (ids != null && ids.isNotEmpty()) {
                            (getTok.invoke(null, ids[0]) as? IBinder)?.let { tokens.add(it) }
                        }
                    }
                }
            }

            if (tokens.isEmpty()) return false
            for (token in tokens) {
                setPower.invoke(null, token, mode)
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun tryLoadDisplayControl(): Class<*>? {
        return try {
            try {
                System.loadLibrary("android_servers")
            } catch (_: Throwable) {
            }
            val loader = PathClassLoader("/system/framework/services.jar", ClassLoader.getSystemClassLoader())
            loader.loadClass("com.android.server.display.DisplayControl")
        } catch (_: Throwable) {
            null
        }
    }
}
