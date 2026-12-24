package com.neonglass.player

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.OpenableColumns
import dev.jdtech.mpv.MPVLib
import java.io.File
import java.util.Locale

data class SubtitleTrackInfo(
    val id: Int,
    val lang: String,
    val title: String,
    val codec: String,
    val isForced: Boolean,
    val isDefault: Boolean,
    val isExternal: Boolean,
    val isSelected: Boolean
) {
    val isBitmap: Boolean
        get() = codec.lowercase(Locale.US) in setOf(
            "hdmv_pgs_subtitle",
            "pgssub",
            "dvd_subtitle",
            "dvb_subtitle",
            "xsub"
        )

    val looksForced: Boolean
        get() = isForced || title.contains("forced", ignoreCase = true)

    val displayLabel: String
        get() = buildString {
            append(
                when {
                    title.isNotBlank() -> title
                    lang.isNotBlank() -> lang.uppercase(Locale.US)
                    else -> "Subtitle #$id"
                }
            )
            if (lang.isNotBlank() && title.isNotBlank() &&
                !title.contains(lang, ignoreCase = true)
            ) {
                append(" [${lang.uppercase(Locale.US)}]")
            }
            if (isDefault) append(" [DEF]")
            if (looksForced) append(" [FORCED]")
            if (isBitmap) append(" [BITMAP]")
            if (isExternal) append(" [EXT]")
            if (codec.isNotBlank()) append(" ($codec)")
        }
}

object MpvSubtitleManager {

    private val subExtensions = setOf("srt", "ass", "ssa", "vtt")
    private val mainHandler = Handler(Looper.getMainLooper())
    private var refreshRunnable: Runnable? = null
    private var lastReloadKey: String? = null

    /**
     * Copies bundled Regular/Bold TTF files from assets/fonts/ to filesDir/fonts/
     * (with /system/fonts/ fallback if assets are empty) and writes filesDir/subfont.ttf.
     * Call BEFORE mpv.init().
     */
    fun prepareSubtitleFonts(context: Context): File {
        val fontsDir = File(context.filesDir, "fonts").apply { mkdirs() }

        // 1. Copy CI-bundled fonts from APK assets/fonts/
        runCatching {
            val assetList = context.assets.list("fonts").orEmpty()
            for (fileName in assetList) {
                val outFile = File(fontsDir, fileName)
                runCatching {
                    context.assets.open("fonts/$fileName").use { input ->
                        val bytes = input.readBytes()
                        if (bytes.isNotEmpty() && (!outFile.exists() || outFile.length() != bytes.size.toLong())) {
                            outFile.writeBytes(bytes)
                        }
                    }
                }
            }
        }

        // 2. Fallback to readable device system fonts if any core TTF is missing
        val fallbackSystemNames = listOf(
            "NotoSansTamil-Bold.ttf",
            "NotoSansTamil-Regular.ttf",
            "NotoSans-Bold.ttf",
            "NotoSans-Regular.ttf",
            "Roboto-Bold.ttf",
            "Roboto-Regular.ttf"
        )
        for (name in fallbackSystemNames) {
            val dst = File(fontsDir, name)
            if (dst.exists() && dst.length() > 0L) continue
            val src = File("/system/fonts", name)
            if (src.exists() && src.canRead()) {
                runCatching { src.copyTo(dst, overwrite = true) }
            }
        }

        // 3. Bold fallback font at config-dir root (filesDir/subfont.ttf)
        val subfontOut = File(context.filesDir, "subfont.ttf")
        val copiedAssetSubfont = runCatching {
            context.assets.open("subfont.ttf").use { input ->
                val bytes = input.readBytes()
                if (bytes.isNotEmpty()) {
                    if (!subfontOut.exists() || subfontOut.length() != bytes.size.toLong()) {
                        subfontOut.writeBytes(bytes)
                    }
                    true
                } else false
            }
        }.getOrDefault(false)

        if (!copiedAssetSubfont) {
            val backup = listOf("NotoSans-Bold.ttf", "DejaVuSans-Bold.ttf", "Roboto-Bold.ttf")
                .map { File(fontsDir, it) }
                .firstOrNull { it.exists() && it.length() > 0L }
            if (backup != null && (!subfontOut.exists() || subfontOut.length() != backup.length())) {
                runCatching { backup.copyTo(subfontOut, overwrite = true) }
            }
        }

        return fontsDir
    }

