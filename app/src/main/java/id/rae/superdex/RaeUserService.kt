package id.rae.superdex

import android.os.IBinder
import dalvik.system.PathClassLoader
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit
import kotlin.system.exitProcess

class RaeUserService : IRaeService.Stub() {

    private var lastInternalIds: List<Long> = emptyList()

    override fun destroy() {
        exitProcess(0)
    }

    override fun exec(cmd: String): String {
        return try {
            val proc = ProcessBuilder("sh", "-c", cmd)
                .redirectErrorStream(true)
                .start()
            val out = StringBuilder()
            val maxChars = 262_144
            val readerThread = Thread {
                try {
                    BufferedReader(InputStreamReader(proc.inputStream)).use { br ->
                        var line: String?
                        while (br.readLine().also { line = it } != null) {
                            if (out.length < maxChars) {
                                out.append(line).append('\n')
                            }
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
        val mode = if (off) 0 else 2 // POWER_MODE_OFF = 0, POWER_MODE_NORMAL = 2
        return try {
            val scClass = Class.forName("android.view.SurfaceControl")
            val setPower = scClass.getMethod(
                "setDisplayPowerMode",
                IBinder::class.java,
                Int::class.javaPrimitiveType
            )

            val dumpsys = exec("dumpsys display")
            val detected = if (!dumpsys.startsWith("ERR:")) parseInternalPhysicalIds(dumpsys) else emptyList()
            val targetIds = when {
                !off && lastInternalIds.isNotEmpty() -> (lastInternalIds + detected).distinct()
                detected.isNotEmpty() -> detected
                else -> lastInternalIds
            }

            val dcClass = tryLoadDisplayControl()
            val tokens = ArrayList<IBinder>()

            if (targetIds.isNotEmpty()) {
                val getTokenMethod = resolveGetPhysicalTokenMethod(scClass, dcClass)
                if (getTokenMethod != null) {
                    for (id in targetIds) {
                        val tok = runCatching { getTokenMethod.invoke(null, id) as? IBinder }.getOrNull()
                        if (tok != null) tokens.add(tok)
                    }
                }
                if (off && tokens.isNotEmpty()) {
                    lastInternalIds = targetIds
                }
            }

            // Fallback strictly when dumpsys did not yield explicit INTERNAL IDs
            if (tokens.isEmpty() && targetIds.isEmpty()) {
                val internalTok = runCatching {
                    val m = scClass.getMethod("getInternalDisplayToken")
                    m.invoke(null) as? IBinder
                }.getOrNull()
                if (internalTok != null) {
                    tokens.add(internalTok)
                }
            }

            if (tokens.isEmpty()) return false
            var appliedAny = false
            for (token in tokens) {
                val ok = runCatching {
                    setPower.invoke(null, token, mode)
                    true
                }.getOrDefault(false)
                if (ok) appliedAny = true
            }
            if (!off && appliedAny) {
                lastInternalIds = emptyList()
            }
            appliedAny
        } catch (_: Throwable) {
            false
        }
    }

    override fun getDisplayReport(): String {
        val sb = StringBuilder()
        val wmSize = exec("wm size")
        val wmDensity = exec("wm density")
        val dumpsys = exec("dumpsys display")
        sb.append("WM Size: ").append(wmSize.replace("\n", " | ")).append('\n')
        sb.append("WM Density: ").append(wmDensity.replace("\n", " | ")).append('\n')
        if (!dumpsys.startsWith("ERR:")) {
            val internalIds = parseInternalPhysicalIds(dumpsys)
            val externalIds = parseExternalPhysicalIds(dumpsys)
            sb.append("INTERNAL IDs: ").append(if (internalIds.isEmpty()) "none" else internalIds.joinToString()).append('\n')
            sb.append("EXTERNAL IDs: ").append(if (externalIds.isEmpty()) "none" else externalIds.joinToString()).append('\n')
            val deviceLines = dumpsys.lineSequence()
                .filter { it.contains("DisplayDeviceInfo{") }
                .take(4)
                .map { it.trim().take(160) }
                .toList()
            if (deviceLines.isNotEmpty()) {
                sb.append("\nDisplayDeviceInfo:\n")
                deviceLines.forEach { sb.append("- ").append(it).append("\n") }
            }
        } else {
            sb.append("dumpsys error: ").append(dumpsys)
        }
        return sb.toString().trim()
    }

    private fun parseInternalPhysicalIds(dumpsys: String): List<Long> {
        val results = LinkedHashSet<Long>()
        val idRegex = Regex("uniqueId=\"local:(\\d+)\"")
        val typeInternalRegex = Regex("type[=\\s]+INTERNAL\\b", RegexOption.IGNORE_CASE)
        val typeOtherRegex = Regex("type[=\\s]+(?:EXTERNAL|WIFI|VIRTUAL|OVERLAY)\\b", RegexOption.IGNORE_CASE)

        val lines = dumpsys.lines()
        for (i in lines.indices) {
            val line = lines[i]
            if (!line.contains("local:")) continue
            // Build small local context only for lines carrying DisplayDeviceInfo or local: uniqueId
            val window = if (line.contains("DisplayDeviceInfo{")) {
                line
            } else {
                val start = (i - 2).coerceAtLeast(0)
                val end = (i + 3).coerceAtMost(lines.lastIndex)
                lines.subList(start, end + 1).joinToString(" ")
            }
            if (typeOtherRegex.containsMatchIn(line)) continue
            val isInternal = typeInternalRegex.containsMatchIn(line) ||
                (!line.contains("type") && typeInternalRegex.containsMatchIn(window) && !typeOtherRegex.containsMatchIn(window))
            if (isInternal) {
                idRegex.findAll(line).forEach { m ->
                    m.groupValues[1].toLongOrNull()?.let { results.add(it) }
                }
            }
        }
        return results.toList()
    }

    private fun parseExternalPhysicalIds(dumpsys: String): List<Long> {
        val results = LinkedHashSet<Long>()
        val idRegex = Regex("uniqueId=\"local:(\\d+)\"")
        val typeExtRegex = Regex("type[=\\s]+EXTERNAL\\b", RegexOption.IGNORE_CASE)
        dumpsys.lineSequence().forEach { line ->
            if (line.contains("local:") && typeExtRegex.containsMatchIn(line)) {
                idRegex.findAll(line).forEach { m ->
                    m.groupValues[1].toLongOrNull()?.let { results.add(it) }
                }
            }
        }
        return results.toList()
    }

    private fun resolveGetPhysicalTokenMethod(scClass: Class<*>, dcClass: Class<*>?): java.lang.reflect.Method? {
        if (dcClass != null) {
            runCatching { return dcClass.getMethod("getPhysicalDisplayToken", Long::class.javaPrimitiveType) }
        }
        return runCatching { scClass.getMethod("getPhysicalDisplayToken", Long::class.javaPrimitiveType) }.getOrNull()
    }

    private fun tryLoadDisplayControl(): Class<*>? {
        return runCatching {
            runCatching { System.loadLibrary("android_servers") }
            val loader = PathClassLoader("/system/framework/services.jar", ClassLoader.getSystemClassLoader())
            loader.loadClass("com.android.server.display.DisplayControl")
        }.getOrNull()
    }
}
