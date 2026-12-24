package com.neonglass.player

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var mpvEngine: MpvEngine
    private lateinit var tamilPipeline: OfflineTamilPipeline

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        mpvEngine = MpvEngine(this).apply { init() }
        tamilPipeline = OfflineTamilPipeline(this)

        setContent {
            NeonGlassApp(
                mpv = mpvEngine,
                tamilPipeline = tamilPipeline,
                initialUri = intent?.data,
                onToggleFullscreen = { fullscreen -> setImmersiveMode(fullscreen) }
            )
        }
    }

    private fun setImmersiveMode(enabled: Boolean) {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        if (enabled) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        mpvEngine.destroy()
        tamilPipeline.release()
    }
}

@Composable
fun NeonGlassApp(
    mpv: MpvEngine,
    tamilPipeline: OfflineTamilPipeline,
    initialUri: Uri?,
    onToggleFullscreen: (Boolean) -> Unit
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
    var folders by remember { mutableStateOf<List<VideoFolder>>(emptyList()) }
    var aiStatus by remember { mutableStateOf("Initializing Offline Tamil AI...") }
    var activeUri by remember { mutableStateOf(initialUri) }
    var activeTitle by remember { mutableStateOf(initialUri?.lastPathSegment ?: "NeonGlass Video") }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
        if (granted) {
            scope.launch { folders = scanDeviceVideos(context) }
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            activeTitle = uri.lastPathSegment ?: "External Video"
            activeUri = uri
        }
    }

    LaunchedEffect(Unit) {
        tamilPipeline.initialize { aiStatus = it }
        if (hasPermission) {
            folders = scanDeviceVideos(context)
        } else {
            permissionLauncher.launch(mediaPermission)
        }
    }

    LaunchedEffect(activeUri) {
        onToggleFullscreen(activeUri != null)
    }

    if (activeUri == null) {
        MediaBrowserScreen(
            folders = folders,
            hasPermission = hasPermission,
            aiStatus = aiStatus,
            onRequestPermission = { permissionLauncher.launch(mediaPermission) },
            onRefresh = {
                if (hasPermission) scope.launch { folders = scanDeviceVideos(context) }
            },
            onPickExternalFile = { filePicker.launch(arrayOf("video/*")) },
            onVideoSelected = { video ->
                activeTitle = video.name
                activeUri = video.uri
            }
        )
    } else {
        BackHandler {
            tamilPipeline.stopSpeaking()
            mpv.setVolume(100.0)
            mpv.stop()
            activeUri = null
        }
        NeonGlassPlayerScreen(
            mpv = mpv,
            tamilPipeline = tamilPipeline,
            videoUri = activeUri!!,
            videoTitle = activeTitle,
            aiStatus = aiStatus,
            onBackToBrowser = {
                tamilPipeline.stopSpeaking()
                mpv.setVolume(100.0)
                mpv.stop()
                activeUri = null
            }
        )
    }
}

