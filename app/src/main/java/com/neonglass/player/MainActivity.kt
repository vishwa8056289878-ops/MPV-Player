package com.neonglass.player

import android.Manifest
import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

class MainActivity : ComponentActivity() {
    private lateinit var prefs: PlayerPreferences
    private lateinit var mpvEngine: MpvEngine
    private var inPipMode by mutableStateOf(false)
    private var isPlayingVideo by mutableStateOf(false)
    private var autoPipEnabled by mutableStateOf(true)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        prefs = PlayerPreferences(this)
        val initialSettings = prefs.loadSettings()
        autoPipEnabled = initialSettings.autoPip
        mpvEngine = MpvEngine(this).apply { init(initialSettings) }

        setContent {
            NeonGlassApp(
                prefs = prefs,
                mpv = mpvEngine,
                initialUri = intent?.data,
                inPipMode = inPipMode,
                onVideoActiveChange = { active, keepOn, autoLand, autoPip ->
                    isPlayingVideo = active
                    autoPipEnabled = autoPip
                    setImmersiveMode(active)
                    if (active && keepOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    requestedOrientation = if (active && autoLand) {
                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    } else {
                        ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    }
                },
                onToggleOrientation = {
                    requestedOrientation = if (resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) {
                        ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    } else {
                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    }
                },
                onEnterPip = { enterMiniPlayer() },
                onSetWindowBrightness = { b ->
                    val lp = window.attributes
                    lp.screenBrightness = b.coerceIn(0.02f, 1.0f)
                    window.attributes = lp
                },
                getWindowBrightness = {
                    val cur = window.attributes.screenBrightness
                    if (cur < 0f) 0.5f else cur
                }
            )
        }
    }

    private fun setImmersiveMode(enabled: Boolean) {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        if (enabled) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun enterMiniPlayer() {
        if (packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            runCatching { enterPictureInPictureMode(PictureInPictureParams.Builder().build()) }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (isPlayingVideo && autoPipEnabled && !mpvEngine.isPaused()) {
            enterMiniPlayer()
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPipMode = isInPictureInPictureMode
    }

    override fun onDestroy() {
        super.onDestroy()
        mpvEngine.destroy()
    }
}

@Composable
fun NeonGlassApp(
    prefs: PlayerPreferences,
    mpv: MpvEngine,
    initialUri: Uri?,
    inPipMode: Boolean,
    onVideoActiveChange: (Boolean, Boolean, Boolean, Boolean) -> Unit,
    onToggleOrientation: () -> Unit,
    onEnterPip: () -> Unit,
    onSetWindowBrightness: (Float) -> Unit,
    getWindowBrightness: () -> Float
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val mediaPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_VIDEO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, mediaPermission) == PackageManager.PERMISSION_GRANTED
        )
    }
    var settings by remember { mutableStateOf(prefs.loadSettings()) }
    var folders by remember { mutableStateOf<List<VideoFolder>>(emptyList()) }
    var showSettingsScreen by remember { mutableStateOf(false) }

    var activeUri by remember { mutableStateOf(initialUri) }
    var activeTitle by remember { mutableStateOf(initialUri?.lastPathSegment ?: "NeonGlass Video") }
    var playlist by remember { mutableStateOf<List<VideoItem>>(emptyList()) }
    var lastPlayedUri by remember { mutableStateOf(prefs.getLastPlayedUri()) }
    var lastPlayedFolder by remember { mutableStateOf(prefs.getLastPlayedFolder()) }

