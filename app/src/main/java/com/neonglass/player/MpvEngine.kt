package com.neonglass.player

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.view.Surface
import dev.jdtech.mpv.MPVLib
import java.io.File

data class MpvTrack(
    val id: Int,
    val type: String,
    val title: String,
    val lang: String,
    val codec: String,
    val channels: Int,
    val selected: Boolean
)

data class MpvChapter(
    val index: Int,
    val title: String,
    val timeSec: Double
)

data class PlaybackStats(
    val videoCodec: String = "-",
    val resolution: String = "-",
    val fps: String = "-",
    val hwdecActive: String = "-",
    val droppedFrames: Int = 0,
    val audioCodec: String = "-",
    val audioChannels: String = "-",
    val cacheSeconds: String = "-",
    val colorInfo: String = "-",
    val bitrateMbps: String = "-"
)

class MpvEngine(private val context: Context) {
    private var mpv: MPVLib? = null
    private var subFontsDirPath: String? = null

    fun init(settings: AppSettings) {
        val instance = MPVLib.create(context) ?: return
        mpv = instance

        subFontsDirPath = prepareSubtitleFonts()

        // Base Android rendering + 4K HEVC 10-bit / HDR defaults
        instance.setOptionString("vo", settings.voMode)
        instance.setOptionString("gpu-context", "android")
        instance.setOptionString("opengl-es", "yes")
        instance.setOptionString("hwdec", settings.hwDecMode)
        instance.setOptionString("hwdec-codecs", "h264,hevc,vp8,vp9,av1")
        instance.setOptionString("ao", "audiotrack")
        instance.setOptionString("audio-channels", if (settings.stereoDownmix) "stereo" else "auto-safe")
        instance.setOptionString("video-sync", "audio")
        instance.setOptionString("framedrop", settings.frameDrop)
        instance.setOptionString("keepaspect", "yes")
        instance.setOptionString("keep-open", "yes")

        // HDR10 / Dolby Vision tone-mapping tuned for 10-bit AMOLED
        instance.setOptionString("tone-mapping", settings.toneMapping)
        instance.setOptionString("hdr-compute-peak", "no")
        instance.setOptionString("target-trc", "auto")

        // Demuxer cache
        instance.setOptionString("cache", "yes")
        instance.setOptionString("demuxer-max-bytes", settings.cacheSize)
        instance.setOptionString("demuxer-max-back-bytes", settings.backCacheSize)

        // Subtitle font dir & crisp defaults (prevents thin / joined letters)
        subFontsDirPath?.let { instance.setOptionString("sub-fonts-dir", it) }
        instance.setOptionString("embeddedfonts", if (settings.embeddedFonts) "yes" else "no")
        instance.setOptionString("sub-scale-by-window", "yes")
        instance.setOptionString("sub-use-margins", "yes")
        instance.setOptionString("sub-ass-force-margins", "yes")
        instance.setOptionString("sub-fix-timing", "yes")
        instance.setOptionString("sub-codepage", settings.subCodepage)

        // Apply custom mpv.conf before init
        applyConfLines(settings.customMpvConf, startup = true)

        instance.init()
        applySubtitleStyle(settings)
    }

    /**
     * Copies readable system Latin + Tamil fonts (when present on device)
     * into app internal storage so libass renders bold, well-spaced glyphs
     * instead of thin fallback strokes.
     */
    private fun prepareSubtitleFonts(): String? = runCatching {
        val outDir = File(context.filesDir, "subfonts").apply { mkdirs() }
        val candidates = listOf(
            "NotoSansTamil-Bold.ttf",
            "NotoSansTamil-Regular.ttf",
            "NotoSans-Bold.ttf",
            "NotoSans-Regular.ttf",
            "Roboto-Bold.ttf",
            "Roboto-Regular.ttf"
        )
        var copied = 0
        for (name in candidates) {
            val src = File("/system/fonts", name)
            val dst = File(outDir, name)
            if (src.exists() && src.canRead()) {
                if (!dst.exists() || dst.length() != src.length()) {
                    src.inputStream().use { input ->
                        dst.outputStream().use { output -> input.copyTo(output) }
                    }
                }
                copied++
            }
        }
        if (copied > 0) outDir.absolutePath else null
    }.getOrNull()