    /**
     * Writes default assets/mpv.conf into filesDir/mpv.conf on first run only
     * so user edits inside the in-app mpv.conf editor stay persistent.
     */
    fun ensureMpvConf(context: Context): File {
        val confFile = File(context.filesDir, "mpv.conf")
        if (!confFile.exists() || confFile.length() == 0L) {
            val copied = runCatching {
                context.assets.open("mpv.conf").use { input ->
                    confFile.outputStream().use { output -> input.copyTo(output) }
                }
                true
            }.getOrDefault(false)
            if (!copied) {
                runCatching { confFile.writeText(DEFAULT_MPV_CONF) }
            }
        }
        return confFile
    }

    fun saveMpvConf(context: Context, confText: String) {
        runCatching {
            File(context.filesDir, "mpv.conf").writeText(confText)
        }
    }

    /**
     * Call BEFORE mpv.init() to point libmpv at config-dir and bundled fonts.
     */
    fun configurePathsBeforeInit(context: Context, mpv: MPVLib) {
        val fontsDir = prepareSubtitleFonts(context)
        ensureMpvConf(context)
        runCatching {
            mpv.setOptionString("config", "yes")
            mpv.setOptionString("config-dir", context.filesDir.absolutePath)
            mpv.setOptionString("sub-fonts-dir", fontsDir.absolutePath)
        }
    }

    /**
     * Call AFTER applyConfLines(startup = true) and BEFORE mpv.init()
     * so saved UI subtitle preferences take effect from frame 1.
     */
    fun applySubtitleOptionsBeforeInit(mpv: MPVLib, s: AppSettings) {
        val bgHex = subBgHexForMode(s.subBgMode)
        val forcedVal = if (s.forcedOnlyMode) "yes" else "no"
        runCatching {
            mpv.setOptionString("embeddedfonts", if (s.embeddedFonts) "yes" else "no")
            mpv.setOptionString("sub-ass-override", s.subAssOverride)
            mpv.setOptionString("sub-bold", if (s.subBold) "yes" else "no")
            mpv.setOptionString("sub-font", s.subFontFamily)
            mpv.setOptionString("sub-font-size", s.subFontSize.coerceIn(20, 96).toString())
            mpv.setOptionString("sub-scale", "1.0")
            mpv.setOptionString("sub-scale-by-window", "yes")
            mpv.setOptionString("sub-use-margins", "yes")
            mpv.setOptionString("sub-ass-force-margins", if (s.subAssOverride == "force" || s.subAssOverride == "strip") "yes" else "no")
            mpv.setOptionString("sub-fix-timing", "yes")
            mpv.setOptionString("sub-codepage", s.subCodepage)
            mpv.setOptionString("sub-spacing", formatFloat(s.subSpacing))
            mpv.setOptionString("sub-border-size", formatFloat(s.subBorderSize))
            mpv.setOptionString("sub-shadow-offset", formatFloat(s.subShadowOffset))
            mpv.setOptionString("sub-margin-y", s.subMarginY.coerceIn(10, 120).toString())
            mpv.setOptionString("sub-color", s.subColorHex)
            mpv.setOptionString("sub-border-color", s.subBorderColorHex)
            mpv.setOptionString("sub-back-color", bgHex)
            mpv.setOptionString("sub-shadow-color", "#AA000000")

            mpv.setOptionString("sid", "auto")
            mpv.setOptionString("sub-auto", "fuzzy")
            mpv.setOptionString("alang", s.preferredAudioLangs.ifBlank { "ta,en" })
            mpv.setOptionString("slang", s.preferredSubLangs.ifBlank { "en,ta" })
            mpv.setOptionString("subs-with-matching-audio", "forced")
        }
        runCatching { mpv.setOptionString("sub-forced-events-only", forcedVal) }
        runCatching { mpv.setOptionString("sub-forced-only", forcedVal) }

        lastReloadKey = buildReloadKey(s)
    }

