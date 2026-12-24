package com.neonglass.player

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import is.xyz.mpv.MPVLib
import java.io.File
import java.util.Locale

data class SubtitleSettings(
    val fontFamily: String = "Noto Sans",
    val bold: Boolean = true,
    val assOverride: String = "strip", // "strip", "force", "yes", "no"
    val fontSize: Int = 56,
    val spacing: Float = 2.2f,         // Set to 0.0 for Tamil / Indic scripts
    val borderSize: Float = 3.6f,
    val shadowOffset: Float = 2.0f,
    val marginY: Int = 36,
    val textColorHex: String = "#FFFFFFFF",
    val borderColorHex: String = "#FF000000",
    val backColorHex: String = "#00000000",
    val forcedOnlyMode: Boolean = false,
    val preferredAudioLangs: String = "ta,en",
    val preferredSubLangs: String = "en,ta"
)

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
            if (looksForced) append(" [FORCED]")
            if (isBitmap) append(" [BITMAP]")
            if (isExternal) append(" [EXT]")
            if (codec.isNotBlank()) append(" ($codec)")
        }
}

object SubtitlePrefs {
    private const val PREF_NAME = "neonglass_subtitle_prefs"

    fun load(context: Context): SubtitleSettings {
        val p = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        return SubtitleSettings(
            fontFamily = p.getString("fontFamily", "Noto Sans") ?: "Noto Sans",
            bold = p.getBoolean("bold", true),
            assOverride = p.getString("assOverride", "strip") ?: "strip",
            fontSize = p.getInt("fontSize", 56),
            spacing = p.getFloat("spacing", 2.2f),
            borderSize = p.getFloat("borderSize", 3.6f),
            shadowOffset = p.getFloat("shadowOffset", 2.0f),
            marginY = p.getInt("marginY", 36),
            textColorHex = p.getString("textColorHex", "#FFFFFFFF") ?: "#FFFFFFFF",
            borderColorHex = p.getString("borderColorHex", "#FF000000") ?: "#FF000000",
            backColorHex = p.getString("backColorHex", "#00000000") ?: "#00000000",
            forcedOnlyMode = p.getBoolean("forcedOnlyMode", false),
            preferredAudioLangs = p.getString("preferredAudioLangs", "ta,en") ?: "ta,en",
            preferredSubLangs = p.getString("preferredSubLangs", "en,ta") ?: "en,ta"
        )
    }

    fun save(context: Context, settings: SubtitleSettings) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE).edit()
            .putString("fontFamily", settings.fontFamily)
            .putBoolean("bold", settings.bold)
            .putString("assOverride", settings.assOverride)
            .putInt("fontSize", settings.fontSize)
            .putFloat("spacing", settings.spacing)
            .putFloat("borderSize", settings.borderSize)
            .putFloat("shadowOffset", settings.shadowOffset)
            .putInt("marginY", settings.marginY)
            .putString("textColorHex", settings.textColorHex)
            .putString("borderColorHex", settings.borderColorHex)
            .putString("backColorHex", settings.backColorHex)
            .putBoolean("forcedOnlyMode", settings.forcedOnlyMode)
            .putString("preferredAudioLangs", settings.preferredAudioLangs)
            .putString("preferredSubLangs", settings.preferredSubLangs)
            .apply()
    }
}

object MpvSubtitleManager {

    val availableFonts = listOf(
        "Noto Sans",
        "Noto Sans Tamil",
        "Roboto",
        "DejaVu Sans",
        "Liberation Serif",
        "Liberation Mono"
    )

    val availableOverrideModes = listOf("strip", "force", "yes", "no")

    private val subExtensions = setOf("srt", "ass", "ssa", "vtt")
    private val mainHandler = Handler(Looper.getMainLooper())
    private var refreshRunnable: Runnable? = null
    private var lastReloadKey: String? = null

