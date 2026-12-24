package com.neonglass.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class AppSettings(
    val markLastPlayed: Boolean = true,
    val showFloatingPlayButton: Boolean = true,
    val excludedFolders: Set<String> = emptySet(),
    val subFontSizeSp: Float = 20f,
    val subColorHex: String = "#FFFFFFFF",
    val subBgMode: String = "None", // None, Translucent, Black
    val subBold: Boolean = true,
    val swipeGesturesEnabled: Boolean = true,
    val doubleTapSeekSec: Int = 10,
    val customMpvConf: String = "# Custom mpv.conf\nframedrop=decoder+vo\n"
)

val SUB_COLOR_OPTIONS = listOf(
    "White" to "#FFFFFFFF",
    "Yellow" to "#FFFFEB3B",
    "Cyan" to "#FF00F5FF",
    "Green" to "#FF00E676",
    "Magenta" to "#FFFF00E5"
)

fun parseHexColor(hex: String): Color =
    runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(Color.White)

@Composable
fun SettingsRootScreen(
    settings: AppSettings,
    allFolderNames: List<String>,
    onUpdateSettings: (AppSettings) -> Unit,
    onForceRescan: () -> Unit,
    onApplyMpvConf: (String) -> Unit,
    onBack: () -> Unit
) {
    var currentPage by remember { mutableStateOf("root") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(14.dp)
    ) {
        // Top App Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .neonGlassCard(16)
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = {
                if (currentPage == "root") onBack() else currentPage = "root"
            }) {
                Icon(Icons.Default.ArrowBack, "Back", tint = NeonCyan)
            }
            Text(
                text = when (currentPage) {
                    "library" -> "Media library"
                    "subtitles" -> "User interface & Subtitles"
                    "gestures" -> "Touch gestures"
                    "developer" -> "Developer (mpv.conf)"
                    "about" -> "About mpv"
                    else -> "Settings"
                },
                color = Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when (currentPage) {
                "root" -> {
                    SettingsMenuItem(Icons.Default.Palette, "General / Media library") { currentPage = "library" }
                    SettingsMenuItem(Icons.Default.PlayArrow, "Video & Subtitles") { currentPage = "subtitles" }
                    SettingsMenuItem(Icons.Default.Subtitles, "User interface & Subtitle style") { currentPage = "subtitles" }
                    SettingsMenuItem(Icons.Default.Gesture, "Touch gestures") { currentPage = "gestures" }
                    SettingsMenuItem(Icons.Default.Code, "Developer") { currentPage = "developer" }
                    SettingsMenuItem(Icons.Default.Settings, "Advanced") { currentPage = "library" }
                    SettingsMenuItem(Icons.Default.Info, "About mpv") { currentPage = "about" }
                }

                "library" -> {
                    Text("Appearance", color = NeonCyan, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp))
                    SettingsSwitchRow(
                        icon = Icons.Default.Check,
                        title = "Mark last played media",
                        subtitle = "Mark last played media in home and in each folder",
                        checked = settings.markLastPlayed
                    ) { onUpdateSettings(settings.copy(markLastPlayed = it)) }

                    SettingsSwitchRow(
                        icon = Icons.Default.PlayCircleOutline,
                        title = "Floating play button",
                        subtitle = "Show floating button to play last played media",
                        checked = settings.showFloatingPlayButton
                    ) { onUpdateSettings(settings.copy(showFloatingPlayButton = it)) }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Scan", color = NeonCyan, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp))

                    // Manage Folders (Exclude folders from library)
                    Column(modifier = Modifier.fillMaxWidth().neonGlassCard(14).padding(14.dp)) {
                        Text("Manage folders", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text("Tap a folder to exclude/include it in the media library", color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp)
                        Spacer(modifier = Modifier.height(8.dp))
                        allFolderNames.forEach { folder ->
                            val isExcluded = folder in settings.excludedFolders
                            Row(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    val updated = if (isExcluded) settings.excludedFolders - folder else settings.excludedFolders + folder
                                    onUpdateSettings(settings.copy(excludedFolders = updated))
                                }.padding(vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(folder, color = if (isExcluded) Color.Gray else Color.White, fontSize = 14.sp)
                                Text(if (isExcluded) "Hidden" else "Visible", color = if (isExcluded) NeonMagenta else NeonCyan, fontSize = 12.sp)
                            }
                        }
                    }

                    // Force Rescan Storage
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .neonGlassCard(14)
                            .clickable { onForceRescan() }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Refresh, null, tint = NeonCyan)
                        Spacer(modifier = Modifier.width(14.dp))
                        Column {
                            Text("Force rescan storage", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text("Re-index all video folders on your device", color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp)
                        }
                    }
                }

                "subtitles" -> {
                    Text("Subtitle Appearance (Tamil AI + Embedded)", color = NeonCyan, fontSize = 13.sp, fontWeight = FontWeight.Bold)

                    // Font Size Slider
                    Column(modifier = Modifier.fillMaxWidth().neonGlassCard(14).padding(14.dp)) {
                        Text("Font Size: ${settings.subFontSizeSp.toInt()} sp", color = Color.White, fontWeight = FontWeight.Bold)
                        Slider(
                            value = settings.subFontSizeSp,
                            onValueChange = { onUpdateSettings(settings.copy(subFontSizeSp = it)) },
                            valueRange = 14f..36f
                        )
                        // Live Preview
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(
                                    when (settings.subBgMode) {
                                        "Black" -> Color.Black
                                        "Translucent" -> Color(0x88000000)
                                        else -> Color.Transparent
                                    }
                                )
                                .padding(8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "தமிழ் துணைத்தலைப்பு மாதிரி",
                                color = parseHexColor(settings.subColorHex),
                                fontSize = settings.subFontSizeSp.sp,
                                fontWeight = if (settings.subBold) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }

                    // Colour Swatches
                    Column(modifier = Modifier.fillMaxWidth().neonGlassCard(14).padding(14.dp)) {
                        Text("Subtitle Colour", color = Color.White, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            SUB_COLOR_OPTIONS.forEach { (_, hex) ->
                                val selected = settings.subColorHex == hex
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(parseHexColor(hex))
                                        .border(if (selected) 3.dp else 1.dp, if (selected) NeonMagenta else Color.Gray, CircleShape)
                                        .clickable { onUpdateSettings(settings.copy(subColorHex = hex)) }
                                )
                            }
                        }
                    }

                    // Background Mode
                    val bgModes = listOf("None", "Translucent", "Black")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .neonGlassCard(14)
                            .clickable {
                                val next = bgModes[(bgModes.indexOf(settings.subBgMode) + 1) % bgModes.size]
                                onUpdateSettings(settings.copy(subBgMode = next))
                            }
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Subtitle Background", color = Color.White, fontWeight = FontWeight.Bold)
                        Text(settings.subBgMode, color = NeonCyan, fontWeight = FontWeight.Bold)
                    }

                    SettingsSwitchRow(
                        icon = Icons.Default.FormatBold,
                        title = "Bold Subtitles",
                        subtitle = "Use bold font weight for better readability",
                        checked = settings.subBold
                    ) { onUpdateSettings(settings.copy(subBold = it)) }
                }

                "gestures" -> {
                    SettingsSwitchRow(
                        icon = Icons.Default.Gesture,
                        title = "Enable Touch Gestures",
                        subtitle = "Tap to toggle controls and quick seek",
                        checked = settings.swipeGesturesEnabled
                    ) { onUpdateSettings(settings.copy(swipeGesturesEnabled = it)) }
                }

                "developer" -> {
                    Column(modifier = Modifier.fillMaxWidth().neonGlassCard(14).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Global mpv.conf", color = NeonCyan, fontWeight = FontWeight.Bold)
                        OutlinedTextField(
                            value = settings.customMpvConf,
                            onValueChange = { onUpdateSettings(settings.copy(customMpvConf = it)) },
                            modifier = Modifier.fillMaxWidth().height(160.dp),
                            textStyle = LocalTextStyle.current.copy(color = Color.White, fontSize = 12.sp)
                        )
                        Button(
                            onClick = { onApplyMpvConf(settings.customMpvConf) },
                            colors = ButtonDefaults.buttonColors(containerColor = NeonMagenta),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Apply mpv.conf", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                "about" -> {
                    Column(modifier = Modifier.fillMaxWidth().neonGlassCard(14).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("NeonGlass MPV v2.0", color = NeonCyan, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                        Text("Video Engine: libmpv + FFmpeg (4K 10-bit HEVC / HDR)", color = Color.White, fontSize = 13.sp)
                        Text("Offline ASR: Sherpa-ONNX Whisper Tiny INT8", color = Color.White, fontSize = 13.sp)
                        Text("Offline Tamil Voice: Bundled MMS-TTS Tamil (VITS ONNX)", color = NeonMagenta, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsMenuItem(icon: ImageVector, title: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .neonGlassCard(14)
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = Color.White.copy(alpha = 0.9f))
        Spacer(modifier = Modifier.width(18.dp))
        Text(title, color = Color.White, fontSize = 16.sp)
    }
}

@Composable
private fun SettingsSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .neonGlassCard(14)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = Color.White.copy(alpha = 0.85f))
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text(subtitle, color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
