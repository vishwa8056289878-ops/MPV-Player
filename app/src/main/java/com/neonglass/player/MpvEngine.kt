package com.neonglass.player

import android.content.Context
import android.view.Surface
import dev.jdtech.mpv.MPVLib
import java.io.File
import java.util.Locale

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
    @Volatile private var destroyed = false

    private val isAlive: () -> Boolean = { !destroyed && mpv != null }

    fun init(settings: AppSettings) {
        val instance = MPVLib.create(context) ?: return
        mpv = instance
        destroyed = false

        // 1. Copy bundled fonts & default mpv.conf, set config-dir & sub-fonts-dir BEFORE init()
        MpvSubtitleManager.configurePathsBeforeInit(context, instance)

        // 2. Base Android rendering + 4K HEVC 10-bit / HDR defaults
        instance.setOptionString("vo", settings.voMode)
        instance.setOptionString("gpu-context", "android")
        instance.setOptionString("opengl-es", "yes")
        instance.setOptionString("hwdec", settings.hwDecMode)
        instance.setOptionString("hwdec-codecs", "h264,hevc,vp8,vp9,av1")
        instance.setOptionString("ao", "audiotrack")
        instance.setOptionString("audio-channels", if (settings.stereoDownmix) "stereo" else "auto-safe")
        instance.setOptionString("volume-max", settings.maxVolumeBoost.coerceIn(100, 200).toString())
        instance.setOptionString("video-sync", "audio")
        instance.setOptionString("framedrop", settings.frameDrop)
        instance.setOptionString("keepaspect", "yes")
        instance.setOptionString("keep-open", "yes")
        instance.setOptionString("tone-mapping", settings.toneMapping)
        instance.setOptionString("hdr-compute-peak", "no")
        instance.setOptionString("target-trc", "auto")
        instance.setOptionString("cache", "yes")
        instance.setOptionString("demuxer-max-bytes", settings.cacheSize)
        instance.setOptionString("demuxer-max-back-bytes", settings.backCacheSize)

        // 3. Apply custom mpv.conf lines (with safe quote & inline comment stripping)
        applyConfLines(settings.customMpvConf, startup = true)

        // 4. Enforce saved UI subtitle settings before init() so frame 1 renders bold & spaced
        MpvSubtitleManager.applySubtitleOptionsBeforeInit(instance, settings)

        instance.init()

        // 5. Re-apply subtitle style right after init() so stale filesDir/mpv.conf doesn't override UI
        MpvSubtitleManager.applySubtitleStyle(instance, settings, forceReload = false, isAlive = isAlive)
    }

    fun applySubtitleStyle(settings: AppSettings, forceReload: Boolean = false) {
        val instance = mpv ?: return
        if (destroyed) return
        MpvSubtitleManager.applySubtitleStyle(instance, settings, forceReload, isAlive)
    }

    fun refreshActiveSubtitleTrack() {
        val instance = mpv ?: return
        if (destroyed) return
        MpvSubtitleManager.refreshActiveSubtitleTrack(instance, isAlive)
    }

    fun collectSidecarSubtitles(videoUriOrPath: String): List<Pair<File, String>> =
        MpvSubtitleManager.collectSidecarSubtitles(context, videoUriOrPath)

    fun finishFileLoaded(
        sidecars: List<Pair<File, String>>,
        settings: AppSettings
    ): SubtitleTrackInfo? {
        val instance = mpv ?: return null
        if (destroyed) return null
        MpvSubtitleManager.applySubtitleStyle(instance, settings, forceReload = false, isAlive = isAlive)
        if (sidecars.isNotEmpty()) {
            MpvSubtitleManager.attachSidecars(instance, sidecars, autoSelectForced = true)
        }
        val forcedPicked = if (settings.forcedOnlyMode) {
            MpvSubtitleManager.selectBestForcedTrack(instance, isAlive)
        } else {
            MpvSubtitleManager.refreshActiveSubtitleTrack(instance, isAlive)
            null
        }
        return forcedPicked
    }

    fun getSubtitleTracks(): List<SubtitleTrackInfo> {
        val instance = mpv ?: return emptyList()
        if (destroyed) return emptyList()
        return MpvSubtitleManager.loadSubtitleTracks(instance)
    }

    fun selectSubtitleTrack(track: SubtitleTrackInfo?, forcedOnly: Boolean) {
        val instance = mpv ?: return
        if (destroyed) return
        MpvSubtitleManager.selectTrack(instance, track, forcedOnly, isAlive)
    }

    fun selectBestForcedTrack(): SubtitleTrackInfo? {
        val instance = mpv ?: return null
        if (destroyed) return null
        return MpvSubtitleManager.selectBestForcedTrack(instance, isAlive)
    }

    fun attachExternalSubtitleFile(file: File, displayName: String, settings: AppSettings) {
        val instance = mpv ?: return
        if (destroyed) return
        MpvSubtitleManager.attachExternalSubtitleFile(instance, file, displayName)
        MpvSubtitleManager.applySubtitleStyle(instance, settings, forceReload = true, isAlive = isAlive)
    }

    fun applyPreset(preset: String) {
        val instance = mpv ?: return
        if (destroyed) return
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

    fun saveAndApplyConf(customConf: String) {
        MpvSubtitleManager.saveMpvConf(context, customConf)
        applyConfLines(customConf, startup = false)
        if (customConf.contains("sub-") || customConf.contains("embeddedfonts")) {
            refreshActiveSubtitleTrack()
        }
    }

    /**
     * Parses mpv.conf key=value lines cleanly: strips surrounding quotes (so
     * sub-font="Noto Sans" and sub-color="#FFFFFFFF" work via setOptionString/setPropertyString)
     * and ignores trailing # comments outside quotes.
     */
    fun applyConfLines(customConf: String, startup: Boolean = false) {
        val instance = mpv ?: return
        if (destroyed) return
        customConf.lines().forEach { raw ->
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#") || !trimmed.contains("=")) return@forEach

            val (rawKey, rawVal) = trimmed.split("=", limit = 2)
            val key = rawKey.trim()
            if (key.isEmpty()) return@forEach

            val value = stripInlineCommentAndQuotes(rawVal)
            if (startup) {
                runCatching { instance.setOptionString(key, value) }
            } else {
                runCatching { instance.setPropertyString(key, value) }
            }
        }
    }

    private fun stripInlineCommentAndQuotes(raw: String): String {
        val s = raw.trim()
        if (s.startsWith('"')) {
            val endQuote = s.indexOf('"', 1)
            return if (endQuote > 1) s.substring(1, endQuote) else s.drop(1)
        }
        if (s.startsWith("'")) {
            val endQuote = s.indexOf("'", 1)
            return if (endQuote > 1) s.substring(1, endQuote) else s.drop(1)
        }
        val hashIdx = s.indexOf('#')
        return (if (hashIdx >= 0) s.substring(0, hashIdx) else s).trim()
    }

    fun attachSurface(surface: Surface) {
        val instance = mpv ?: return
        if (destroyed) return
        instance.attachSurface(surface)
        runCatching { instance.setPropertyString("force-window", "yes") }
    }

    fun setSurfaceSize(width: Int, height: Int) {
        if (!destroyed && width > 0 && height > 0) {
            mpv?.setPropertyString("android-surface-size", "${width}x${height}")
        }
    }

    fun detachSurface() {
        if (!destroyed) {
            mpv?.detachSurface()
        }
    }

    fun playUri(uri: String) {
        if (destroyed) return
        mpv?.command(arrayOf("loadfile", uri))
        mpv?.setPropertyBoolean("pause", false)
    }

    fun stop() {
        if (!destroyed) {
            MpvSubtitleManager.cancelPendingRefresh()
            mpv?.command(arrayOf("stop"))
        }
    }

    fun setPaused(paused: Boolean) { if (!destroyed) mpv?.setPropertyBoolean("pause", paused) }
    fun togglePause() { if (!destroyed) mpv?.command(arrayOf("cycle", "pause")) }
    fun isPaused(): Boolean = if (destroyed) false else (mpv?.getPropertyBoolean("pause") ?: false)
    fun seekRelative(seconds: Int) { if (!destroyed) mpv?.command(arrayOf("seek", seconds.toString(), "relative")) }
    fun seekAbsolute(seconds: Double) { if (!destroyed) mpv?.command(arrayOf("seek", seconds.toString(), "absolute")) }
    fun getTimePosSeconds(): Double = if (destroyed) 0.0 else (mpv?.getPropertyDouble("time-pos") ?: 0.0)
    fun getDurationSeconds(): Double = if (destroyed) 0.0 else (mpv?.getPropertyDouble("duration") ?: 0.0)
    fun getTrackCount(): Int = if (destroyed) 0 else (mpv?.getPropertyInt("track-list/count") ?: 0)
    fun getLoadedPath(): String = if (destroyed) "" else mpv?.getPropertyString("path").orEmpty()

    fun setVolume(vol: Double) { if (!destroyed) mpv?.setPropertyDouble("volume", vol.coerceIn(0.0, 200.0)) }
    fun setSpeed(speed: Double) { if (!destroyed) mpv?.setPropertyDouble("speed", speed.coerceIn(0.25, 4.0)) }
    fun setHwDec(mode: String) { if (!destroyed) mpv?.setPropertyString("hwdec", mode) }
    fun setToneMapping(tm: String) { if (!destroyed) mpv?.setPropertyString("tone-mapping", tm) }
    fun setFrameDrop(mode: String) { if (!destroyed) mpv?.setPropertyString("framedrop", mode) }
    fun setStereoDownmix(enabled: Boolean) {
        if (!destroyed) mpv?.setPropertyString("audio-channels", if (enabled) "stereo" else "auto-safe")
    }
    fun setCacheSize(size: String) { if (!destroyed) mpv?.setPropertyString("demuxer-max-bytes", size) }
    fun setAudioDelay(sec: Double) { if (!destroyed) mpv?.setPropertyDouble("audio-delay", sec) }
    fun setSubDelay(sec: Double) { if (!destroyed) mpv?.setPropertyDouble("sub-delay", sec) }
    fun setVideoRotate(degrees: Int) { if (!destroyed) mpv?.setPropertyInt("video-rotate", degrees % 360) }

    // Video Equalizer (-100 to 100)
    fun setBrightness(v: Int) { if (!destroyed) mpv?.setPropertyInt("brightness", v.coerceIn(-100, 100)) }
    fun setContrast(v: Int) { if (!destroyed) mpv?.setPropertyInt("contrast", v.coerceIn(-100, 100)) }
    fun setSaturation(v: Int) { if (!destroyed) mpv?.setPropertyInt("saturation", v.coerceIn(-100, 100)) }
    fun setGamma(v: Int) { if (!destroyed) mpv?.setPropertyInt("gamma", v.coerceIn(-100, 100)) }
    fun setHue(v: Int) { if (!destroyed) mpv?.setPropertyInt("hue", v.coerceIn(-100, 100)) }
    fun resetEqualizer() {
        setBrightness(0); setContrast(0); setSaturation(0); setGamma(0); setHue(0)
    }

    // A-B Loop
    fun setAbLoopA() {
        if (!destroyed) mpv?.setPropertyDouble("ab-loop-a", getTimePosSeconds())
    }
    fun setAbLoopB() {
        if (!destroyed) mpv?.setPropertyDouble("ab-loop-b", getTimePosSeconds())
    }
    fun clearAbLoop() {
        if (!destroyed) {
            mpv?.setPropertyString("ab-loop-a", "no")
            mpv?.setPropertyString("ab-loop-b", "no")
        }
    }

    fun setAspectMode(mode: String) {
        if (destroyed) return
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
        if (destroyed) return emptyList()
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
        if (destroyed) return
        if (trackId <= 0) mpv?.setPropertyString("aid", "no")
        else mpv?.setPropertyInt("aid", trackId)
    }

    fun getChapters(): List<MpvChapter> {
        val instance = mpv ?: return emptyList()
        if (destroyed) return emptyList()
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

    fun jumpToChapter(index: Int) { if (!destroyed) mpv?.setPropertyInt("chapter", index) }

    fun getStats(): PlaybackStats {
        val instance = mpv ?: return PlaybackStats()
        if (destroyed) return PlaybackStats()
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
            fps = if (fpsRaw > 0.0) String.format(Locale.US, "%.2f fps", fpsRaw) else "-",
            hwdecActive = instance.getPropertyString("hwdec-current") ?: "software",
            droppedFrames = instance.getPropertyInt("frame-drop-count") ?: 0,
            audioCodec = instance.getPropertyString("audio-codec") ?: "-",
            audioChannels = if (chCount > 0) "${chCount} ch" else "-",
            cacheSeconds = String.format(Locale.US, "%.1f s", cacheRaw),
            colorInfo = listOf(primaries, gamma).filter { it.isNotBlank() }.joinToString(" / ").ifBlank { "-" },
            bitrateMbps = if (brRaw > 0.0) String.format(Locale.US, "%.2f Mbps", brRaw / 1_000_000.0) else "-"
        )
    }

    fun destroy() {
        destroyed = true
        MpvSubtitleManager.cancelPendingRefresh()
        mpv?.destroy()
        mpv = null
    }
}