    /**
     * Copies bundled Regular/Bold TTF files from assets/fonts/ to filesDir/fonts/
     * and copies assets/subfont.ttf as fallback. Call BEFORE MPVLib.init().
     */
    fun prepareSubtitleFonts(context: Context): File {
        val fontsDir = File(context.filesDir, "fonts").apply { mkdirs() }

        runCatching {
            val assetList = context.assets.list("fonts").orEmpty()
            for (fileName in assetList) {
                val outFile = File(fontsDir, fileName)
                runCatching {
                    context.assets.open("fonts/$fileName").use { input ->
                        val bytes = input.readBytes()
                        if (!outFile.exists() || outFile.length() != bytes.size.toLong()) {
                            outFile.writeBytes(bytes)
                        }
                    }
                }
            }
        }

        // Bold fallback font at config-dir root
        val subfontOut = File(context.filesDir, "subfont.ttf")
        runCatching {
            context.assets.open("subfont.ttf").use { input ->
                val bytes = input.readBytes()
                if (!subfontOut.exists() || subfontOut.length() != bytes.size.toLong()) {
                    subfontOut.writeBytes(bytes)
                }
            }
        }.onFailure {
            val backup = File(fontsDir, "NotoSans-Bold.ttf")
            if (backup.exists() && !subfontOut.exists()) {
                backup.copyTo(subfontOut, overwrite = true)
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
            runCatching {
                context.assets.open("mpv.conf").use { input ->
                    confFile.outputStream().use { output -> input.copyTo(output) }
                }
            }
        }
        return confFile
    }

    /**
     * Call BEFORE MPVLib.init().
     */
    fun configureBeforeInit(context: Context, settings: SubtitleSettings) {
        val fontsDir = prepareSubtitleFonts(context)
        ensureMpvConf(context)

        runCatching {
            MPVLib.setOptionString("config", "yes")
            MPVLib.setOptionString("config-dir", context.filesDir.absolutePath)
            MPVLib.setOptionString("sub-fonts-dir", fontsDir.absolutePath)
            MPVLib.setOptionString("embeddedfonts", "no")
            MPVLib.setOptionString("sub-ass-override", settings.assOverride)
            MPVLib.setOptionString("sub-bold", if (settings.bold) "yes" else "no")
            MPVLib.setOptionString("sub-font", settings.fontFamily)
            MPVLib.setOptionString("sub-font-size", settings.fontSize.toString())
            MPVLib.setOptionString("sub-scale", "1.0")
            MPVLib.setOptionString("sub-spacing", formatFloat(settings.spacing))
            MPVLib.setOptionString("sub-border-size", formatFloat(settings.borderSize))
            MPVLib.setOptionString("sub-shadow-offset", formatFloat(settings.shadowOffset))
            MPVLib.setOptionString("sub-margin-y", settings.marginY.toString())
            MPVLib.setOptionString("sub-color", settings.textColorHex)
            MPVLib.setOptionString("sub-border-color", settings.borderColorHex)
            MPVLib.setOptionString("sub-back-color", settings.backColorHex)

            // Forced subtitle defaults
            MPVLib.setOptionString("sid", "auto")
            MPVLib.setOptionString("sub-auto", "fuzzy")
            MPVLib.setOptionString("alang", settings.preferredAudioLangs)
            MPVLib.setOptionString("slang", settings.preferredSubLangs)
            MPVLib.setOptionString("subs-with-matching-audio", "forced")
        }
        setForcedEventsOnlyOption(settings.forcedOnlyMode)
    }

    /**
     * Applies saved subtitle styles live without flickering on slider drags.
     * Reloads libass automatically when fontFamily, bold, assOverride, or forcedOnlyMode changes.
     */
    fun applySubtitleStyle(settings: SubtitleSettings, forceReload: Boolean = false) {
        runCatching {
            MPVLib.setPropertyString("embeddedfonts", "no")
            MPVLib.setPropertyString("sub-ass-override", settings.assOverride)
            MPVLib.setPropertyString("sub-bold", if (settings.bold) "yes" else "no")
            MPVLib.setPropertyString("sub-font", settings.fontFamily)
            MPVLib.setPropertyString("sub-font-size", settings.fontSize.toString())
            MPVLib.setPropertyString("sub-scale", "1.0")
            MPVLib.setPropertyString("sub-spacing", formatFloat(settings.spacing))
            MPVLib.setPropertyString("sub-border-size", formatFloat(settings.borderSize))
            MPVLib.setPropertyString("sub-shadow-offset", formatFloat(settings.shadowOffset))
            MPVLib.setPropertyString("sub-margin-y", settings.marginY.toString())
            MPVLib.setPropertyString("sub-color", settings.textColorHex)
            MPVLib.setPropertyString("sub-border-color", settings.borderColorHex)
            MPVLib.setPropertyString("sub-back-color", settings.backColorHex)
            MPVLib.setPropertyString("alang", settings.preferredAudioLangs)
            MPVLib.setPropertyString("slang", settings.preferredSubLangs)
            MPVLib.setPropertyString("subs-with-matching-audio", "forced")
        }
        setForcedEventsOnlyProperty(settings.forcedOnlyMode)

        val reloadKey = "${settings.fontFamily}|${settings.assOverride}|${settings.bold}|${settings.forcedOnlyMode}"
        val keyChanged = lastReloadKey != null && lastReloadKey != reloadKey
        lastReloadKey = reloadKey

        if (forceReload || keyChanged) {
            refreshActiveSubtitleTrack()
        }
    }

    /**
     * Forces libass to redraw active external or embedded text subtitles with the new font/style.
     */
    fun refreshActiveSubtitleTrack() {
        val currentSid = runCatching { MPVLib.getPropertyString("sid") }.getOrNull()
        if (currentSid.isNullOrEmpty() || currentSid == "no") return

        val tracks = loadSubtitleTracks()
        val active = tracks.firstOrNull { it.isSelected || it.id.toString() == currentSid }

        if (active?.isExternal == true) {
            runCatching { MPVLib.command(arrayOf("sub-reload")) }
        }

        // Brief visibility toggle forces libass cache invalidation on embedded tracks
        refreshRunnable?.let { mainHandler.removeCallbacks(it) }
        runCatching { MPVLib.setPropertyString("sub-visibility", "no") }
        val r = Runnable {
            runCatching { MPVLib.setPropertyString("sub-visibility", "yes") }
        }
        refreshRunnable = r
        mainHandler.postDelayed(r, 60L)
    }

    /**
     * Call inside your MPV_EVENT_FILE_LOADED callback.
     */
    fun onFileLoaded(
        context: Context,
        videoUriOrPath: String,
        settings: SubtitleSettings = SubtitlePrefs.load(context)
    ) {
        applySubtitleStyle(settings, forceReload = false)
        loadSidecarSubtitles(context, videoUriOrPath, autoSelectForced = true)

        if (settings.forcedOnlyMode) {
            selectBestForcedTrack()
        }
        refreshActiveSubtitleTrack()
    }

    fun loadSubtitleTracks(): List<SubtitleTrackInfo> {
        val count = runCatching { MPVLib.getPropertyInt("track-list/count") }.getOrNull() ?: 0
        val result = mutableListOf<SubtitleTrackInfo>()
        for (i in 0 until count) {
            val type = runCatching { MPVLib.getPropertyString("track-list/$i/type") }.getOrNull()
            if (type != "sub") continue

            val id = runCatching { MPVLib.getPropertyInt("track-list/$i/id") }.getOrNull() ?: continue
            val lang = runCatching { MPVLib.getPropertyString("track-list/$i/lang") }.getOrNull().orEmpty()
            val title = runCatching { MPVLib.getPropertyString("track-list/$i/title") }.getOrNull().orEmpty()
            val codec = runCatching { MPVLib.getPropertyString("track-list/$i/codec") }.getOrNull().orEmpty()
            val isForced = runCatching { MPVLib.getPropertyBoolean("track-list/$i/forced") }.getOrNull() == true
            val isDefault = runCatching { MPVLib.getPropertyBoolean("track-list/$i/default") }.getOrNull() == true
            val isExternal = runCatching { MPVLib.getPropertyBoolean("track-list/$i/external") }.getOrNull() == true
            val isSelected = runCatching { MPVLib.getPropertyBoolean("track-list/$i/selected") }.getOrNull() == true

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

    fun selectTrack(track: SubtitleTrackInfo?, forcedEventsOnly: Boolean) {
        if (track == null) {
            runCatching { MPVLib.setPropertyString("sid", "no") }
            return
        }
        setForcedEventsOnlyProperty(forcedEventsOnly)
        runCatching {
            MPVLib.setPropertyString("sid", track.id.toString())
            MPVLib.setPropertyString("sub-visibility", "yes")
        }
        refreshActiveSubtitleTrack()
    }

    /**
     * Picks the best forced track matching the active audio language (or any forced track),
     * checking both the MKV/MP4 forced flag and "forced" in the track title.
     */
    fun selectBestForcedTrack(): SubtitleTrackInfo? {
        val audioLang = currentAudioLang()
        val subTracks = loadSubtitleTracks()
        val forcedCandidates = subTracks.filter { it.looksForced }

        val chosen = forcedCandidates.firstOrNull {
            audioLang.isNotBlank() && it.lang.equals(audioLang, ignoreCase = true)
        } ?: forcedCandidates.firstOrNull()

        if (chosen != null) {
            selectTrack(chosen, forcedEventsOnly = true)
        } else {
            setForcedEventsOnlyProperty(true)
            runCatching { MPVLib.setPropertyString("sid", "auto") }
        }
        return chosen
    }

    /**
     * Scans sibling folder for .srt/.ass/.ssa/.vtt files (including *.forced.*).
     * Works for direct file paths and content:// MediaStore URIs (subject to scoped storage permissions).
     */
    fun loadSidecarSubtitles(
        context: Context,
        videoUriOrPath: String,
        autoSelectForced: Boolean = true
    ): List<File> {
        val uri = Uri.parse(videoUriOrPath)
        val cacheSubDir = File(context.cacheDir, "subs").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }
        val attached = mutableListOf<File>()

        if (uri.scheme == "file" || videoUriOrPath.startsWith("/")) {
            val videoFile = File(uri.path ?: videoUriOrPath)
            val parent = videoFile.parentFile ?: return emptyList()
            val baseName = videoFile.nameWithoutExtension

            parent.listFiles().orEmpty()
                .filter { f -> f.isFile && isMatchingSidecar(baseName, f.name) }
                .forEach { sidecar ->
                    val isForcedFile = sidecar.name.contains(".forced.", ignoreCase = true)
                    val flag = if (autoSelectForced && isForcedFile) "select" else "auto"
                    runCatching {
                        MPVLib.command(arrayOf("sub-add", sidecar.absolutePath, flag, sidecar.name))
                        attached.add(sidecar)
                    }
                }
            return attached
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
                    val isForcedFile = subName.contains(".forced.", ignoreCase = true)
                    val flag = if (autoSelectForced && isForcedFile) "select" else "auto"
                    runCatching {
                        MPVLib.command(arrayOf("sub-add", outFile.absolutePath, flag, subName))
                        attached.add(outFile)
                    }
                }
            }
        }

        return attached
    }

    private fun currentAudioLang(): String {
        val count = runCatching { MPVLib.getPropertyInt("track-list/count") }.getOrNull() ?: 0
        for (i in 0 until count) {
            val type = runCatching { MPVLib.getPropertyString("track-list/$i/type") }.getOrNull()
            val selected = runCatching { MPVLib.getPropertyBoolean("track-list/$i/selected") }.getOrNull() == true
            if (type == "audio" && selected) {
                return runCatching { MPVLib.getPropertyString("track-list/$i/lang") }.getOrNull().orEmpty()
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

    private fun setForcedEventsOnlyOption(enabled: Boolean) {
        val v = if (enabled) "yes" else "no"
        runCatching { MPVLib.setOptionString("sub-forced-only", v) }
        runCatching { MPVLib.setOptionString("sub-forced-events-only", v) }
    }

    private fun setForcedEventsOnlyProperty(enabled: Boolean) {
        val v = if (enabled) "yes" else "no"
        runCatching { MPVLib.setPropertyString("sub-forced-only", v) }
        runCatching { MPVLib.setPropertyString("sub-forced-events-only", v) }
    }

    private fun formatFloat(value: Float): String = String.format(Locale.US, "%.1f", value)
}
