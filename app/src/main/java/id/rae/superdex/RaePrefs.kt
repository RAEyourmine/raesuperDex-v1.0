package id.rae.superdex

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri

enum class ResProfile(val label: String, val wmSize: String, val density: Int) {
    FHD_1080("1080p 16:9", "1080x1920", 240),
    QHD_1440("1440p 16:9", "1440x2560", 320),
    HD_720("720p FPS", "720x1280", 180)
}

enum class FilterTab(val label: String) {
    GAMES("GAMES"),
    FAV("FAV"),
    ALL("ALL")
}

enum class CursorSpeed(val label: String, val basePx: Float, val maxPx: Float) {
    FINE("FINE", 6f, 15f),
    MED("MED", 9f, 22f),
    FAST("FAST", 14f, 32f)
}

enum class HudPos(val label: String) {
    TOP_RIGHT("TOP-R"),
    TOP_LEFT("TOP-L"),
    BOT_RIGHT("BOT-R"),
    BOT_LEFT("BOT-L")
}

class RaePrefs(context: Context) {

    private val sp: SharedPreferences =
        context.applicationContext.getSharedPreferences("raesuperdex_prefs", Context.MODE_PRIVATE)

    var wpMode: LiveBgView.Mode
        get() = runCatching {
            LiveBgView.Mode.valueOf(sp.getString(KEY_WP_MODE, LiveBgView.Mode.TACTICAL.name) ?: LiveBgView.Mode.TACTICAL.name)
        }.getOrDefault(LiveBgView.Mode.TACTICAL)
        set(value) = sp.edit().putString(KEY_WP_MODE, value.name).apply()

    var videoUri: Uri?
        get() = sp.getString(KEY_VIDEO_URI, null)?.let { runCatching { Uri.parse(it) }.getOrNull() }
        set(value) = sp.edit().apply {
            if (value == null) remove(KEY_VIDEO_URI) else putString(KEY_VIDEO_URI, value.toString())
        }.apply()

    var resProfile: ResProfile
        get() = runCatching {
            ResProfile.valueOf(sp.getString(KEY_RES_PROFILE, ResProfile.FHD_1080.name) ?: ResProfile.FHD_1080.name)
        }.getOrDefault(ResProfile.FHD_1080)
        set(value) = sp.edit().putString(KEY_RES_PROFILE, value.name).apply()

    var console16x9On: Boolean
        get() = sp.getBoolean(KEY_16X9_ON, false)
        set(value) = sp.edit().putBoolean(KEY_16X9_ON, value).apply()

    var screenOffOn: Boolean
        get() = sp.getBoolean(KEY_SCREEN_OFF_ON, false)
        set(value) = sp.edit().putBoolean(KEY_SCREEN_OFF_ON, value).apply()

    var screenOffDimFallback: Boolean
        get() = sp.getBoolean(KEY_DIM_FALLBACK, false)
        set(value) = sp.edit().putBoolean(KEY_DIM_FALLBACK, value).apply()

    var savedBrightness: Int
        get() = sp.getInt(KEY_SAVED_BRI, -1)
        set(value) = sp.edit().putInt(KEY_SAVED_BRI, value).apply()

    var savedBrightnessMode: Int
        get() = sp.getInt(KEY_SAVED_BRI_MODE, -1)
        set(value) = sp.edit().putInt(KEY_SAVED_BRI_MODE, value).apply()

    var auto16x9OnHdmi: Boolean
        get() = sp.getBoolean(KEY_AUTO_16X9, false)
        set(value) = sp.edit().putBoolean(KEY_AUTO_16X9, value).apply()

    var autoScreenOffOnHdmi: Boolean
        get() = sp.getBoolean(KEY_AUTO_SCREEN_OFF, false)
        set(value) = sp.edit().putBoolean(KEY_AUTO_SCREEN_OFF, value).apply()

    var autoGamePerfMode: Boolean
        get() = sp.getBoolean(KEY_AUTO_PERF, true)
        set(value) = sp.edit().putBoolean(KEY_AUTO_PERF, value).apply()