    fun applySubtitleStyle(s: AppSettings) {
        val instance = mpv ?: return
        val bgHex = when (s.subBgMode) {
            "Black" -> "#E6000000"
            "Translucent" -> "#80000000"
            else -> "#00000000"
        }
        val fontName = if (s.subFontFamily == "Auto") "sans-serif" else s.subFontFamily
        runCatching {
            instance.setPropertyString("sub-font", fontName)
            instance.setPropertyInt("sub-font-size", s.subFontSize.coerceIn(20, 96))
            instance.setPropertyBoolean("sub-bold", s.subBold)
            instance.setPropertyDouble("sub-spacing", s.subSpacing.toDouble())
            instance.setPropertyDouble("sub-border-size", s.subBorderSize.toDouble())
            instance.setPropertyString("sub-border-color", "#FF000000")
            instance.setPropertyDouble("sub-shadow-offset", s.subShadowOffset.toDouble())
            instance.setPropertyString("sub-shadow-color", "#AA000000")
            instance.setPropertyInt("sub-margin-y", s.subMarginY.coerceIn(10, 120))
            instance.setPropertyString("sub-color", s.subColorHex)
            instance.setPropertyString("sub-back-color", bgHex)
            instance.setPropertyString("sub-ass-override", s.subAssOverride)
            instance.setPropertyString("sub-ass-force-margins", if (s.subAssOverride == "force" || s.subAssOverride == "strip") "yes" else "no")
            instance.setPropertyString("sub-codepage", s.subCodepage)
            instance.setPropertyBoolean("embeddedfonts", s.embeddedFonts)
        }
    }

    fun applyPreset(preset: String) {
        val instance = mpv ?: return
        when (preset) {
            PRESET_BALANCED_4K -> {
                instance.setPropertyString("hwdec", "mediacodec")
                instance.setPropertyString("tone-mapping", "bt.2446a")
                instance.setPropertyString("framedrop", "decoder+vo")
                instance.setPropertyString("demuxer-max-bytes", "150MiB")
                instance.setPropertyString("demuxer-max-back-bytes", "55MiB")
                instance.setPropertyInt("vd-lavc-threads", 0)
                instance.setPropertyString("vd-lavc-skiploopfilter", "default")
            }
            PRESET_ULTRA_CACHE -> {
                instance.setPropertyString("hwdec", "mediacodec-copy")
                instance.setPropertyString("tone-mapping", "hable")
                instance.setPropertyString("framedrop", "decoder+vo")
                instance.setPropertyString("demuxer-max-bytes", "512MiB")
                instance.setPropertyString("demuxer-max-back-bytes", "120MiB")
                instance.setPropertyString("opengl-pbo", "yes")
            }
            PRESET_CPU_FALLBACK -> {
                instance.setPropertyString("hwdec", "no")
                instance.setPropertyInt("vd-lavc-threads", 8)
                instance.setPropertyString("vd-lavc-skiploopfilter", "all")
                instance.setPropertyString("framedrop", "decoder+vo")
                instance.setPropertyString("demuxer-max-bytes", "150MiB")
                instance.setPropertyString("demuxer-max-back-bytes", "55MiB")
            }
        }
    }

    fun applyConfLines(customConf: String, startup: Boolean = false) {
        val instance = mpv ?: return
        customConf.lines().forEach { raw ->
            val line = raw.trim()
            if (line.isNotEmpty() && !line.startsWith("#") && line.contains("=")) {
                val (k, v) = line.split("=", limit = 2)
                val key = k.trim()
                val value = v.trim()
                if (startup) {
                    runCatching { instance.setOptionString(key, value) }
                } else {
                    runCatching { instance.setPropertyString(key, value) }
                }
            }
        }
    }

    fun attachSurface(surface: Surface) {
        mpv?.attachSurface(surface)
        mpv?.setOptionString("force-window", "yes")
    }

    fun setSurfaceSize(width: Int, height: Int) {
        if (width > 0 && height > 0) {
            mpv?.setPropertyString("android-surface-size", "${width}x${height}")
        }
    }

    fun detachSurface() {
        mpv?.detachSurface()
    }

    fun playUri(uri: String) {
        mpv?.command(arrayOf("loadfile", uri))
        mpv?.setPropertyBoolean("pause", false)
    }