@Composable
fun NeonGlassPlayerScreen(
    mpv: MpvEngine,
    tamilPipeline: OfflineTamilPipeline,
    videoUri: Uri,
    videoTitle: String,
    aiStatus: String,
    onBackToBrowser: () -> Unit
) {
    var showControls by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showAudioDialog by remember { mutableStateOf(false) }
    var showSubDialog by remember { mutableStateOf(false) }

    var isPaused by remember { mutableStateOf(false) }
    var currentPos by remember { mutableStateOf(0.0) }
    var totalDuration by remember { mutableStateOf(0.0) }

    // AI Tamil Dubbing & Subtitles State
    var aiTamilDubActive by remember { mutableStateOf(false) }
    var aiTamilSubActive by remember { mutableStateOf(false) }
    var tamilSubText by remember { mutableStateOf("") }

    // Embedded tracks
    var audioTracks by remember { mutableStateOf<List<MpvTrack>>(emptyList()) }
    var subTracks by remember { mutableStateOf<List<MpvTrack>>(emptyList()) }

    // Advanced 4K HEVC / HDR Settings State
    val hwDecModes = listOf("mediacodec", "mediacodec-copy", "no")
    var hwDecMode by remember { mutableStateOf("mediacodec") }
    val voModes = listOf("gpu", "gpu-next")
    var voMode by remember { mutableStateOf("gpu") }
    val toneMaps = listOf("bt.2446a", "hable", "reinhard", "clip")
    var toneMap by remember { mutableStateOf("bt.2446a") }
    val aspectModes = listOf("Fit", "Fill", "Stretch", "16:9", "4:3")
    var aspectIndex by remember { mutableStateOf(0) }
    val cacheSizes = listOf("150MiB", "320MiB", "512MiB")
    var cacheSize by remember { mutableStateOf("320MiB") }
    val frameDropModes = listOf("decoder+vo", "vo", "no")
    var frameDrop by remember { mutableStateOf("decoder+vo") }
    var stereoDownmix by remember { mutableStateOf(true) }
    var audioDelay by remember { mutableStateOf(0.0) }
    var subDelay by remember { mutableStateOf(0.0) }
    var speed by remember { mutableStateOf(1.0) }
    var customConf by remember { mutableStateOf("# Custom mpv.conf\nframedrop=decoder+vo\n") }

    // Poll MPV playback position & pause state
    LaunchedEffect(videoUri) {
        while (isActive) {
            currentPos = mpv.getTimePosSeconds()
            totalDuration = mpv.getDurationSeconds()
            isPaused = mpv.isPaused()
            delay(500)
        }
    }

    // Continuous Offline Audio -> Tamil Voice Dub + Subtitles Loop
    LaunchedEffect(videoUri, aiTamilDubActive, aiTamilSubActive) {
        if (!aiTamilDubActive && !aiTamilSubActive) {
            tamilPipeline.stopSpeaking()
            mpv.setVolume(100.0)
            tamilSubText = ""
            return@LaunchedEffect
        }

        // Duck original movie audio to 15% when Tamil AI Voice Dub is active
        mpv.setVolume(if (aiTamilDubActive) 15.0 else 100.0)

        var lastChunkBucket = -1L
        while (isActive && (aiTamilDubActive || aiTamilSubActive)) {
            if (!mpv.isPaused()) {
                val posSec = mpv.getTimePosSeconds()
                val bucket = (posSec / 5.0).toLong()
                if (bucket != lastChunkBucket) {
                    lastChunkBucket = bucket
                    val startUs = (posSec * 1_000_000.0).toLong()
                    val translated = tamilPipeline.processChunk(
                        videoUri = videoUri,
                        startUs = startUs,
                        durationUs = 5_000_000L,
                        speakTamil = aiTamilDubActive
                    )
                    if (!translated.isNullOrBlank()) {
                        tamilSubText = translated
                    }
                }
            }
            delay(800)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable { showControls = !showControls }
    ) {
        // 1. Native MPV Video Surface (with proper aspect ratio sizing)
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                SurfaceView(ctx).apply {
                    holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(h: SurfaceHolder) {
                            mpv.attachSurface(h.surface)
                            mpv.setSurfaceSize(width, height)
                            mpv.playUri(videoUri.toString())
                        }
                        override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, ht: Int) {
                            mpv.setSurfaceSize(w, ht)
                        }
                        override fun surfaceDestroyed(h: SurfaceHolder) {
                            mpv.detachSurface()
                        }
                    })
                }
            }
        )

        // 2. Pure White Tamil Subtitle Overlay (NO background box, NO border)
        if ((aiTamilSubActive || aiTamilDubActive) && tamilSubText.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (showControls && !isLocked) 128.dp else 32.dp, start = 24.dp, end = 24.dp)
            ) {
                Text(
                    text = tamilSubText,
                    color = Color.White,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    style = TextStyle(
                        shadow = Shadow(
                            color = Color.Black,
                            offset = Offset(2f, 2f),
                            blurRadius = 6f
                        )
                    )
                )
            }
        }

        // 3. Screen Lock Button
        if (isLocked && showControls) {
            IconButton(
                onClick = { isLocked = false },
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(16.dp)
                    .neonGlassCard(14)
            ) {
                Icon(Icons.Default.Lock, "Unlock Controls", tint = NeonCyan)
            }
        }

        // 4. Glass-Neon Top & Bottom Controls
        if (showControls && !isLocked) {
            // Top Bar
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .neonGlassCard(18)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    IconButton(onClick = onBackToBrowser) {
                        Icon(Icons.Default.ArrowBack, "Folders", tint = NeonCyan)
                    }
                    Column {
                        Text(
                            text = videoTitle,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (aiTamilDubActive) "🔊 AI Tamil Dub Active (Offline)" else aiStatus,
                            color = if (aiTamilDubActive) NeonMagenta else NeonCyan,
                            fontSize = 11.sp,
                            maxLines = 1
                        )
                    }
                }
                Row {
                    IconButton(onClick = { isLocked = true }) {
                        Icon(Icons.Default.LockOpen, "Lock", tint = Color.White)
                    }
                    IconButton(onClick = {
                        aspectIndex = (aspectIndex + 1) % aspectModes.size
                        mpv.setAspectMode(aspectModes[aspectIndex])
                    }) {
                        Icon(Icons.Default.AspectRatio, "Aspect Ratio", tint = NeonCyan)
                    }
                    IconButton(onClick = { showSettings = !showSettings }) {
                        Icon(Icons.Default.Tune, "Advanced 4K Settings", tint = NeonMagenta)
                    }
                }
            }

            // Bottom Dock with Seekbar + Playback + Track + Tamil AI Buttons
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .neonGlassCard(22)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                // Seekbar + Timestamps
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = formatDuration((currentPos * 1000).toLong()),
                        color = NeonCyan,
                        fontSize = 11.sp
                    )
                    Slider(
                        value = currentPos.toFloat().coerceIn(0f, totalDuration.toFloat().coerceAtLeast(1f)),
                        onValueChange = { mpv.seekAbsolute(it.toDouble()) },
                        valueRange = 0f..totalDuration.toFloat().coerceAtLeast(1f),
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                        colors = SliderDefaults.colors(
                            thumbColor = NeonCyan,
                            activeTrackColor = NeonCyan,
                            inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                        )
                    )
                    Text(
                        text = formatDuration((totalDuration * 1000).toLong()),
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 11.sp
                    )
                }

                // Controls Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { mpv.seekRelative(-10) }) {
                        Icon(Icons.Default.Replay10, "Back 10s", tint = Color.White)
                    }
                    IconButton(onClick = { mpv.togglePause() }) {
                        Icon(
                            imageVector = if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                            contentDescription = "Play/Pause",
                            tint = NeonCyan,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                    IconButton(onClick = { mpv.seekRelative(10) }) {
                        Icon(Icons.Default.Forward10, "Forward 10s", tint = Color.White)
                    }
                    // Audio Track + AI Tamil Dub Selector
                    IconButton(onClick = {
                        audioTracks = mpv.getTracks("audio")
                        showAudioDialog = true
                    }) {
                        Icon(
                            Icons.Default.Audiotrack,
                            "Audio & AI Tamil Dub",
                            tint = if (aiTamilDubActive) NeonMagenta else Color.White
                        )
                    }
                    // Subtitle Track + AI Tamil Sub Selector
                    IconButton(onClick = {
                        subTracks = mpv.getTracks("sub")
                        showSubDialog = true
                    }) {
                        Icon(
                            Icons.Default.Subtitles,
                            "Subtitles",
                            tint = if (aiTamilSubActive) NeonCyan else Color.White
                        )
                    }
                    // One-Tap Live AI Tamil Audio Dub + Subtitle Toggle
                    IconButton(onClick = {
                        val nextState = !aiTamilDubActive
                        aiTamilDubActive = nextState
                        aiTamilSubActive = nextState
                    }) {
                        Icon(
                            Icons.Default.Translate,
                            "Toggle AI Tamil Dub",
                            tint = if (aiTamilDubActive) NeonCyan else NeonMagenta
                        )
                    }
                }
            }
        }

        // 5. Audio Track & AI Tamil Dub Dialog
        if (showAudioDialog) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0x99000000)).clickable { showAudioDialog = false },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .width(340.dp)
                        .neonGlassCard(20)
                        .clickable(enabled = false) {}
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("AUDIO TRACK & AI TAMIL DUB", color = NeonCyan, fontWeight = FontWeight.Bold, fontSize = 14.sp)

                    // AI Live Tamil Dub Option inside Audio Track Menu
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .neonGlassCard(12)
                            .clickable {
                                aiTamilDubActive = !aiTamilDubActive
                                if (aiTamilDubActive) aiTamilSubActive = true
                                showAudioDialog = false
                            }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("AI Live Tamil Dub (Offline)", color = NeonMagenta, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("Translates audio & speaks in Tamil", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
                        }
                        if (aiTamilDubActive) Icon(Icons.Default.Check, null, tint = NeonCyan)
                    }

                    HorizontalDivider(color = Color.White.copy(alpha = 0.15f))

                    if (audioTracks.isEmpty()) {
                        Text("Default Embedded Audio Track", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                    } else {
                        audioTracks.forEach { track ->
                            val label = buildString {
                                append("Track ${track.id}")
                                if (track.lang.isNotBlank()) append(" [${track.lang.uppercase()}]")
                                if (track.title.isNotBlank()) append(" - ${track.title}")
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        aiTamilDubActive = false
                                        mpv.setVolume(100.0)
                                        mpv.selectAudioTrack(track.id)
                                        showAudioDialog = false
                                    }
                                    .padding(vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(label, color = Color.White, fontSize = 13.sp)
                                if (track.selected && !aiTamilDubActive) {
                                    Icon(Icons.Default.Check, null, tint = NeonCyan)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 6. Subtitle Track & AI Tamil Subtitle Dialog
        if (showSubDialog) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color(0x99000000)).clickable { showSubDialog = false },
                contentAlignment = Alignment.Center
            ) {
                Column(
                    modifier = Modifier
                        .width(340.dp)
                        .neonGlassCard(20)
                        .clickable(enabled = false) {}
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("SUBTITLES", color = NeonCyan, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .neonGlassCard(12)
                            .clickable {
                                aiTamilSubActive = !aiTamilSubActive
                                showSubDialog = false
                            }
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("AI Offline Tamil Subtitles (White)", color = NeonCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        if (aiTamilSubActive) Icon(Icons.Default.Check, null, tint = NeonCyan)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable {
                            mpv.selectSubTrack(0)
                            aiTamilSubActive = false
                            showSubDialog = false
                        }.padding(vertical = 8.dp)
                    ) {
                        Text("Disable All Subtitles", color = Color.White.copy(alpha = 0.8f), fontSize = 13.sp)
                    }
                    subTracks.forEach { track ->
                        val label = "Sub ${track.id} ${if (track.lang.isNotBlank()) "[${track.lang.uppercase()}]" else ""} ${track.title}".trim()
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable {
                                mpv.selectSubTrack(track.id)
                                showSubDialog = false
                            }.padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(label, color = Color.White, fontSize = 13.sp)
                            if (track.selected) Icon(Icons.Default.Check, null, tint = NeonCyan)
                        }
                    }
                }
            }
        }

        // 7. Advanced 4K HEVC / H.264 / HDR Engine Drawer
        if (showSettings) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(310.dp)
                    .padding(12.dp)
                    .neonGlassCard(20)
                    .clickable(enabled = false) {}
                    .padding(14.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("ADVANCED 4K ENGINE", color = NeonMagenta, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                    IconButton(onClick = { showSettings = false }) {
                        Icon(Icons.Default.Close, "Close", tint = Color.White)
                    }
                }

                // HW Decoder Selector
                SettingCycleRow("HW Decode (HEVC/H264)", hwDecMode) {
                    hwDecMode = hwDecModes[(hwDecModes.indexOf(hwDecMode) + 1) % hwDecModes.size]
                    mpv.setHwDec(hwDecMode)
                }
                // Video Output Selector
                SettingCycleRow("Video Output (vo)", voMode) {
                    voMode = voModes[(voModes.indexOf(voMode) + 1) % voModes.size]
                    mpv.setVo(voMode)
                }
                // HDR Tone Mapping
                SettingCycleRow("HDR Tone Mapping", toneMap) {
                    toneMap = toneMaps[(toneMaps.indexOf(toneMap) + 1) % toneMaps.size]
                    mpv.setToneMapping(toneMap)
                }
                // Aspect Ratio
                SettingCycleRow("Aspect Ratio", aspectModes[aspectIndex]) {
                    aspectIndex = (aspectIndex + 1) % aspectModes.size
                    mpv.setAspectMode(aspectModes[aspectIndex])
                }
                // Cache Size
                SettingCycleRow("4K Demuxer Cache", cacheSize) {
                    cacheSize = cacheSizes[(cacheSizes.indexOf(cacheSize) + 1) % cacheSizes.size]
                    mpv.setCacheSize(cacheSize)
                }
                // Frame Drop
                SettingCycleRow("Frame Drop", frameDrop) {
                    frameDrop = frameDropModes[(frameDropModes.indexOf(frameDrop) + 1) % frameDropModes.size]
                    mpv.setFrameDrop(frameDrop)
                }

                // Stereo Downmix Toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Stereo Downmix (5.1 → 2.0)", color = Color.White, fontSize = 12.sp)
                    Switch(checked = stereoDownmix, onCheckedChange = {
                        stereoDownmix = it
                        mpv.setStereoDownmix(it)
                    })
                }

                // Audio Delay (+/- 0.1s)
                DelayControlRow("Audio Delay", audioDelay) { newVal ->
                    audioDelay = newVal
                    mpv.setAudioDelay(newVal)
                }
                // Subtitle Delay (+/- 0.1s)
                DelayControlRow("Sub Delay", subDelay) { newVal ->
                    subDelay = newVal
                    mpv.setSubDelay(newVal)
                }

                // Playback Speed
                Text("Speed: ${"%.2f".format(speed)}x", color = NeonCyan, fontSize = 12.sp)
                Slider(
                    value = speed.toFloat(),
                    onValueChange = { speed = it.toDouble(); mpv.setSpeed(speed) },
                    valueRange = 0.5f..2.5f
                )

                // Live mpv.conf Editor + Apply
                OutlinedTextField(
                    value = customConf,
                    onValueChange = { customConf = it },
                    label = { Text("mpv.conf", color = NeonCyan) },
                    modifier = Modifier.fillMaxWidth().height(90.dp),
                    textStyle = LocalTextStyle.current.copy(color = Color.White, fontSize = 11.sp)
                )
                Button(
                    onClick = { mpv.applyCustomConf(customConf) },
                    colors = ButtonDefaults.buttonColors(containerColor = NeonMagenta),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Apply mpv.conf", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun SettingCycleRow(label: String, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .neonGlassCard(10)
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Color.White, fontSize = 12.sp)
        Text(value, color = NeonCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    }
}

@Composable
private fun DelayControlRow(label: String, delaySec: Double, onUpdate: (Double) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("$label: ${"%+.1f".format(delaySec)}s", color = Color.White, fontSize = 12.sp)
        Row {
            IconButton(onClick = { onUpdate(delaySec - 0.1) }, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.Remove, "Decrease", tint = NeonCyan)
            }
            IconButton(onClick = { onUpdate(0.0) }, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.Refresh, "Reset", tint = Color.White)
            }
            IconButton(onClick = { onUpdate(delaySec + 0.1) }, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.Add, "Increase", tint = NeonMagenta)
            }
        }
    }
}
