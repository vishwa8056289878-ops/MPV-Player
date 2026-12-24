package com.neonglass.player

import android.net.Uri
import android.os.Bundle
import android.view.SurfaceHolder
import android.view.SurfaceView
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private lateinit var mpvEngine: MpvEngine
    private lateinit var tamilPipeline: OfflineTamilPipeline

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        mpvEngine = MpvEngine(this).apply { init() }
        tamilPipeline = OfflineTamilPipeline(this)

        setContent {
            NeonGlassPlayerScreen(mpvEngine, tamilPipeline, intent?.data)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        mpvEngine.destroy()
        tamilPipeline.release()
    }
}

@Composable
fun NeonGlassPlayerScreen(
    mpv: MpvEngine,
    tamilPipeline: OfflineTamilPipeline,
    initialUri: Uri?
) {
    val scope = rememberCoroutineScope()
    var currentUri by remember { mutableStateOf(initialUri) }
    var showControls by remember { mutableStateOf(true) }
    var showSettings by remember { mutableStateOf(false) }
    var hwDecEnabled by remember { mutableStateOf(true) }
    var speed by remember { mutableStateOf(1.0) }
    var tamilSubText by remember { mutableStateOf("") }
    var aiStatus by remember { mutableStateOf("Initializing Offline Tamil AI...") }
    var dubVoiceEnabled by remember { mutableStateOf(false) }
    var customConf by remember { mutableStateOf("# Add custom mpv.conf lines here\nframedrop=decoder+vo\n") }

    LaunchedEffect(Unit) {
        tamilPipeline.initialize { aiStatus = it }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            currentUri = uri
            mpv.playUri(uri.toString())
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable { showControls = !showControls }
    ) {
        // 1. Native MPV Surface
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                SurfaceView(ctx).apply {
                    holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(h: SurfaceHolder) {
                            mpv.attachSurface(h.surface)
                            initialUri?.let { mpv.playUri(it.toString()) }
                        }
                        override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, ht: Int) {}
                        override fun surfaceDestroyed(h: SurfaceHolder) { mpv.detachSurface() }
                    })
                }
            }
        )

        // 2. Live Offline Tamil Subtitle Glass Overlay
        if (tamilSubText.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 110.dp, start = 20.dp, end = 20.dp)
                    .neonGlassCard(14)
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Text(
                    text = tamilSubText,
                    color = NeonCyan,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        // 3. Glass-Neon Top & Bottom Controls
        if (showControls) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(16.dp)
                    .neonGlassCard(18)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("NEONGLASS MPV", color = NeonCyan, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                    Text(aiStatus, color = Color.White.copy(alpha = 0.75f), fontSize = 11.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(onClick = { filePicker.launch(arrayOf("video/*")) }) {
                        Icon(Icons.Default.FolderOpen, "Open Video", tint = NeonCyan)
                    }
                    IconButton(onClick = { showSettings = !showSettings }) {
                        Icon(Icons.Default.Tune, "Advanced MPV Settings", tint = NeonMagenta)
                    }
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(16.dp)
                    .neonGlassCard(22)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { mpv.seekRelative(-10) }) {
                    Icon(Icons.Default.Replay10, "Back 10s", tint = Color.White)
                }
                IconButton(onClick = { mpv.togglePause() }) {
                    Icon(Icons.Default.PlayArrow, "Play/Pause", tint = NeonCyan, modifier = Modifier.size(34.dp))
                }
                IconButton(onClick = { mpv.seekRelative(10) }) {
                    Icon(Icons.Default.Forward10, "Forward 10s", tint = Color.White)
                }
                IconButton(onClick = { mpv.cycleAudioTrack() }) {
                    Icon(Icons.Default.Audiotrack, "Audio Track", tint = Color.White)
                }
                IconButton(onClick = { mpv.cycleSubTrack() }) {
                    Icon(Icons.Default.Subtitles, "Subtitles", tint = Color.White)
                }
                // Trigger Offline Audio -> Tamil Translation on current video
                IconButton(onClick = {
                    currentUri?.let { uri ->
                        tamilSubText = "தமிழில் மொழிபெயர்க்கிறது..."
                        scope.launch {
                            tamilPipeline.translateVideoChunkToTamil(
                                videoUri = uri,
                                startUs = 0L,
                                speakTamil = dubVoiceEnabled
                            ) { translated -> tamilSubText = translated }
                        }
                    }
                }) {
                    Icon(Icons.Default.Translate, "Offline Tamil AI", tint = NeonMagenta)
                }
            }
        }

        // 4. Advanced MPV Settings & mpv.conf Glass Panel
        if (showSettings) {
            Column(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(300.dp)
                    .padding(16.dp)
                    .neonGlassCard(20)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("ADVANCED ENGINE", color = NeonMagenta, fontWeight = FontWeight.Bold)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("HW Decode (MediaCodec)", color = Color.White, fontSize = 13.sp)
                    Switch(checked = hwDecEnabled, onCheckedChange = {
                        hwDecEnabled = it
                        mpv.setHwDec(if (it) "mediacodec" else "no")
                    })
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Text("Tamil Voice Dub (TTS)", color = Color.White, fontSize = 13.sp)
                    Switch(checked = dubVoiceEnabled, onCheckedChange = { dubVoiceEnabled = it })
                }
                Text("Speed: ${"%.2f".format(speed)}x", color = NeonCyan, fontSize = 13.sp)
                Slider(
                    value = speed.toFloat(),
                    onValueChange = { speed = it.toDouble(); mpv.setSpeed(speed) },
                    valueRange = 0.5f..2.5f
                )
                OutlinedTextField(
                    value = customConf,
                    onValueChange = { customConf = it },
                    label = { Text("mpv.conf", color = NeonCyan) },
                    modifier = Modifier.fillMaxWidth().height(90.dp),
                    textStyle = LocalTextStyle.current.copy(color = Color.White, fontSize = 12.sp)
                )
            }
        }
    }
}
