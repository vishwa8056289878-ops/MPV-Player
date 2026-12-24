package com.neonglass.player

import android.content.Context
import android.view.Surface
import dev.jdtech.mpv.MPVLib

data class MpvTrack(
    val id: Int,
    val type: String, // "audio" or "sub"
    val title: String,
    val lang: String,
    val selected: Boolean
)

class MpvEngine(private val context: Context) {
    private var mpv: MPVLib? = null

    fun init(customConf: String = "") {
        val instance = MPVLib.create(context) ?: return
        mpv = instance

        // Core Android GPU + 4K HEVC 10-bit / HDR defaults
        instance.setOptionString("vo", "gpu")
        instance.setOptionString("gpu-context", "android")
        instance.setOptionString("opengl-es", "yes")
        instance.setOptionString("hwdec", "mediacodec")
        instance.setOptionString("hwdec-codecs", "h264,hevc,vp8,vp9,av1")
        instance.setOptionString("ao", "audiotrack")
        instance.setOptionString("audio-channels", "stereo")
        instance.setOptionString("video-sync", "audio")
        instance.setOptionString("framedrop", "decoder+vo")
        instance.setOptionString("keepaspect", "yes")

        // Tone-mapping for HDR10 / Dolby Vision on 10-bit AMOLED
        instance.setOptionString("tone-mapping", "bt.2446a")
        instance.setOptionString("hdr-compute-peak", "no")
        instance.setOptionString("target-trc", "auto")

        // Embedded subtitle styling: pure white, no background box
        instance.setOptionString("sub-color", "#FFFFFFFF")
        instance.setOptionString("sub-back-color", "#00000000")
        instance.setOptionString("sub-border-size", "2.5")
        instance.setOptionString("sub-shadow-offset", "1")

        // Smooth 4K cache
        instance.setOptionString("cache", "yes")
        instance.setOptionString("demuxer-max-bytes", "320MiB")
        instance.setOptionString("demuxer-max-back-bytes", "80MiB")

        applyCustomConf(customConf)
        instance.init()
    }

    fun applyCustomConf(customConf: String) {
        val instance = mpv ?: return
        customConf.lines().forEach { line ->
            val clean = line.trim()
            if (clean.isNotEmpty() && !clean.startsWith("#") && clean.contains("=")) {
                val (k, v) = clean.split("=", limit = 2)
                runCatching { instance.setPropertyString(k.trim(), v.trim()) }
                    .onFailure { runCatching { instance.setOptionString(k.trim(), v.trim()) } }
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
    fun togglePause() = mpv?.command(arrayOf("cycle", "pause"))
    fun isPaused(): Boolean = mpv?.getPropertyBoolean("pause") ?: false
    fun seekRelative(seconds: Int) = mpv?.command(arrayOf("seek", seconds.toString(), "relative"))
    fun seekAbsolute(seconds: Double) = mpv?.command(arrayOf("seek", seconds.toString(), "absolute"))
    fun getTimePosSeconds(): Double = mpv?.getPropertyDouble("time-pos") ?: 0.0
    fun getDurationSeconds(): Double = mpv?.getPropertyDouble("duration") ?: 0.0

    fun setVolume(vol: Double) = mpv?.setPropertyDouble("volume", vol) // 0.0 - 130.0
    fun setSpeed(speed: Double) = mpv?.setPropertyDouble("speed", speed)
    fun setHwDec(mode: String) = mpv?.setPropertyString("hwdec", mode) // mediacodec / mediacodec-copy / no
    fun setVo(vo: String) = mpv?.setPropertyString("vo", vo) // gpu / gpu-next
    fun setToneMapping(tm: String) = mpv?.setPropertyString("tone-mapping", tm)
    fun setFrameDrop(mode: String) = mpv?.setPropertyString("framedrop", mode)
    fun setStereoDownmix(enabled: Boolean) =
        mpv?.setPropertyString("audio-channels", if (enabled) "stereo" else "auto-safe")
    fun setCacheSize(size: String) = mpv?.setPropertyString("demuxer-max-bytes", size)
    fun setAudioDelay(sec: Double) = mpv?.setPropertyDouble("audio-delay", sec)
    fun setSubDelay(sec: Double) = mpv?.setPropertyDouble("sub-delay", sec)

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
        }
    }

    fun getTracks(trackType: String): List<MpvTrack> {
        val instance = mpv ?: return emptyList()
        val count = instance.getPropertyInt("track-list/count") ?: 0
        val result = mutableListOf<MpvTrack>()
        for (i in 0 until count) {
            val type = instance.getPropertyString("track-list/$i/type") ?: continue
            if (type == trackType) {
                val id = instance.getPropertyInt("track-list/$i/id") ?: continue
                val title = instance.getPropertyString("track-list/$i/title").orEmpty()
                val lang = instance.getPropertyString("track-list/$i/lang").orEmpty()
                val selected = instance.getPropertyBoolean("track-list/$i/selected") ?: false
                result.add(MpvTrack(id, type, title, lang, selected))
            }
        }
        return result
    }

    fun selectAudioTrack(trackId: Int) = mpv?.setPropertyInt("aid", trackId)
    fun selectSubTrack(trackId: Int) {
        if (trackId <= 0) mpv?.setPropertyString("sid", "no")
        else mpv?.setPropertyInt("sid", trackId)
    }

    fun destroy() {
        mpv?.destroy()
        mpv = null
    }
}
