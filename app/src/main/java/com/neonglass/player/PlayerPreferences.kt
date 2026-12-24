package com.neonglass.player

import android.content.Context
import android.content.SharedPreferences

const val PRESET_BALANCED_4K = "Balanced 4K HDR"
const val PRESET_ULTRA_CACHE = "Ultra Cache 4K"
const val PRESET_CPU_FALLBACK = "CPU Fallback"

val DEFAULT_MPV_CONF = """# --- Video & Hardware Decoding (4K HEVC 10-Bit HDR / Redmi Note 13 5G) ---
vo=gpu
gpu-context=android
opengl-es=yes
hwdec=mediacodec
# hwdec=mediacodec-copy
hwdec-codecs=h264,hevc,vp8,vp9,av1
video-sync=audio
framedrop=decoder+vo
tone-mapping=bt.2446a
hdr-compute-peak=no
target-trc=auto

# --- Audio ---
ao=audiotrack
audio-channels=stereo
volume-max=200

# --- Demuxer Cache ---
cache=yes
demuxer-max-bytes=150MiB
demuxer-max-back-bytes=55MiB

# --- Subtitles: Bold, Spaced & Live Font Switching ---
embeddedfonts=no
sub-ass-override=strip
sub-bold=yes
sub-font="Noto Sans"
sub-font-size=56
sub-scale=1.0
sub-scale-by-window=yes
sub-use-margins=yes
sub-ass-force-margins=yes
sub-fix-timing=yes
sub-spacing=1.8
sub-border-size=3.0
sub-shadow-offset=1.8
sub-margin-y=36
sub-color="#FFFFFFFF"
sub-border-color="#FF000000"
sub-back-color="#00000000"

# --- Forced Subtitles & Track Selection ---
sid=auto
sub-auto=fuzzy
alang=ta,en
slang=en,ta
subs-with-matching-audio=forced
sub-forced-events-only=no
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
    val maxVolumeBoost: Int = 200,
    // Subtitles (unified across UI, MpvSubtitleManager & mpv.conf)
    val subFontFamily: String = "Noto Sans",
    val subFontSize: Int = 56,            // mpv pixel scale (24..90)
    val subBold: Boolean = true,
    val subSpacing: Float = 1.8f,         // Use 0.0 for Tamil / Indic scripts so vowel marks stay joined properly
    val subBorderSize: Float = 3.0f,      // crisp outline without merging adjacent glyphs
    val subShadowOffset: Float = 1.8f,
    val subMarginY: Int = 36,
    val subColorHex: String = "#FFFFFFFF",
    val subBorderColorHex: String = "#FF000000",
    val subBgMode: String = "None",       // None, Translucent, Black
    val subAssOverride: String = "strip", // strip, force, yes, no
    val embeddedFonts: Boolean = false,
    val subCodepage: String = "auto",
    // Forced subtitles & language preference
    val forcedOnlyMode: Boolean = false,
    val preferredAudioLangs: String = "ta,en",
    val preferredSubLangs: String = "en,ta",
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

val SUB_FONT_OPTIONS = listOf(
    "Noto Sans",
    "Noto Sans Tamil",
    "Roboto",
    "DejaVu Sans",
    "Liberation Serif",
    "Liberation Mono"
)

val ASS_OVERRIDE_OPTIONS = listOf("strip", "force", "yes", "no")
val PRESET_OPTIONS = listOf(PRESET_BALANCED_4K, PRESET_ULTRA_CACHE, PRESET_CPU_FALLBACK)

fun subBgHexForMode(mode: String): String = when (mode) {
    "Black" -> "#E6000000"
    "Translucent" -> "#80000000"
    else -> "#00000000"
}

class PlayerPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("neonglass_mpv_prefs", Context.MODE_PRIVATE)

    fun loadSettings(): AppSettings {
        val rawFont = prefs.getString("sub_font_family", "Noto Sans") ?: "Noto Sans"
        val normalizedFont = when (rawFont) {
            "Auto", "sans-serif", "" -> "Noto Sans"
            else -> if (rawFont in SUB_FONT_OPTIONS) rawFont else "Noto Sans"
        }
        val rawOverride = prefs.getString("sub_ass_override", "strip") ?: "strip"
        val normalizedOverride = if (rawOverride in ASS_OVERRIDE_OPTIONS) rawOverride else "strip"

        return AppSettings(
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
            maxVolumeBoost = prefs.getInt("max_vol_boost", 200),
            subFontFamily = normalizedFont,
            subFontSize = prefs.getInt("sub_font_size", 56),
            subBold = prefs.getBoolean("sub_bold", true),
            subSpacing = prefs.getFloat("sub_spacing", 1.8f),
            subBorderSize = prefs.getFloat("sub_border_size", 3.0f),
            subShadowOffset = prefs.getFloat("sub_shadow_offset", 1.8f),
            subMarginY = prefs.getInt("sub_margin_y", 36),
            subColorHex = prefs.getString("sub_color", "#FFFFFFFF") ?: "#FFFFFFFF",
            subBorderColorHex = prefs.getString("sub_border_color", "#FF000000") ?: "#FF000000",
            subBgMode = prefs.getString("sub_bg", "None") ?: "None",
            subAssOverride = normalizedOverride,
            embeddedFonts = prefs.getBoolean("embedded_fonts", false),
            subCodepage = prefs.getString("sub_codepage", "auto") ?: "auto",
            forcedOnlyMode = prefs.getBoolean("forced_only_mode", false),
            preferredAudioLangs = prefs.getString("preferred_audio_langs", "ta,en") ?: "ta,en",
            preferredSubLangs = prefs.getString("preferred_sub_langs", "en,ta") ?: "en,ta",
            swipeGesturesEnabled = prefs.getBoolean("swipe_gestures", true),
            doubleTapSeekSec = prefs.getInt("double_tap_seek", 10),
            customMpvConf = prefs.getString("mpv_conf", DEFAULT_MPV_CONF) ?: DEFAULT_MPV_CONF
        )
    }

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
            .putString("sub_border_color", s.subBorderColorHex)
            .putString("sub_bg", s.subBgMode)
            .putString("sub_ass_override", s.subAssOverride)
            .putBoolean("embedded_fonts", s.embeddedFonts)
            .putString("sub_codepage", s.subCodepage)
            .putBoolean("forced_only_mode", s.forcedOnlyMode)
            .putString("preferred_audio_langs", s.preferredAudioLangs)
            .putString("preferred_sub_langs", s.preferredSubLangs)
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