    var filterTab: FilterTab
        get() = runCatching {
            FilterTab.valueOf(sp.getString(KEY_FILTER_TAB, FilterTab.ALL.name) ?: FilterTab.ALL.name)
        }.getOrDefault(FilterTab.ALL)
        set(value) = sp.edit().putString(KEY_FILTER_TAB, value.name).apply()

    var cursorSpeed: CursorSpeed
        get() = runCatching {
            CursorSpeed.valueOf(sp.getString(KEY_CURSOR_SPEED, CursorSpeed.MED.name) ?: CursorSpeed.MED.name)
        }.getOrDefault(CursorSpeed.MED)
        set(value) = sp.edit().putString(KEY_CURSOR_SPEED, value.name).apply()

    var hudPos: HudPos
        get() = runCatching {
            HudPos.valueOf(sp.getString(KEY_HUD_POS, HudPos.TOP_RIGHT.name) ?: HudPos.TOP_RIGHT.name)
        }.getOrDefault(HudPos.TOP_RIGHT)
        set(value) = sp.edit().putString(KEY_HUD_POS, value.name).apply()

    var hudEnabled: Boolean
        get() = sp.getBoolean(KEY_HUD_ENABLED, false)
        set(value) = sp.edit().putBoolean(KEY_HUD_ENABLED, value).apply()

    var lastLaunchedPkg: String?
        get() = sp.getString(KEY_LAST_PKG, null)
        set(value) = sp.edit().apply {
            if (value == null) remove(KEY_LAST_PKG) else putString(KEY_LAST_PKG, value)
        }.apply()

    var favorites: Set<String>
        get() = sp.getStringSet(KEY_FAVS, emptySet())?.toSet() ?: emptySet()
        set(value) = sp.edit().putStringSet(KEY_FAVS, value.toSet()).apply()

    var forcedGames: Set<String>
        get() = sp.getStringSet(KEY_FORCED_GAMES, emptySet())?.toSet() ?: emptySet()
        set(value) = sp.edit().putStringSet(KEY_FORCED_GAMES, value.toSet()).apply()

    fun toggleFavorite(pkg: String): Boolean {
        val next = favorites.toMutableSet()
        val added = if (next.contains(pkg)) {
            next.remove(pkg)
            false
        } else {
            next.add(pkg)
            true
        }
        favorites = next
        return added
    }

    fun toggleForcedGame(pkg: String): Boolean {
        val next = forcedGames.toMutableSet()
        val added = if (next.contains(pkg)) {
            next.remove(pkg)
            false
        } else {
            next.add(pkg)
            true
        }
        forcedGames = next
        return added
    }

    companion object {
        private const val KEY_WP_MODE = "wp_mode"
        private const val KEY_VIDEO_URI = "video_uri"
        private const val KEY_RES_PROFILE = "res_profile"
        private const val KEY_16X9_ON = "console_16x9_on"
        private const val KEY_SCREEN_OFF_ON = "screen_off_on"
        private const val KEY_DIM_FALLBACK = "screen_off_dim_fallback"
        private const val KEY_SAVED_BRI = "saved_brightness"
        private const val KEY_SAVED_BRI_MODE = "saved_brightness_mode"
        private const val KEY_AUTO_16X9 = "auto_16x9_hdmi"
        private const val KEY_AUTO_SCREEN_OFF = "auto_screen_off_hdmi"
        private const val KEY_AUTO_PERF = "auto_game_perf"
        private const val KEY_FILTER_TAB = "filter_tab"
        private const val KEY_CURSOR_SPEED = "cursor_speed"
        private const val KEY_HUD_POS = "hud_pos"
        private const val KEY_HUD_ENABLED = "hud_enabled"
        private const val KEY_LAST_PKG = "last_pkg"
        private const val KEY_FAVS = "favorites"
        private const val KEY_FORCED_GAMES = "forced_games"
    }
}