    /**
     * Applies saved subtitle styles live without flickering during slider drags.
     * Automatically reloads libass when fontFamily, bold, assOverride, embeddedFonts,
     * or forcedOnlyMode changes (or when forceReload = true).
     */
    fun applySubtitleStyle(
        mpv: MPVLib,
        s: AppSettings,
        forceReload: Boolean = false,
        isAlive: () -> Boolean = { true }
    ) {
        val bgHex = subBgHexForMode(s.subBgMode)
        runCatching {
            mpv.setPropertyString("embeddedfonts", if (s.embeddedFonts) "yes" else "no")
            mpv.setPropertyString("sub-ass-override", s.subAssOverride)
            mpv.setPropertyString("sub-bold", if (s.subBold) "yes" else "no")
            mpv.setPropertyString("sub-font", s.subFontFamily)
            mpv.setPropertyString("sub-font-size", s.subFontSize.coerceIn(20, 96).toString())
            mpv.setPropertyString("sub-scale", "1.0")
            mpv.setPropertyString("sub-scale-by-window", "yes")
            mpv.setPropertyString("sub-use-margins", "yes")
            mpv.setPropertyString("sub-ass-force-margins", if (s.subAssOverride == "force" || s.subAssOverride == "strip") "yes" else "no")
            mpv.setPropertyString("sub-codepage", s.subCodepage)
            mpv.setPropertyString("sub-spacing", formatFloat(s.subSpacing))
            mpv.setPropertyString("sub-border-size", formatFloat(s.subBorderSize))
            mpv.setPropertyString("sub-shadow-offset", formatFloat(s.subShadowOffset))
            mpv.setPropertyString("sub-margin-y", s.subMarginY.coerceIn(10, 120).toString())
            mpv.setPropertyString("sub-color", s.subColorHex)
            mpv.setPropertyString("sub-border-color", s.subBorderColorHex)
            mpv.setPropertyString("sub-back-color", bgHex)
            mpv.setPropertyString("sub-shadow-color", "#AA000000")
            mpv.setPropertyString("alang", s.preferredAudioLangs.ifBlank { "ta,en" })
            mpv.setPropertyString("slang", s.preferredSubLangs.ifBlank { "en,ta" })
            mpv.setPropertyString("subs-with-matching-audio", "forced")
        }
        setForcedEventsOnlyProperty(mpv, s.forcedOnlyMode)

        val reloadKey = buildReloadKey(s)
        val keyChanged = lastReloadKey != null && lastReloadKey != reloadKey
        lastReloadKey = reloadKey

        if (forceReload || keyChanged) {
            refreshActiveSubtitleTrack(mpv, isAlive, hardReattach = forceReload)
        }
    }

    /**
     * Forces libass to redraw active external or embedded text subtitles with the new font/style.
     */
    fun refreshActiveSubtitleTrack(
        mpv: MPVLib,
        isAlive: () -> Boolean = { true },
        hardReattach: Boolean = false
    ) {
        if (!isAlive()) return
        val currentSid = runCatching { mpv.getPropertyString("sid") }.getOrNull()
        if (currentSid.isNullOrEmpty() || currentSid == "no") return

        val tracks = loadSubtitleTracks(mpv)
        val active = tracks.firstOrNull { it.isSelected || it.id.toString() == currentSid }

        if (active?.isExternal == true) {
            runCatching { mpv.command(arrayOf("sub-reload")) }
        }

        cancelPendingRefresh()
        if (hardReattach && active != null && !active.isExternal) {
            // Re-attaching the embedded track forces libass/sd_ass to rebuild its font cache
            val sidStr = active.id.toString()
            runCatching { mpv.setPropertyString("sid", "no") }
            val r = Runnable {
                if (isAlive()) {
                    runCatching {
                        mpv.setPropertyString("sid", sidStr)
                        mpv.setPropertyString("sub-visibility", "yes")
                    }
                }
            }
            refreshRunnable = r
            mainHandler.postDelayed(r, 80L)
        } else {
            runCatching { mpv.setPropertyString("sub-visibility", "no") }
            val r = Runnable {
                if (isAlive()) {
                    runCatching { mpv.setPropertyString("sub-visibility", "yes") }
                }
            }
            refreshRunnable = r
            mainHandler.postDelayed(r, 60L)
        }
    }