    fun stop() = mpv?.command(arrayOf("stop"))
    fun setPaused(paused: Boolean) = mpv?.setPropertyBoolean("pause", paused)
    fun togglePause() = mpv?.command(arrayOf("cycle", "pause"))
    fun isPaused(): Boolean = mpv?.getPropertyBoolean("pause") ?: false
    fun seekRelative(seconds: Int) = mpv?.command(arrayOf("seek", seconds.toString(), "relative"))
    fun seekAbsolute(seconds: Double) = mpv?.command(arrayOf("seek", seconds.toString(), "absolute"))
    fun getTimePosSeconds(): Double = mpv?.getPropertyDouble("time-pos") ?: 0.0
    fun getDurationSeconds(): Double = mpv?.getPropertyDouble("duration") ?: 0.0

    fun setVolume(vol: Double) = mpv?.setPropertyDouble("volume", vol.coerceIn(0.0, 200.0))
    fun setSpeed(speed: Double) = mpv?.setPropertyDouble("speed", speed.coerceIn(0.25, 4.0))
    fun setHwDec(mode: String) = mpv?.setPropertyString("hwdec", mode)
    fun setToneMapping(tm: String) = mpv?.setPropertyString("tone-mapping", tm)
    fun setFrameDrop(mode: String) = mpv?.setPropertyString("framedrop", mode)
    fun setStereoDownmix(enabled: Boolean) =
        mpv?.setPropertyString("audio-channels", if (enabled) "stereo" else "auto-safe")
    fun setCacheSize(size: String) = mpv?.setPropertyString("demuxer-max-bytes", size)
    fun setAudioDelay(sec: Double) = mpv?.setPropertyDouble("audio-delay", sec)
    fun setSubDelay(sec: Double) = mpv?.setPropertyDouble("sub-delay", sec)
    fun setVideoRotate(degrees: Int) = mpv?.setPropertyInt("video-rotate", degrees % 360)

    // Video Equalizer (-100 to 100)
    fun setBrightness(v: Int) = mpv?.setPropertyInt("brightness", v.coerceIn(-100, 100))
    fun setContrast(v: Int) = mpv?.setPropertyInt("contrast", v.coerceIn(-100, 100))
    fun setSaturation(v: Int) = mpv?.setPropertyInt("saturation", v.coerceIn(-100, 100))
    fun setGamma(v: Int) = mpv?.setPropertyInt("gamma", v.coerceIn(-100, 100))
    fun setHue(v: Int) = mpv?.setPropertyInt("hue", v.coerceIn(-100, 100))
    fun resetEqualizer() {
        setBrightness(0); setContrast(0); setSaturation(0); setGamma(0); setHue(0)
    }

    // A-B Loop
    fun setAbLoopA() {
        val t = getTimePosSeconds()
        mpv?.setPropertyDouble("ab-loop-a", t)
    }

    fun setAbLoopB() {
        val t = getTimePosSeconds()
        mpv?.setPropertyDouble("ab-loop-b", t)
    }

    fun clearAbLoop() {
        mpv?.setPropertyString("ab-loop-a", "no")
        mpv?.setPropertyString("ab-loop-b", "no")
    }

    fun setAspectMode(mode: String) {
        when (mode) {
            "Fit" -> {
                mpv?.setPropertyString("video-aspect-override", "-1")
                mpv?.setPropertyDouble("panscan", 0.0)
                mpv?.setPropertyString("keepaspect", "yes")
            }
            "Fill" -> {
                mpv?.setPropertyString("video-aspect-override", "-1")
                mpv?.setPropertyDouble("panscan", 1.0)
                mpv?.setPropertyString("keepaspect", "yes")
            }
            "Stretch" -> {
                mpv?.setPropertyDouble("panscan", 0.0)
                mpv?.setPropertyString("keepaspect", "no")
            }
            "16:9" -> {
                mpv?.setPropertyDouble("panscan", 0.0)
                mpv?.setPropertyString("keepaspect", "yes")
                mpv?.setPropertyString("video-aspect-override", "16:9")
            }
            "4:3" -> {
                mpv?.setPropertyDouble("panscan", 0.0)
                mpv?.setPropertyString("keepaspect", "yes")
                mpv?.setPropertyString("video-aspect-override", "4:3")
            }
            "21:9" -> {
                mpv?.setPropertyDouble("panscan", 0.0)
                mpv?.setPropertyString("keepaspect", "yes")
                mpv?.setPropertyString("video-aspect-override", "21:9")
            }
        }
    }

