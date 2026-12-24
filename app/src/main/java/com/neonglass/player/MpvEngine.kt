package com.neonglass.player

import android.content.Context
import android.view.Surface
import dev.jdtech.mpv.MPVLib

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
        instance.setOptionString("video-sync", "audio")
        instance.setOptionString("framedrop", "decoder+vo")

        // Tone-mapping for HDR10 / Dolby Vision on 10-bit AMOLED
        instance.setOptionString("tone-mapping", "bt.2446a")
        instance.setOptionString("hdr-compute-peak", "no")
        instance.setOptionString("target-trc", "auto")

        // Smooth 4K cache
        instance.setOptionString("cache", "yes")
        instance.setOptionString("demuxer-max-bytes", "150MiB")
        instance.setOptionString("demuxer-max-back-bytes", "55MiB")

        // Apply user's custom mpv.conf lines
        customConf.lines().forEach { line ->
            val clean = line.trim()
            if (clean.isNotEmpty() && !clean.startsWith("#") && clean.contains("=")) {
                val (k, v) = clean.split("=", limit = 2)
                instance.setOptionString(k.trim(), v.trim())
            }
        }

        instance.init()
    }

    fun attachSurface(surface: Surface) {
        mpv?.attachSurface(surface)
        mpv?.setOptionString("force-window", "yes")
    }

    fun detachSurface() {
        mpv?.detachSurface()
    }

    fun playUri(uri: String) {
        mpv?.command(arrayOf("loadfile", uri))
    }

    fun togglePause() = mpv?.command(arrayOf("cycle", "pause"))
    fun seekRelative(seconds: Int) = mpv?.command(arrayOf("seek", seconds.toString(), "relative"))
    fun setSpeed(speed: Double) = mpv?.setPropertyDouble("speed", speed)
    fun cycleAudioTrack() = mpv?.command(arrayOf("cycle", "audio"))
    fun cycleSubTrack() = mpv?.command(arrayOf("cycle", "sub"))
    fun setHwDec(mode: String) = mpv?.setPropertyString("hwdec", mode) // "mediacodec" or "no"
    fun addExternalSubtitle(srtPath: String) = mpv?.command(arrayOf("sub-add", srtPath, "select"))

    fun destroy() {
        mpv?.destroy()
        mpv = null
    }
}