    fun cancelPendingRefresh() {
        refreshRunnable?.let { mainHandler.removeCallbacks(it) }
        refreshRunnable = null
    }

    fun loadSubtitleTracks(mpv: MPVLib): List<SubtitleTrackInfo> {
        val count = runCatching { mpv.getPropertyInt("track-list/count") }.getOrNull() ?: 0
        val result = mutableListOf<SubtitleTrackInfo>()
        for (i in 0 until count) {
            val type = runCatching { mpv.getPropertyString("track-list/$i/type") }.getOrNull()
            if (type != "sub") continue

            val id = runCatching { mpv.getPropertyInt("track-list/$i/id") }.getOrNull() ?: continue
            val lang = runCatching { mpv.getPropertyString("track-list/$i/lang") }.getOrNull().orEmpty()
            val title = runCatching { mpv.getPropertyString("track-list/$i/title") }.getOrNull().orEmpty()
            val codec = runCatching { mpv.getPropertyString("track-list/$i/codec") }.getOrNull().orEmpty()
            val isForced = runCatching { mpv.getPropertyBoolean("track-list/$i/forced") }.getOrNull() == true
            val isDefault = runCatching { mpv.getPropertyBoolean("track-list/$i/default") }.getOrNull() == true
            val isExternal = runCatching { mpv.getPropertyBoolean("track-list/$i/external") }.getOrNull() == true
            val isSelected = runCatching { mpv.getPropertyBoolean("track-list/$i/selected") }.getOrNull() == true

            result.add(
                SubtitleTrackInfo(
                    id = id,
                    lang = lang,
                    title = title,
                    codec = codec,
                    isForced = isForced,
                    isDefault = isDefault,
                    isExternal = isExternal,
                    isSelected = isSelected
                )
            )
        }
        return result
    }

    fun selectTrack(
        mpv: MPVLib,
        track: SubtitleTrackInfo?,
        forcedEventsOnly: Boolean,
        isAlive: () -> Boolean = { true }
    ) {
        if (track == null) {
            runCatching { mpv.setPropertyString("sid", "no") }
            return
        }
        setForcedEventsOnlyProperty(mpv, forcedEventsOnly)
        runCatching {
            mpv.setPropertyString("sid", track.id.toString())
            mpv.setPropertyString("sub-visibility", "yes")
        }
        refreshActiveSubtitleTrack(mpv, isAlive)
    }

    /**
     * Picks the best forced track matching the active audio language (or any forced track),
     * checking both the MKV/MP4 forced flag and "forced" in the track title.
     */
    fun selectBestForcedTrack(mpv: MPVLib, isAlive: () -> Boolean = { true }): SubtitleTrackInfo? {
        val audioLang = currentAudioLang(mpv)
        val subTracks = loadSubtitleTracks(mpv)
        val forcedCandidates = subTracks.filter { it.looksForced }

        val chosen = forcedCandidates.firstOrNull {
            audioLang.isNotBlank() && it.lang.equals(audioLang, ignoreCase = true)
        } ?: forcedCandidates.firstOrNull()

        if (chosen != null) {
            selectTrack(mpv, chosen, forcedEventsOnly = true, isAlive = isAlive)
        } else {
            setForcedEventsOnlyProperty(mpv, true)
            refreshActiveSubtitleTrack(mpv, isAlive)
        }
        return chosen
    }