    fun updateSettings(updated: AppSettings) {
        settings = updated
        prefs.saveSettings(updated)
        mpv.applySubtitleStyle(updated)
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
        if (granted) scope.launch { folders = scanDeviceVideos(context) }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val title = uri.lastPathSegment ?: "External Video"
            activeTitle = title
            playlist = emptyList()
            lastPlayedUri = uri.toString()
            prefs.saveLastPlayed(uri.toString(), title, "External")
            activeUri = uri
        }
    }

    LaunchedEffect(Unit) {
        if (hasPermission) folders = scanDeviceVideos(context)
        else permissionLauncher.launch(mediaPermission)
    }

    LaunchedEffect(activeUri, showSettingsScreen, settings.keepScreenOn, settings.autoLandscape, settings.autoPip) {
        onVideoActiveChange(activeUri != null && !showSettingsScreen, settings.keepScreenOn, settings.autoLandscape, settings.autoPip)
    }

    when {
        showSettingsScreen -> {
            BackHandler { showSettingsScreen = false }
            SettingsRootScreen(
                settings = settings,
                allFolderNames = folders.map { it.name },
                onUpdateSettings = { updateSettings(it) },
                onForceRescan = {
                    if (hasPermission) {
                        scope.launch {
                            folders = scanDeviceVideos(context)
                            Toast.makeText(context, "Storage rescanned", Toast.LENGTH_SHORT).show()
                        }
                    }
                },
                onApplyMpvConf = { conf ->
                    updateSettings(settings.copy(customMpvConf = conf))
                    mpv.saveAndApplyConf(conf)
                    Toast.makeText(context, "mpv.conf applied & saved", Toast.LENGTH_SHORT).show()
                },
                onBack = { showSettingsScreen = false }
            )
        }

        activeUri == null -> {
            val visibleFolders = folders.filter { it.name !in settings.excludedFolders }
            MediaBrowserScreen(
                folders = visibleFolders,
                hasPermission = hasPermission,
                lastPlayedUri = if (settings.markLastPlayed) lastPlayedUri else null,
                lastPlayedFolder = if (settings.markLastPlayed) lastPlayedFolder else null,
                showFloatingPlayButton = settings.showFloatingPlayButton && lastPlayedUri != null,
                sortMode = settings.defaultSortMode,
                gridLayout = settings.gridLayout,
                getSavedProgress = { uri ->
                    val dur = prefs.getSavedDuration(uri)
                    if (dur > 5.0) (prefs.getPosition(uri) / dur).toFloat() else 0f
                },
                onChangeSort = { updateSettings(settings.copy(defaultSortMode = it)) },
                onToggleLayout = { updateSettings(settings.copy(gridLayout = !settings.gridLayout)) },
                onRequestPermission = { permissionLauncher.launch(mediaPermission) },
                onRefresh = { if (hasPermission) scope.launch { folders = scanDeviceVideos(context) } },
                onPickExternalFile = { filePicker.launch(arrayOf("video/*", "application/x-matroska")) },
                onOpenNetworkStream = { url ->
                    activeTitle = url.substringAfterLast('/').ifBlank { "Network Stream" }
                    playlist = emptyList()
                    activeUri = Uri.parse(url)
                },
                onOpenSettings = { showSettingsScreen = true },
                onPlayLast = {
                    lastPlayedUri?.let { uriStr ->
                        activeTitle = prefs.getLastPlayedTitle() ?: "Last Video"
                        activeUri = Uri.parse(uriStr)
                    }
                },
                onVideoSelected = { video, list ->
                    playlist = list
                    activeTitle = video.name
                    lastPlayedUri = video.uri.toString()
                    lastPlayedFolder = video.folderName
                    prefs.saveLastPlayed(video.uri.toString(), video.name, video.folderName)
                    activeUri = video.uri
                }
            )
        }

        else -> {
            val curIndex = playlist.indexOfFirst { it.uri == activeUri }
            fun exitPlayer() {
                prefs.savePosition(activeUri.toString(), mpv.getTimePosSeconds(), mpv.getDurationSeconds())
                mpv.stop()
                activeUri = null
            }
            fun playPlaylistItem(index: Int) {
                if (index in playlist.indices) {
                    prefs.savePosition(activeUri.toString(), mpv.getTimePosSeconds(), mpv.getDurationSeconds())
                    val item = playlist[index]
                    activeTitle = item.name
                    lastPlayedUri = item.uri.toString()
                    lastPlayedFolder = item.folderName
                    prefs.saveLastPlayed(item.uri.toString(), item.name, item.folderName)
                    activeUri = item.uri
                }
            }

            BackHandler { exitPlayer() }
            NeonGlassPlayerScreen(
                mpv = mpv,
                prefs = prefs,
                settings = settings,
                videoUri = activeUri!!,
                videoTitle = activeTitle,
                hasPrev = curIndex > 0,
                hasNext = curIndex in 0 until playlist.lastIndex,
                inPipMode = inPipMode,
                onUpdateSettings = { updateSettings(it) },
                onPrev = { playPlaylistItem(curIndex - 1) },
                onNext = { playPlaylistItem(curIndex + 1) },
                onToggleOrientation = onToggleOrientation,
                onEnterPip = onEnterPip,
                onSetWindowBrightness = onSetWindowBrightness,
                getWindowBrightness = getWindowBrightness,
                onBack = { exitPlayer() }
            )
        }
    }
}

