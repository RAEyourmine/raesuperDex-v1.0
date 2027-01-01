package id.rae.superdex

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.display.DisplayManager
import android.os.BatteryManager
import android.view.Display
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class TelemetrySnapshot(
    val tempC: Float,
    val levelPct: Int,
    val watts: Float,
    val powerTag: String,
    val refreshHz: Int,
    val freeRamGb: Float,
    val hasExternalDisplay: Boolean
) {
    fun formatBar(): String {
        val ext = if (hasExternalDisplay) "HDMI" else "INT"
        return String.format(
            Locale.US,
            "%.1f°C • %d%% • %.1fW %s • %dHz • %.1fG • %s",
            tempC, levelPct, watts, powerTag, refreshHz, freeRamGb, ext
        )
    }

    fun formatHud(): String {
        return String.format(
            Locale.US,
            "%.1f°C  %d%%  %.1fW %s  %dHz  %.1fG",
            tempC, levelPct, watts, powerTag, refreshHz, freeRamGb
        )
    }

    fun tempColorHex(): String = when {
        tempC >= 42.0f -> "#FF5555"
        tempC >= 36.0f -> "#FFB020"
        else -> "#3CE07A"
    }
}

object TelemetryHelper {

    fun sample(context: Context): TelemetrySnapshot {
        val appCtx = context.applicationContext
        val batIntent = try {
            appCtx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        } catch (_: Throwable) {
            null
        }

        val tempC = (batIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
        val level = batIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = (batIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100).coerceAtLeast(1)
        val pct = if (level >= 0) ((level * 100) / scale).coerceIn(0, 100) else 0
        val voltageMv = batIntent?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
        val plugged = batIntent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val status = batIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1

        val bm = try {
            appCtx.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        } catch (_: Throwable) {
            null
        }
        val rawCurrent = try {
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
        } catch (_: Throwable) {
            0
        }
        // Normalize kernel quirk: Android spec is uA, some Samsung kernels report mA.
        val currentMa = if (rawCurrent == Int.MIN_VALUE || rawCurrent == Int.MAX_VALUE) {
            0f
        } else if (abs(rawCurrent) > 20000) {
            abs(rawCurrent) / 1000f
        } else {
            abs(rawCurrent).toFloat()
        }
        val watts = if (voltageMv > 100) {
            ((currentMa / 1000f) * (voltageMv / 1000f)).coerceIn(0f, 120f)
        } else {
            0f
        }

        val powerTag = when {
            plugged != 0 && (status == BatteryManager.BATTERY_STATUS_NOT_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL ||
                watts < 0.8f) -> "BYP"
            status == BatteryManager.BATTERY_STATUS_CHARGING -> "CHG"
            status == BatteryManager.BATTERY_STATUS_FULL -> "FULL"
            else -> "BAT"
        }

        var hz = 60
        var hasExt = false
        try {
            val dm = appCtx.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            val displays = dm?.displays ?: emptyArray()
            val ext = displays.firstOrNull { it.displayId != Display.DEFAULT_DISPLAY }
            hasExt = ext != null
            val targetDisplay = ext ?: displays.firstOrNull { it.displayId == Display.DEFAULT_DISPLAY }
            val rate = targetDisplay?.refreshRate ?: 60f
            if (rate > 1f) hz = rate.roundToInt()
        } catch (_: Throwable) {
        }

        var freeGb = 0f
        try {
            val am = appCtx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            if (am != null) {
                val mi = ActivityManager.MemoryInfo()
                am.getMemoryInfo(mi)
                freeGb = mi.availMem / (1024f * 1024f * 1024f)
            }
        } catch (_: Throwable) {
        }

        return TelemetrySnapshot(
            tempC = tempC,
            levelPct = pct,
            watts = watts,
            powerTag = powerTag,
            refreshHz = hz,
            freeRamGb = freeGb,
            hasExternalDisplay = hasExt
        )
    }
}