    /**
     * Finds sibling sidecar subtitle files (.srt, .ass, .ssa, .vtt, including *.forced.*)
     * and copies content:// matches into cacheDir/subs/ so libmpv can load them reliably.
     * Note: call file scanning off the main thread, then attach returned files on the main thread.
     */
    fun collectSidecarSubtitles(
        context: Context,
        videoUriOrPath: String
    ): List<Pair<File, String>> {
        val uri = Uri.parse(videoUriOrPath)
        val cacheSubDir = File(context.cacheDir, "subs").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }
        val collected = mutableListOf<Pair<File, String>>()

        if (uri.scheme == "file" || videoUriOrPath.startsWith("/")) {
            val videoFile = File(uri.path ?: videoUriOrPath)
            val parent = videoFile.parentFile ?: return emptyList()
            val baseName = videoFile.nameWithoutExtension

            parent.listFiles().orEmpty()
                .filter { f -> f.isFile && isMatchingSidecar(baseName, f.name) }
                .forEach { sidecar -> collected.add(sidecar to sidecar.name) }
            return collected
        }

        if (uri.scheme == "content") {
            val displayInfo = queryVideoFolderInfo(context, uri) ?: return emptyList()
            val (baseName, relPathOrParentDir) = displayInfo
            val sidecarUris = queryMediaStoreSidecars(context, baseName, relPathOrParentDir)

            for ((subUri, subName) in sidecarUris) {
                val outFile = File(cacheSubDir, subName)
                val copied = runCatching {
                    context.contentResolver.openInputStream(subUri)?.use { input ->
                        outFile.outputStream().use { output -> input.copyTo(output) }
                    }
                    outFile.exists() && outFile.length() > 0L
                }.getOrDefault(false)

                if (copied) {
                    collected.add(outFile to subName)
                }
            }
        }