@Composable
fun NeonGlassPlayerScreen(
    mpv: MpvEngine,
    prefs: PlayerPreferences,
    settings: AppSettings,
    videoUri: Uri,
    videoTitle: String,
    hasPrev: Boolean,
    hasNext: Boolean,
    inPipMode: Boolean,
    onUpdateSettings: (AppSettings) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onToggleOrientation: () -> Unit,
    onEnterPip: () -> Unit,
    onSetWindowBrightness: (Float) -> Unit,
    getWindowBrightness: () -> Float,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxSystemVol = remember { audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1) }

    var showControls by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var showAudioDialog by remember { mutableStateOf(false) }
    var showSubDialog by remember { mutableStateOf(false) }
    var showEngineDrawer by remember { mutableStateOf(false) }
    var showStats by remember { mutableStateOf(false) }

    var isPaused by remember { mutableStateOf(false) }
    var currentPos by remember { mutableStateOf(0.0) }
    var totalDuration by remember { mutableStateOf(0.0) }
    var resumedOnce by remember(videoUri) { mutableStateOf(false) }
    var fileLoadedHandled by remember(videoUri) { mutableStateOf(false) }
    var surfaceReady by remember { mutableStateOf(false) }

    var audioTracks by remember(videoUri) { mutableStateOf<List<MpvTrack>>(emptyList()) }
    var subTracks by remember(videoUri) { mutableStateOf<List<SubtitleTrackInfo>>(emptyList()) }
    var chapters by remember(videoUri) { mutableStateOf<List<MpvChapter>>(emptyList()) }
    var stats by remember { mutableStateOf(PlaybackStats()) }

    val aspectModes = listOf("Fit", "Fill", "Stretch", "16:9", "4:3", "21:9")
    var aspectIndex by remember { mutableStateOf(0) }
    var rotationDeg by remember { mutableStateOf(0) }
    var speed by remember { mutableStateOf(settings.defaultSpeed.toDouble()) }
    var volumeBoost by remember { mutableStateOf(100) }
    var audioDelay by remember { mutableStateOf(0.0) }
    var subDelay by remember { mutableStateOf(0.0) }
    var brightnessEq by remember { mutableStateOf(0) }
    var contrastEq by remember { mutableStateOf(0) }
    var saturationEq by remember { mutableStateOf(0) }
    var gammaEq by remember { mutableStateOf(0) }
    var abStep by remember { mutableStateOf(0) }

    var gestureHudText by remember { mutableStateOf<String?>(null) }
    var interactionTick by remember { mutableStateOf(0) }

    val extSubPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val copied = withContext(Dispatchers.IO) {
                    MpvSubtitleManager.copyExternalSubtitleToCache(context, uri)
                }
                if (copied != null) {
                    val (file, displayName) = copied
                    mpv.attachExternalSubtitleFile(file, displayName, settings)
                    delay(180)
                    subTracks = mpv.getSubtitleTracks()
                    Toast.makeText(context, "Loaded subtitle: $displayName", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Failed to load subtitle file", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // Load video whenever URI changes after surface exists
    LaunchedEffect(videoUri, surfaceReady) {
        if (surfaceReady) {
            mpv.playUri(videoUri.toString())
            mpv.setSpeed(speed)
            mpv.applySubtitleStyle(settings)
        }
    }

    // Auto-hide controls after 4s while playing
    LaunchedEffect(showControls, isPaused, showAudioDialog, showSubDialog, showEngineDrawer, interactionTick) {
        if (showControls && !isPaused && !showAudioDialog && !showSubDialog && !showEngineDrawer) {
            delay(4000)
            showControls = false
        }
    }

    // Poll position, duration, stats, resume position & file-loaded sidecar/forced setup
    LaunchedEffect(videoUri, surfaceReady) {
        var tick = 0
        val expectedPath = videoUri.toString()
        while (isActive) {
            currentPos = mpv.getTimePosSeconds()
            totalDuration = mpv.getDurationSeconds()
            isPaused = mpv.isPaused()

            val loadedPath = mpv.getLoadedPath()
            val pathReady = loadedPath == expectedPath || (tick >= 2 && loadedPath.isNotEmpty())
            if (surfaceReady && !fileLoadedHandled && pathReady && (mpv.getTrackCount() > 0 || totalDuration > 0.0)) {
                fileLoadedHandled = true
                val sidecars = withContext(Dispatchers.IO) {
                    mpv.collectSidecarSubtitles(expectedPath)
                }
                mpv.finishFileLoaded(sidecars, settings)
                delay(200)
                audioTracks = mpv.getTracks("audio")
                subTracks = mpv.getSubtitleTracks()
                chapters = mpv.getChapters()
            }

            if (settings.resumePlayback && !resumedOnce && totalDuration > 15.0) {
                val savedPos = prefs.getPosition(videoUri.toString())
                if (savedPos > 5.0 && savedPos < totalDuration - 10.0) {
                    mpv.seekAbsolute(savedPos)
                }
                resumedOnce = true
            }
            if (showStats) stats = mpv.getStats()
            if (tick % 10 == 0 && totalDuration > 10.0) {
                prefs.savePosition(videoUri.toString(), currentPos, totalDuration)
            }
            tick++
            delay(450)
        }
    }

    // Clear gesture HUD quickly
    LaunchedEffect(gestureHudText) {
        if (gestureHudText != null) {
            delay(900)
            gestureHudText = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // 1. Native MPV Video Surface
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                SurfaceView(ctx).apply {
                    holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(h: SurfaceHolder) {
                            mpv.attachSurface(h.surface)
                            mpv.setSurfaceSize(width, height)
                            surfaceReady = true
                        }
                        override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, ht: Int) {
                            mpv.setSurfaceSize(w, ht)
                        }
                        override fun surfaceDestroyed(h: SurfaceHolder) {
                            surfaceReady = false
                            mpv.detachSurface()
                        }
                    })
                }
            }
        )

        // 2. Touch Gesture Layer
        if (!inPipMode) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(isLocked, settings.swipeGesturesEnabled, settings.doubleTapSeekSec) {
                        detectTapGestures(
                            onTap = {
                                showControls = !showControls
                                interactionTick++
                            },
                            onDoubleTap = { offset ->
                                if (isLocked) return@detectTapGestures
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                when {
                                    offset.x < w * 0.35f -> {
                                        mpv.seekRelative(-settings.doubleTapSeekSec)
                                        gestureHudText = "⏪ -${settings.doubleTapSeekSec}s"
                                    }
                                    offset.x > w * 0.65f -> {
                                        mpv.seekRelative(settings.doubleTapSeekSec)
                                        gestureHudText = "⏩ +${settings.doubleTapSeekSec}s"
                                    }
                                    else -> {
                                        mpv.togglePause()
                                        gestureHudText = if (mpv.isPaused()) "Paused" else "Playing"
                                    }
                                }
                            }
                        )
                    }
                    .pointerInput(isLocked, settings.swipeGesturesEnabled) {
                        if (isLocked || !settings.swipeGesturesEnabled) return@pointerInput
                        var mode = 0
                        var startPos = 0.0
                        var accX = 0f
                        var accY = 0f
                        detectDragGestures(
                            onDragStart = {
                                mode = 0
                                accX = 0f
                                accY = 0f
                                startPos = mpv.getTimePosSeconds()
                            },
                            onDragEnd = {
                                if (mode == 1) {
                                    val deltaSec = (accX / size.width.coerceAtLeast(1)) * 120.0
                                    mpv.seekAbsolute((startPos + deltaSec).coerceAtLeast(0.0))
                                }
                                mode = 0
                            },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                accX += dragAmount.x
                                accY += dragAmount.y
                                if (mode == 0 && (abs(accX) > 20f || abs(accY) > 20f)) {
                                    mode = if (abs(accX) > abs(accY)) 1
                                    else if (change.position.x < size.width / 2f) 2 else 3
                                }
                                when (mode) {
                                    1 -> {
                                        val deltaSec = (accX / size.width.coerceAtLeast(1)) * 120.0
                                        val sign = if (deltaSec >= 0) "+" else ""
                                        gestureHudText = "Seek $sign${deltaSec.toInt()}s"
                                    }
                                    2 -> {
                                        val cur = getWindowBrightness()
                                        val next = (cur - dragAmount.y / (size.height * 0.7f)).coerceIn(0.02f, 1.0f)
                                        onSetWindowBrightness(next)
                                        gestureHudText = "☀ Brightness ${(next * 100).toInt()}%"
                                    }
                                    3 -> {
                                        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                                        val delta = if (dragAmount.y < -18f) 1 else if (dragAmount.y > 18f) -1 else 0
                                        if (delta != 0) {
                                            val nv = (curVol + delta).coerceIn(0, maxSystemVol)
                                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nv, 0)
                                            gestureHudText = "🔊 Volume ${(nv * 100 / maxSystemVol)}%"
                                        }
                                    }
                                }
                            }
                        )
                    }
            ) {}
        }

        // 3. Gesture Feedback HUD
        gestureHudText?.let { hud ->
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .neonGlassCard(14)
                    .padding(horizontal = 20.dp, vertical = 10.dp)
            ) {
                Text(hud, color = NeonCyan, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }

        // 4. Optional Live Stats Overlay
        if (showStats && !inPipMode) {
            StatsOverlayCard(
                stats = stats,
                modifier = Modifier.align(Alignment.TopStart).padding(top = 80.dp, start = 16.dp)
            )
        }

        // 5. Screen Lock Unlock Button
        if (isLocked && showControls && !inPipMode) {
            IconButton(
                onClick = { isLocked = false },
                modifier = Modifier.align(Alignment.CenterStart).padding(16.dp).neonGlassCard(14)
            ) {
                Icon(Icons.Default.Lock, "Unlock", tint = NeonCyan)
            }
        }

        // 6. Glass-Neon Top & Bottom Controls
        if (showControls && !isLocked && !inPipMode) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .neonGlassCard(18)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Default.ArrowBack, "Back", tint = NeonCyan)
                }
                Text(
                    text = videoTitle,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { onEnterPip() }) {
                    Icon(Icons.Default.PictureInPictureAlt, "PiP", tint = Color.White)
                }
                IconButton(onClick = onToggleOrientation) {
                    Icon(Icons.Default.ScreenRotation, "Rotate", tint = Color.White)
                }
                IconButton(onClick = { isLocked = true }) {
                    Icon(Icons.Default.LockOpen, "Lock", tint = Color.White)
                }
                IconButton(onClick = {
                    aspectIndex = (aspectIndex + 1) % aspectModes.size
                    mpv.setAspectMode(aspectModes[aspectIndex])
                    gestureHudText = "Aspect: ${aspectModes[aspectIndex]}"
                }) {
                    Icon(Icons.Default.AspectRatio, "Aspect", tint = NeonCyan)
                }
                IconButton(onClick = {
                    chapters = mpv.getChapters()
                    showEngineDrawer = !showEngineDrawer
                }) {
                    Icon(Icons.Default.Tune, "4K Engine", tint = NeonMagenta)
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .neonGlassCard(22)
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(formatDuration((currentPos * 1000).toLong()), color = NeonCyan, fontSize = 11.sp)
                    Slider(
                        value = currentPos.toFloat().coerceIn(0f, totalDuration.toFloat().coerceAtLeast(1f)),
                        onValueChange = {
                            interactionTick++
                            mpv.seekAbsolute(it.toDouble())
                        },
                        valueRange = 0f..totalDuration.toFloat().coerceAtLeast(1f),
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                        colors = SliderDefaults.colors(
                            thumbColor = NeonCyan,
                            activeTrackColor = NeonCyan,
                            inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                        )
                    )
                    Text(formatDuration((totalDuration * 1000).toLong()), color = Color.White.copy(alpha = 0.8f), fontSize = 11.sp)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onPrev, enabled = hasPrev) {
                        Icon(Icons.Default.SkipPrevious, "Previous", tint = if (hasPrev) Color.White else Color.Gray)
                    }
                    IconButton(onClick = { mpv.seekRelative(-settings.doubleTapSeekSec); interactionTick++ }) {
                        Icon(Icons.Default.Replay10, "Back", tint = Color.White)
                    }
                    IconButton(onClick = { mpv.togglePause(); interactionTick++ }) {
                        Icon(
                            if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                            "Play/Pause",
                            tint = NeonCyan,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    IconButton(onClick = { mpv.seekRelative(settings.doubleTapSeekSec); interactionTick++ }) {
                        Icon(Icons.Default.Forward10, "Forward", tint = Color.White)
                    }
                    IconButton(onClick = onNext, enabled = hasNext) {
                        Icon(Icons.Default.SkipNext, "Next", tint = if (hasNext) Color.White else Color.Gray)
                    }
                    IconButton(onClick = {
                        audioTracks = mpv.getTracks("audio")
                        showAudioDialog = true
                    }) {
                        Icon(Icons.Default.Audiotrack, "Audio", tint = NeonCyan)
                    }
                    IconButton(onClick = {
                        subTracks = mpv.getSubtitleTracks()
                        showSubDialog = true
                    }) {
                        Icon(Icons.Default.Subtitles, "Subtitles", tint = NeonMagenta)
                    }
                }
            }
        }

        // 7. Modals & Drawers
        if (showAudioDialog) {
            AudioTrackDialog(
                tracks = audioTracks,
                audioDelay = audioDelay,
                stereoDownmix = settings.stereoDownmix,
                volumeBoost = volumeBoost,
                maxVolumeBoost = settings.maxVolumeBoost,
                onSelectTrack = { id ->
                    mpv.selectAudioTrack(id)
                    if (settings.forcedOnlyMode) {
                        scope.launch {
                            delay(150)
                            val picked = mpv.selectBestForcedTrack()
                            subTracks = mpv.getSubtitleTracks()
                            if (picked != null) {
                                Toast.makeText(context, "Forced: ${picked.displayLabel}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                },
                onAudioDelayChange = { audioDelay = it; mpv.setAudioDelay(it) },
                onToggleStereo = {
                    onUpdateSettings(settings.copy(stereoDownmix = it))
                    mpv.setStereoDownmix(it)
                },
                onVolumeBoostChange = {
                    volumeBoost = it
                    mpv.setVolume(it.toDouble())
                },
                onDismiss = { showAudioDialog = false }
            )
        }

        if (showSubDialog) {
            SubtitleDialog(
                tracks = subTracks,
                settings = settings,
                subDelay = subDelay,
                onSelectTrack = { track ->
                    mpv.selectSubtitleTrack(track, settings.forcedOnlyMode)
                    subTracks = mpv.getSubtitleTracks()
                },
                onPickForcedTrack = {
                    val picked = mpv.selectBestForcedTrack()
                    val updated = settings.copy(forcedOnlyMode = true)
                    onUpdateSettings(updated)
                    subTracks = mpv.getSubtitleTracks()
                    val msg = if (picked != null) "Selected forced: ${picked.displayLabel}"
                    else "No dedicated forced track; showing forced events only"
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                },
                onRefreshTracks = {
                    subTracks = mpv.getSubtitleTracks()
                },
                onReloadStyle = {
                    mpv.applySubtitleStyle(settings, forceReload = true)
                    subTracks = mpv.getSubtitleTracks()
                    Toast.makeText(context, "Subtitles reloaded", Toast.LENGTH_SHORT).show()
                },
                onLoadExternalFile = { extSubPicker.launch(arrayOf("*/*")) },
                onUpdateSettings = { updated ->
                    val forcedChanged = updated.forcedOnlyMode != settings.forcedOnlyMode
                    onUpdateSettings(updated)
                    if (forcedChanged) {
                        val picked = if (updated.forcedOnlyMode) mpv.selectBestForcedTrack() else null
                        mpv.applySubtitleStyle(updated, forceReload = true)
                        subTracks = mpv.getSubtitleTracks()
                        val msg = when {
                            updated.forcedOnlyMode && picked != null -> "Forced: ${picked.displayLabel}"
                            updated.forcedOnlyMode -> "Forced events only enabled"
                            else -> "Showing full subtitles"
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }
                },
                onSubDelayChange = { subDelay = it; mpv.setSubDelay(it) },
                onDismiss = { showSubDialog = false }
            )
        }

        if (showEngineDrawer) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
                val hwModes = listOf("mediacodec", "mediacodec-copy", "auto", "no")
                val tmModes = listOf("bt.2446a", "hable", "reinhard", "mobius", "clip")
                val fdModes = listOf("decoder+vo", "vo", "decoder", "no")
                val cacheModes = listOf("150MiB", "220MiB", "320MiB", "512MiB")

                AdvancedEngineDrawer(
                    settings = settings,
                    chapters = chapters,
                    aspectMode = aspectModes[aspectIndex],
                    rotationDeg = rotationDeg,
                    speed = speed,
                    showStats = showStats,
                    brightnessEq = brightnessEq,
                    contrastEq = contrastEq,
                    saturationEq = saturationEq,
                    gammaEq = gammaEq,
                    abState = when (abStep) { 1 -> "A Set"; 2 -> "Looping"; else -> "Off" },
                    onSelectPreset = { p ->
                        mpv.applyPreset(p)
                        val updated = when (p) {
                            PRESET_ULTRA_CACHE -> settings.copy(activePreset = p, hwDecMode = "mediacodec-copy", toneMapping = "hable", cacheSize = "512MiB", backCacheSize = "120MiB")
                            PRESET_CPU_FALLBACK -> settings.copy(activePreset = p, hwDecMode = "no", frameDrop = "decoder+vo", cacheSize = "150MiB", backCacheSize = "55MiB")
                            else -> settings.copy(activePreset = p, hwDecMode = "mediacodec", toneMapping = "bt.2446a", cacheSize = "150MiB", backCacheSize = "55MiB")
                        }
                        onUpdateSettings(updated)
                        gestureHudText = "Preset: $p"
                    },
                    onCycleHwDec = {
                        val n = hwModes[(hwModes.indexOf(settings.hwDecMode).coerceAtLeast(0) + 1) % hwModes.size]
                        mpv.setHwDec(n)
                        onUpdateSettings(settings.copy(hwDecMode = n))
                    },
                    onCycleToneMap = {
                        val n = tmModes[(tmModes.indexOf(settings.toneMapping).coerceAtLeast(0) + 1) % tmModes.size]
                        mpv.setToneMapping(n)
                        onUpdateSettings(settings.copy(toneMapping = n))
                    },
                    onCycleFrameDrop = {
                        val n = fdModes[(fdModes.indexOf(settings.frameDrop).coerceAtLeast(0) + 1) % fdModes.size]
                        mpv.setFrameDrop(n)
                        onUpdateSettings(settings.copy(frameDrop = n))
                    },
                    onCycleCache = {
                        val n = cacheModes[(cacheModes.indexOf(settings.cacheSize).coerceAtLeast(0) + 1) % cacheModes.size]
                        mpv.setCacheSize(n)
                        onUpdateSettings(settings.copy(cacheSize = n))
                    },
                    onCycleAspect = {
                        aspectIndex = (aspectIndex + 1) % aspectModes.size
                        mpv.setAspectMode(aspectModes[aspectIndex])
                    },
                    onRotate90 = {
                        rotationDeg = (rotationDeg + 90) % 360
                        mpv.setVideoRotate(rotationDeg)
                    },
                    onSpeedChange = { speed = it; mpv.setSpeed(it) },
                    onToggleStats = { showStats = it },
                    onEqChange = { b, c, s, g ->
                        brightnessEq = b; contrastEq = c; saturationEq = s; gammaEq = g
                        mpv.setBrightness(b); mpv.setContrast(c); mpv.setSaturation(s); mpv.setGamma(g)
                    },
                    onResetEq = {
                        brightnessEq = 0; contrastEq = 0; saturationEq = 0; gammaEq = 0
                        mpv.resetEqualizer()
                    },
                    onAbAction = {
                        abStep = (abStep + 1) % 3
                        when (abStep) {
                            1 -> mpv.setAbLoopA()
                            2 -> mpv.setAbLoopB()
                            else -> mpv.clearAbLoop()
                        }
                    },
                    onJumpChapter = { mpv.jumpToChapter(it); showEngineDrawer = false },
                    onApplyConf = { conf ->
                        onUpdateSettings(settings.copy(customMpvConf = conf))
                        mpv.saveAndApplyConf(conf)
                        Toast.makeText(context, "mpv.conf applied & saved", Toast.LENGTH_SHORT).show()
                    },
                    onClose = { showEngineDrawer = false }
                )
            }
        }
    }
}