    fun getTracks(trackType: String): List<MpvTrack> {
        val instance = mpv ?: return emptyList()
        val count = instance.getPropertyInt("track-list/count") ?: 0
        val result = mutableListOf<MpvTrack>()
        for (i in 0 until count) {
            val type = instance.getPropertyString("track-list/$i/type") ?: continue
            if (type == trackType) {
                result.add(
                    MpvTrack(
                        id = instance.getPropertyInt("track-list/$i/id") ?: continue,
                        type = type,
                        title = instance.getPropertyString("track-list/$i/title").orEmpty(),
                        lang = instance.getPropertyString("track-list/$i/lang").orEmpty(),
                        codec = instance.getPropertyString("track-list/$i/codec").orEmpty(),
                        channels = instance.getPropertyInt("track-list/$i/demux-channel-count") ?: 0,
                        selected = instance.getPropertyBoolean("track-list/$i/selected") ?: false
                    )
                )
            }
        }
        return result
    }

    fun selectAudioTrack(trackId: Int) {
        if (trackId <= 0) mpv?.setPropertyString("aid", "no")
        else mpv?.setPropertyInt("aid", trackId)
    }

    fun selectSubTrack(trackId: Int) {
        if (trackId <= 0) mpv?.setPropertyString("sid", "no")
        else mpv?.setPropertyInt("sid", trackId)
    }

    /**
     * Copies a user-selected content:// subtitle file into app cache
     * and attaches it directly to MPV via a real filesystem path.
     */
    fun addExternalSubtitleFromUri(uri: Uri): String? = runCatching {
        var displayName = "external_sub.srt"
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) displayName = c.getString(0) ?: displayName
        }
        val ext = displayName.substringAfterLast('.', "srt").lowercase()
        val safeFile = File(context.cacheDir, "ext_sub_${System.currentTimeMillis()}.$ext")
        context.contentResolver.openInputStream(uri)?.use { input ->
            safeFile.outputStream().use { output -> input.copyTo(output) }
        } ?: return null
        mpv?.command(arrayOf("sub-add", safeFile.absolutePath, "select"))
        displayName
    }.getOrNull()

    fun getChapters(): List<MpvChapter> {
        val instance = mpv ?: return emptyList()
        val count = instance.getPropertyInt("chapter-list/count") ?: 0
        val out = mutableListOf<MpvChapter>()
        for (i in 0 until count) {
            out.add(
                MpvChapter(
                    index = i,
                    title = instance.getPropertyString("chapter-list/$i/title") ?: "Chapter ${i + 1}",
                    timeSec = instance.getPropertyDouble("chapter-list/$i/time") ?: 0.0
                )
            )
        }
        return out
    }

    fun jumpToChapter(index: Int) = mpv?.setPropertyInt("chapter", index)

    fun getStats(): PlaybackStats {
        val instance = mpv ?: return PlaybackStats()
        val w = instance.getPropertyInt("width") ?: 0
        val h = instance.getPropertyInt("height") ?: 0
        val fpsRaw = instance.getPropertyDouble("estimated-vf-fps") ?: 0.0
        val brRaw = instance.getPropertyDouble("video-bitrate") ?: 0.0
        val cacheRaw = instance.getPropertyDouble("demuxer-cache-duration") ?: 0.0
        val primaries = instance.getPropertyString("video-params/primaries").orEmpty()
        val gamma = instance.getPropertyString("video-params/gamma").orEmpty()
        val chCount = instance.getPropertyInt("audio-params/channel-count") ?: 0
        return PlaybackStats(
            videoCodec = instance.getPropertyString("video-codec") ?: "-",
            resolution = if (w > 0 && h > 0) "${w}x${h}" else "-",
            fps = if (fpsRaw > 0.0) "%.2f fps".format(fpsRaw) else "-",
            hwdecActive = instance.getPropertyString("hwdec-current") ?: "software",
            droppedFrames = instance.getPropertyInt("frame-drop-count") ?: 0,
            audioCodec = instance.getPropertyString("audio-codec") ?: "-",
            audioChannels = if (chCount > 0) "${chCount} ch" else "-",
            cacheSeconds = "%.1f s".format(cacheRaw),
            colorInfo = listOf(primaries, gamma).filter { it.isNotBlank() }.joinToString(" / ").ifBlank { "-" },
            bitrateMbps = if (brRaw > 0.0) "%.2f Mbps".format(brRaw / 1_000_000.0) else "-"
        )
    }

    fun destroy() {
        mpv?.destroy()
        mpv = null
    }
}