        return collected
    }

    fun attachSidecars(
        mpv: MPVLib,
        sidecars: List<Pair<File, String>>,
        autoSelectForced: Boolean
    ) {
        val existingTitles = loadSubtitleTracks(mpv).map { it.title }.toSet()
        for ((file, displayName) in sidecars) {
            if (displayName in existingTitles) continue
            val isForcedFile = displayName.contains(".forced.", ignoreCase = true)
            val flag = if (autoSelectForced && isForcedFile) "select" else "auto"
            val lang = detectLangFromFilename(displayName)
            val args = if (lang != null) {
                arrayOf("sub-add", file.absolutePath, flag, displayName, lang)
            } else {
                arrayOf("sub-add", file.absolutePath, flag, displayName)
            }
            runCatching { mpv.command(args) }
        }
    }

    fun copyExternalSubtitleToCache(context: Context, uri: Uri): Pair<File, String>? = runCatching {
        var displayName = "external_sub.srt"
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) displayName = c.getString(0) ?: displayName
        }
        val ext = displayName.substringAfterLast('.', "srt").lowercase(Locale.US)
        val safeBase = displayName.substringBeforeLast('.', displayName)
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .take(40)
            .ifBlank { "ext_sub" }
        val safeDir = File(context.cacheDir, "ext_subs").apply { mkdirs() }
        val safeFile = File(safeDir, "${safeBase}_${System.currentTimeMillis()}.$ext")
        context.contentResolver.openInputStream(uri)?.use { input ->
            safeFile.outputStream().use { output -> input.copyTo(output) }
        } ?: return null
        if (safeFile.length() == 0L) return null
        safeFile to displayName
    }.getOrNull()

    fun attachExternalSubtitleFile(mpv: MPVLib, file: File, displayName: String) {
        val lang = detectLangFromFilename(displayName)
        val args = if (lang != null) {
            arrayOf("sub-add", file.absolutePath, "select", displayName, lang)
        } else {
            arrayOf("sub-add", file.absolutePath, "select", displayName)
        }
        runCatching { mpv.command(args) }
    }

    private fun detectLangFromFilename(name: String): String? {
        val tokens = name.lowercase(Locale.US).split('.', '-', '_', ' ')
        return when {
            "ta" in tokens || "tam" in tokens || "tamil" in tokens -> "ta"
            "en" in tokens || "eng" in tokens || "english" in tokens -> "en"
            "hi" in tokens || "hin" in tokens || "hindi" in tokens -> "hi"
            "te" in tokens || "tel" in tokens || "telugu" in tokens -> "te"
            "ml" in tokens || "mal" in tokens || "malayalam" in tokens -> "ml"
            "kn" in tokens || "kan" in tokens || "kannada" in tokens -> "kn"
            else -> null
        }
    }

    private fun currentAudioLang(mpv: MPVLib): String {
        val count = runCatching { mpv.getPropertyInt("track-list/count") }.getOrNull() ?: 0
        for (i in 0 until count) {
            val type = runCatching { mpv.getPropertyString("track-list/$i/type") }.getOrNull()
            val selected = runCatching { mpv.getPropertyBoolean("track-list/$i/selected") }.getOrNull() == true
            if (type == "audio" && selected) {
                return runCatching { mpv.getPropertyString("track-list/$i/lang") }.getOrNull().orEmpty()
            }
        }
        return ""
    }

    private fun isMatchingSidecar(videoBaseName: String, candidateName: String): Boolean {
        val ext = candidateName.substringAfterLast('.', "").lowercase(Locale.US)
        if (ext !in subExtensions) return false
        if (!candidateName.startsWith(videoBaseName, ignoreCase = true)) return false
        if (candidateName.length <= videoBaseName.length) return false
        val nextChar = candidateName[videoBaseName.length]
        return nextChar in charArrayOf('.', '-', '_', ' ')
    }

    @Suppress("DEPRECATION")
    private fun queryVideoFolderInfo(context: Context, videoUri: Uri): Pair<String, String>? {
        val projection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.RELATIVE_PATH)
        } else {
            arrayOf(MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.DATA)
        }

        return runCatching {
            context.contentResolver.query(videoUri, projection, null, null, null)?.use { c ->
                if (!c.moveToFirst()) return@use null
                val name = c.getString(0) ?: return@use null
                val baseName = name.substringBeforeLast('.', name)
                val folder = c.getString(1)?.let { value ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) value
                    else File(value).parent.orEmpty()
                } ?: return@use null
                baseName to folder
            }
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun queryMediaStoreSidecars(
        context: Context,
        videoBaseName: String,
        folder: String
    ): List<Pair<Uri, String>> {
        val filesUri = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME
        )
        val selection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "${MediaStore.MediaColumns.RELATIVE_PATH} = ?"
        } else {
            "${MediaStore.MediaColumns.DATA} LIKE ?"
        }
        val selectionArgs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            arrayOf(folder)
        } else {
            arrayOf("$folder/%")
        }

        val results = mutableListOf<Pair<Uri, String>>()
        runCatching {
            context.contentResolver.query(filesUri, projection, selection, selectionArgs, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val name = c.getString(1) ?: continue
                    if (isMatchingSidecar(videoBaseName, name)) {
                        val subUri = Uri.withAppendedPath(filesUri, id.toString())
                        results.add(subUri to name)
                    }
                }
            }
        }
        return results
    }

    private fun setForcedEventsOnlyProperty(mpv: MPVLib, enabled: Boolean) {
        val v = if (enabled) "yes" else "no"
        runCatching { mpv.setPropertyString("sub-forced-events-only", v) }
        runCatching { mpv.setPropertyString("sub-forced-only", v) }
    }

    private fun buildReloadKey(s: AppSettings): String =
        "${s.subFontFamily}|${s.subAssOverride}|${s.subBold}|${s.embeddedFonts}|${s.forcedOnlyMode}"

    private fun formatFloat(value: Float): String = String.format(Locale.US, "%.1f", value)
}
