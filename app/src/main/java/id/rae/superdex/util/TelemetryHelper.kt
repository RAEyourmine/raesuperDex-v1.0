package id.rae.superdex.util

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.os.BatteryManager
import android.os.Build
import android.view.Display
import java.io.File
import java.util.Locale
import kotlin.math.abs

data class HardwareTelemetry(
    val socTempC: Float,
    val batteryTempC: Float,
    val batteryLevel: Int,
    val powerWatts: Float,
    val isCharging: Boolean,
    val ramUsedGb: Float,
    val ramTotalGb: Float,
    val maxCpuMhz: Int,
    val displaySummary: String,
    val deviceModel: String
)

object TelemetryHelper {

    fun readTelemetry(context: Context): HardwareTelemetry {
        val socTemp = readAccurateSocTemperature()
        val (batTemp, batPct, watts, charging) = readBatteryStats(context)
        val (usedRam, totalRam) = readRamStats(context)
        val cpuMhz = readMaxCpuFreqMhz()
        val displayInfo = readActiveDisplaySummary(context)

        return HardwareTelemetry(
            socTempC = socTemp,
            batteryTempC = batTemp,
            batteryLevel = batPct,
            powerWatts = watts,
            isCharging = charging,
            ramUsedGb = usedRam,
            ramTotalGb = totalRam,
            maxCpuMhz = cpuMhz,
            displaySummary = displayInfo,
            deviceModel = "${Build.MANUFACTURER.uppercase(Locale.US)} ${Build.MODEL}"
        )
    }

    private fun readAccurateSocTemperature(): Float {
        var peakValidTemp = 0f
        try {
            val thermalDir = File("/sys/class/thermal")
            val zones = thermalDir.listFiles { file ->
                file.name.startsWith("thermal_zone")
            } ?: return 0f

            for (zone in zones) {
                val typeFile = File(zone, "type")
                val tempFile = File(zone, "temp")
                if (!typeFile.exists() || !tempFile.exists()) continue

                val typeName = typeFile.readText().trim().lowercase(Locale.US)
                val isSocCandidate = typeName.contains("cpu") ||
                    typeName.contains("soc") ||
                    typeName.contains("tsens") ||
                    typeName.contains("gpuss") ||
                    typeName.contains("nspss") ||
                    typeName.contains("ap")

                if (!isSocCandidate) continue

                val raw = tempFile.readText().trim().toFloatOrNull() ?: continue
                val celsius = when {
                    raw > 1000f -> raw / 1000f
                    raw > 150f -> raw / 10f
                    else -> raw
                }
                if (celsius in 15.0f..115.0f && celsius > peakValidTemp) {
                    peakValidTemp = celsius
                }
            }
        } catch (_: Exception) {
            // Fallback handled gracefully when SELinux blocks direct thermal sysfs read
        }
        return peakValidTemp
    }

    private data class BatterySnapshot(
        val tempC: Float,
        val levelPct: Int,
        val watts: Float,
        val isCharging: Boolean
    )

    private fun readBatteryStats(context: Context): BatterySnapshot {
        val intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 0

        val rawTemp = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val tempC = if (rawTemp > 0) rawTemp / 10f else 0f

        val voltageMv = intent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val rawCurrent = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
        val currentAmps = if (abs(rawCurrent) > 10_000) {
            abs(rawCurrent) / 1_000_000f
        } else {
            abs(rawCurrent) / 1_000f
        }
        val voltageVolts = voltageMv / 1000f
        val watts = (voltageVolts * currentAmps).coerceIn(0f, 120f)

        return BatterySnapshot(tempC, pct, watts, charging)
    }

    private fun readRamStats(context: Context): Pair<Float, Float> {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            ?: return 0f to 0f
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        val totalGb = memInfo.totalMem / (1024f * 1024f * 1024f)
        val availGb = memInfo.availMem / (1024f * 1024f * 1024f)
        val usedGb = (totalGb - availGb).coerceAtLeast(0f)
        return usedGb to totalGb
    }

    private fun readMaxCpuFreqMhz(): Int {
        var maxKhz = 0
        try {
            for (core in 0..7) {
                val freqFile = File("/sys/devices/system/cpu/cpu$core/cpufreq/scaling_cur_freq")
                if (freqFile.exists()) {
                    val khz = freqFile.readText().trim().toIntOrNull() ?: 0
                    if (khz > maxKhz) maxKhz = khz
                }
            }
        } catch (_: Exception) {
        }
        return maxKhz / 1000
    }

    private fun readActiveDisplaySummary(context: Context): String {
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            ?: return "1920x1080 @60Hz"
        val displays = dm.displays
        val external = displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
        val target = external ?: displays.firstOrNull() ?: return "1920x1080 @60Hz"

        val mode = target.mode
        val tag = if (target.displayId != Display.DEFAULT_DISPLAY) "DEX" else "INT"
        return "$tag ${mode.physicalWidth}x${mode.physicalHeight} @${mode.refreshRate.toInt()}Hz"
    }
}
