package com.neonglass.player

import android.content.Context
import android.content.SharedPreferences

const val PRESET_BALANCED_4K = "Balanced 4K HDR"
const val PRESET_ULTRA_CACHE = "Ultra Cache 4K"
const val PRESET_CPU_FALLBACK = "CPU Fallback"

val DEFAULT_MPV_CONF = """# Tuned for Redmi Note 13 5G (Dimensity 6080, 10-bit AMOLED)
vo=gpu
gpu-context=android
opengl-es=yes
hwdec=mediacodec
# hwdec=mediacodec-copy
hwdec-codecs=h264,hevc,vp8,vp9,av1
ao=audiotrack
video-sync=audio
framedrop=decoder+vo
tone-mapping=bt.2446a
hdr-compute-peak=no
target-trc=auto
cache=yes
demuxer-max-bytes=150MiB
demuxer-max-back-bytes=55MiB
""".trimIndent()

data class AppSettings(
    // Media Library
    val markLastPlayed: Boolean = true,
    val showFloatingPlayButton: Boolean = true,
    val resumePlayback: Boolean = true,
    val excludedFolders: Set<String> = emptySet(),
    val defaultSortMode: String = "Date",
    val gridLayout: Boolean = false,
    // Video & 4K Engine
    val activePreset: String = PRESET_BALANCED_4K,
    val hwDecMode: String = "mediacodec",
    val voMode: String = "gpu",
    val toneMapping: String = "bt.2446a",
    val frameDrop: String = "decoder+vo",
    val cacheSize: String = "150MiB",
    val backCacheSize: String = "55MiB",
    val defaultSpeed: Float = 1.0f,
    val autoLandscape: Boolean = true,
    val keepScreenOn: Boolean = true,
    val autoPip: Boolean = true,
    // Audio
    val stereoDownmix: Boolean = true,
    val maxVolumeBoost: Int = 150,
    // Subtitles (tuned against thin / joined glyphs)
    val subFontFamily: String = "Auto", // Auto, sans-serif, Roboto, Noto Sans Tamil
    val subFontSize: Int = 52,          // mpv pixel scale (24..90)
    val subBold: Boolean = true,
    val subSpacing: Float = 1.5f,       // letter/glyph separation (0.0..6.0)
    val subBorderSize: Float = 3.2f,    // thick black outline for sharp contrast
    val subShadowOffset: Float = 1.5f,
    val subMarginY: Int = 44,
    val subColorHex: String = "#FFFFFFFF",
    val subBgMode: String = "None",     // None, Translucent, Black
    val subAssOverride: String = "force", // force, strip, scale, no
    val embeddedFonts: Boolean = false,
    val subCodepage: String = "auto",
    // Gestures
    val swipeGesturesEnabled: Boolean = true,
    val doubleTapSeekSec: Int = 10,
    // Developer
    val customMpvConf: String = DEFAULT_MPV_CONF
)

val SUB_COLOR_OPTIONS = listOf(
    "White" to "#FFFFFFFF",
    "Yellow" to "#FFFFEB3B",
    "Cyan" to "#FF00F5FF",
    "Green" to "#FF00E676",
    "Orange" to "#FFFF9800",
    "Magenta" to "#FFFF00E5"
)

val SUB_FONT_OPTIONS = listOf("Auto", "sans-serif", "Roboto", "Noto Sans Tamil")
val ASS_OVERRIDE_OPTIONS = listOf("force", "strip", "scale", "no")
val PRESET_OPTIONS = listOf(PRESET_BALANCED_4K, PRESET_ULTRA_CACHE, PRESET_CPU_FALLBACK)

class PlayerPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("neonglass_mpv_prefs", Context.MODE_PRIVATE)

    fun loadSettings(): AppSettings = AppSettings(
        markLastPlayed = prefs.getBoolean("mark_last_played", true),
        showFloatingPlayButton = prefs.getBoolean("show_fab", true),
        resumePlayback = prefs.getBoolean("resume_playback", true),
        excludedFolders = prefs.getStringSet("excluded_folders", emptySet())?.toSet() ?: emptySet(),
        defaultSortMode = prefs.getString("sort_mode", "Date") ?: "Date",
        gridLayout = prefs.getBoolean("grid_layout", false),
        activePreset = prefs.getString("active_preset", PRESET_BALANCED_4K) ?: PRESET_BALANCED_4K,
        hwDecMode = prefs.getString("hwdec", "mediacodec") ?: "mediacodec",
        voMode = prefs.getString("vo", "gpu") ?: "gpu",
        toneMapping = prefs.getString("tone_map", "bt.2446a") ?: "bt.2446a",
        frameDrop = prefs.getString("framedrop", "decoder+vo") ?: "decoder+vo",
        cacheSize = prefs.getString("cache_size", "150MiB") ?: "150MiB",
        backCacheSize = prefs.getString("back_cache_size", "55MiB") ?: "55MiB",
        defaultSpeed = prefs.getFloat("default_speed", 1.0f),
        autoLandscape = prefs.getBoolean("auto_landscape", true),
        keepScreenOn = prefs.getBoolean("keep_screen_on", true),
        autoPip = prefs.getBoolean("auto_pip", true),
        stereoDownmix = prefs.getBoolean("stereo_downmix", true),
        maxVolumeBoost = prefs.getInt("max_vol_boost", 150),
        subFontFamily = prefs.getString("sub_font_family", "Auto") ?: "Auto",
        subFontSize = prefs.getInt("sub_font_size", 52),
        subBold = prefs.getBoolean("sub_bold", true),
        subSpacing = prefs.getFloat("sub_spacing", 1.5f),
        subBorderSize = prefs.getFloat("sub_border_size", 3.2f),
        subShadowOffset = prefs.getFloat("sub_shadow_offset", 1.5f),
        subMarginY = prefs.getInt("sub_margin_y", 44),
        subColorHex = prefs.getString("sub_color", "#FFFFFFFF") ?: "#FFFFFFFF",
        subBgMode = prefs.getString("sub_bg", "None") ?: "None",
        subAssOverride = prefs.getString("sub_ass_override", "force") ?: "force",
        embeddedFonts = prefs.getBoolean("embedded_fonts", false),
        subCodepage = prefs.getString("sub_codepage", "auto") ?: "auto",
        swipeGesturesEnabled = prefs.getBoolean("swipe_gestures", true),
        doubleTapSeekSec = prefs.getInt("double_tap_seek", 10),
        customMpvConf = prefs.getString("mpv_conf", DEFAULT_MPV_CONF) ?: DEFAULT_MPV_CONF
    )

    fun saveSettings(s: AppSettings) {
        prefs.edit()
            .putBoolean("mark_last_played", s.markLastPlayed)
            .putBoolean("show_fab", s.showFloatingPlayButton)
            .putBoolean("resume_playback", s.resumePlayback)
            .putStringSet("excluded_folders", s.excludedFolders)
            .putString("sort_mode", s.defaultSortMode)
            .putBoolean("grid_layout", s.gridLayout)
            .putString("active_preset", s.activePreset)
            .putString("hwdec", s.hwDecMode)
            .putString("vo", s.voMode)
            .putString("tone_map", s.toneMapping)
            .putString("framedrop", s.frameDrop)
            .putString("cache_size", s.cacheSize)
            .putString("back_cache_size", s.backCacheSize)
            .putFloat("default_speed", s.defaultSpeed)
            .putBoolean("auto_landscape", s.autoLandscape)
            .putBoolean("keep_screen_on", s.keepScreenOn)
            .putBoolean("auto_pip", s.autoPip)
            .putBoolean("stereo_downmix", s.stereoDownmix)
            .putInt("max_vol_boost", s.maxVolumeBoost)
            .putString("sub_font_family", s.subFontFamily)
            .putInt("sub_font_size", s.subFontSize)
            .putBoolean("sub_bold", s.subBold)
            .putFloat("sub_spacing", s.subSpacing)
            .putFloat("sub_border_size", s.subBorderSize)
            .putFloat("sub_shadow_offset", s.subShadowOffset)
            .putInt("sub_margin_y", s.subMarginY)
            .putString("sub_color", s.subColorHex)
            .putString("sub_bg", s.subBgMode)
            .putString("sub_ass_override", s.subAssOverride)
            .putBoolean("embedded_fonts", s.embeddedFonts)
            .putString("sub_codepage", s.subCodepage)
            .putBoolean("swipe_gestures", s.swipeGesturesEnabled)
            .putInt("double_tap_seek", s.doubleTapSeekSec)
            .putString("mpv_conf", s.customMpvConf)
            .apply()
    }

    fun saveLastPlayed(uri: String, title: String, folder: String) {
        prefs.edit()
            .putString("last_uri", uri)
            .putString("last_title", title)
            .putString("last_folder", folder)
            .apply()
    }

    fun getLastPlayedUri(): String? = prefs.getString("last_uri", null)
    fun getLastPlayedTitle(): String? = prefs.getString("last_title", null)
    fun getLastPlayedFolder(): String? = prefs.getString("last_folder", null)

    fun savePosition(uri: String, positionSec: Double, durationSec: Double) {
        val key = "pos_${uri.hashCode()}"
        val durKey = "dur_${uri.hashCode()}"
        val saved = if (durationSec > 10.0 && positionSec / durationSec > 0.96) 0.0 else positionSec
        prefs.edit()
            .putFloat(key, saved.toFloat())
            .putFloat(durKey, durationSec.toFloat())
            .apply()
    }

    fun getPosition(uri: String): Double =
        prefs.getFloat("pos_${uri.hashCode()}", 0f).toDouble()

    fun getSavedDuration(uri: String): Double =
        prefs.getFloat("dur_${uri.hashCode()}", 0f).toDouble()
}
