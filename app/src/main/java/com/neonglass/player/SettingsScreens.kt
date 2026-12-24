package com.neonglass.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .neonGlassCard(16)
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { if (currentPage == "root") onBack() else currentPage = "root" }) {
                Icon(Icons.Default.ArrowBack, "Back", tint = NeonCyan)
            }
            Text(
                text = when (currentPage) {
                    "library" -> "Media library"
                    "video" -> "Video & 4K decoder"
                    "audio" -> "Audio"
                    "subtitles" -> "Subtitle style (Crisp / Spaced)"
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (currentPage) {
                "root" -> {
                    SettingsMenuItem(Icons.Default.Palette, "General / Media library", "Folders, resume, floating play button") { currentPage = "library" }
                    SettingsMenuItem(Icons.Default.PlayArrow, "Video & 4K Decoder", "HEVC presets, HW decode, HDR tone-mapping") { currentPage = "video" }
                    SettingsMenuItem(Icons.Default.Audiotrack, "Audio", "Stereo downmix, volume boost") { currentPage = "audio" }
                    SettingsMenuItem(Icons.Default.Subtitles, "Subtitles", "Fix thin & joined letters, font, spacing, colour") { currentPage = "subtitles" }
                    SettingsMenuItem(Icons.Default.Gesture, "Touch gestures", "Brightness, volume, seek, double-tap") { currentPage = "gestures" }
                    SettingsMenuItem(Icons.Default.Code, "Developer", "Global mpv.conf editor") { currentPage = "developer" }
                    SettingsMenuItem(Icons.Default.Info, "About mpv", "Engine info & version") { currentPage = "about" }
                }

                "library" -> {
                    SectionLabel("Appearance")
                    SettingsSwitchRow(Icons.Default.Check, "Mark last played media", "Highlight last played video & folder", settings.markLastPlayed) {
                        onUpdateSettings(settings.copy(markLastPlayed = it))
                    }
                    SettingsSwitchRow(Icons.Default.PlayCircleOutline, "Floating play button", "Show quick resume FAB on home screen", settings.showFloatingPlayButton) {
                        onUpdateSettings(settings.copy(showFloatingPlayButton = it))
                    }
                    SettingsSwitchRow(Icons.Default.RestartAlt, "Resume playback", "Continue videos from last watched time", settings.resumePlayback) {
                        onUpdateSettings(settings.copy(resumePlayback = it))
                    }
                    SettingsSwitchRow(Icons.Default.Layers, "Grid view", "Show 2-column thumbnail grid", settings.gridLayout) {
                        onUpdateSettings(settings.copy(gridLayout = it))
                    }

                    SectionLabel("Scan & Folders")
                    Column(modifier = Modifier.fillMaxWidth().neonGlassCard(14).padding(14.dp)) {
                        Text("Manage folders", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text("Tap a folder to hide or show it in the library", color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp)
                        Spacer(modifier = Modifier.height(8.dp))
                        if (allFolderNames.isEmpty()) {
                            Text("No folders scanned yet.", color = Color.Gray, fontSize = 12.sp)
                        } else {
                            allFolderNames.forEach { folder ->
                                val hidden = folder in settings.excludedFolders
                                Row(
                                    modifier = Modifier.fillMaxWidth().clickable {
                                        val updated = if (hidden) settings.excludedFolders - folder else settings.excludedFolders + folder
                                        onUpdateSettings(settings.copy(excludedFolders = updated))
                                    }.padding(vertical = 7.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(folder, color = if (hidden) Color.Gray else Color.White, fontSize = 14.sp)
                                    Text(if (hidden) "Hidden" else "Visible", color = if (hidden) NeonMagenta else NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().neonGlassCard(14).clickable { onForceRescan() }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Refresh, null, tint = NeonCyan)
                        Spacer(modifier = Modifier.width(14.dp))
                        Column {
                            Text("Force rescan storage", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text("Re-index all video folders on device", color = Color.White.copy(alpha = 0.65f), fontSize = 12.sp)
                        }
                    }
                }

                "video" -> {
                    SectionLabel("4K Performance Presets (Redmi Note 13 5G)")
                    PRESET_OPTIONS.forEach { preset ->
                        val active = settings.activePreset == preset
                        Row(
                            modifier = Modifier.fillMaxWidth().neonGlassCard(14).clickable {
                                val updated = when (preset) {
                                    PRESET_ULTRA_CACHE -> settings.copy(activePreset = preset, hwDecMode = "mediacodec-copy", toneMapping = "hable", cacheSize = "512MiB", backCacheSize = "120MiB")
                                    PRESET_CPU_FALLBACK -> settings.copy(activePreset = preset, hwDecMode = "no", frameDrop = "decoder+vo", cacheSize = "150MiB", backCacheSize = "55MiB")
                                    else -> settings.copy(activePreset = preset, hwDecMode = "mediacodec", toneMapping = "bt.2446a", cacheSize = "150MiB", backCacheSize = "55MiB")
                                }
                                onUpdateSettings(updated)
                            }.padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(preset, color = if (active) NeonCyan else Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            if (active) Icon(Icons.Default.Check, null, tint = NeonCyan)
                        }
                    }

                    SectionLabel("Manual Decoder Options")
                    CycleSettingCard("Hardware Decode (hwdec)", settings.hwDecMode, listOf("mediacodec", "mediacodec-copy", "auto", "no")) {
                        onUpdateSettings(settings.copy(hwDecMode = it))
                    }
                    CycleSettingCard("Video Output (vo, on next launch)", settings.voMode, listOf("gpu", "gpu-next")) {
                        onUpdateSettings(settings.copy(voMode = it))
                    }
                    CycleSettingCard("HDR Tone Mapping", settings.toneMapping, listOf("bt.2446a", "hable", "reinhard", "mobius", "clip")) {
                        onUpdateSettings(settings.copy(toneMapping = it))
                    }
                    CycleSettingCard("Frame Drop", settings.frameDrop, listOf("decoder+vo", "vo", "decoder", "no")) {
                        onUpdateSettings(settings.copy(frameDrop = it))
                    }
                    CycleSettingCard("Forward Cache", settings.cacheSize, listOf("150MiB", "220MiB", "320MiB", "512MiB")) {
                        onUpdateSettings(settings.copy(cacheSize = it))
                    }
                    SettingsSwitchRow(Icons.Default.ScreenRotation, "Auto-landscape on play", "Rotate player into landscape automatically", settings.autoLandscape) {
                        onUpdateSettings(settings.copy(autoLandscape = it))
                    }
                    SettingsSwitchRow(Icons.Default.PictureInPictureAlt, "Auto Picture-in-Picture", "Enter mini player when pressing Home", settings.autoPip) {
                        onUpdateSettings(settings.copy(autoPip = it))
                    }
                    SettingsSwitchRow(Icons.Default.BrightnessHigh, "Keep screen on", "Prevent sleep during video playback", settings.keepScreenOn) {
                        onUpdateSettings(settings.copy(keepScreenOn = it))
                    }
                }

                "audio" -> {
                    SettingsSwitchRow(Icons.Default.VolumeUp, "Stereo Downmix (5.1 → 2.0)", "Boosts dialogue clarity on phone speakers", settings.stereoDownmix) {
                        onUpdateSettings(settings.copy(stereoDownmix = it))
                    }
                    Column(modifier = Modifier.fillMaxWidth().neonGlassCard(14).padding(14.dp)) {
                        Text("Max Volume Boost: ${settings.maxVolumeBoost}%", color = Color.White, fontWeight = FontWeight.Bold)
                        Slider(
                            value = settings.maxVolumeBoost.toFloat(),
                            onValueChange = { onUpdateSettings(settings.copy(maxVolumeBoost = it.toInt())) },
                            valueRange = 100f..200f
                        )
                    }
                }

                "subtitles" -> {
                    SectionLabel("Live Subtitle Preview")
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .neonGlassCard(14)
                            .padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val bgColor = when (settings.subBgMode) {
                            "Black" -> Color(0xE6000000)
                            "Translucent" -> Color(0x80000000)
                            else -> Color.Transparent
                        }
                        Box(
                            modifier = Modifier
                                .background(bgColor, RoundedCornerShape(6.dp))
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "தமிழ் துணைத்தலைப்பு மாதிரி\nCrisp bold readable subtitle",
                                color = parseHexColor(settings.subColorHex),
                                fontSize = (settings.subFontSize / 2.6f).coerceIn(13f, 28f).sp,
                                lineHeight = (settings.subFontSize / 2.0f).coerceIn(18f, 38f).sp,
                                letterSpacing = (settings.subSpacing * 0.55f).sp,
                                fontWeight = if (settings.subBold) FontWeight.Bold else FontWeight.Normal,
                                textAlign = TextAlign.Center,
                                style = TextStyle(
                                    shadow = Shadow(
                                        color = Color.Black,
                                        offset = Offset(2f, 2f),
                                        blurRadius = (settings.subBorderSize * 1.8f).coerceAtLeast(2f)
                                    )
                                )
                            )
                        }
                    }

                    SettingsSwitchRow(Icons.Default.FormatBold, "Bold text (fixes thin letters)", "Forces heavier stroke for Tamil & English", settings.subBold) {
                        onUpdateSettings(settings.copy(subBold = it))
                    }
                    SliderSettingCard("Font Size (mpv)", "${settings.subFontSize}", settings.subFontSize.toFloat(), 24f..86f) {
                        onUpdateSettings(settings.copy(subFontSize = it.toInt()))
                    }
                    SliderSettingCard("Letter Spacing (fixes joined letters)", "${"%.1f".format(settings.subSpacing)}", settings.subSpacing, 0f..6f) {
                        onUpdateSettings(settings.copy(subSpacing = it))
                    }
                    SliderSettingCard("Outline / Border Thickness", "${"%.1f".format(settings.subBorderSize)}", settings.subBorderSize, 0f..6f) {
                        onUpdateSettings(settings.copy(subBorderSize = it))
                    }
                    SliderSettingCard("Shadow Depth", "${"%.1f".format(settings.subShadowOffset)}", settings.subShadowOffset, 0f..4f) {
                        onUpdateSettings(settings.copy(subShadowOffset = it))
                    }
                    SliderSettingCard("Vertical Margin", "${settings.subMarginY}", settings.subMarginY.toFloat(), 12f..110f) {
                        onUpdateSettings(settings.copy(subMarginY = it.toInt()))
                    }

                    // Colour swatches
                    Column(modifier = Modifier.fillMaxWidth().neonGlassCard(14).padding(14.dp)) {
                        Text("Subtitle Colour", color = Color.White, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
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

                    CycleSettingCard("Font Family (Auto best for Tamil+Eng)", settings.subFontFamily, SUB_FONT_OPTIONS) {
                        onUpdateSettings(settings.copy(subFontFamily = it))
                    }
                    CycleSettingCard("Background Box", settings.subBgMode, listOf("None", "Translucent", "Black")) {
                        onUpdateSettings(settings.copy(subBgMode = it))
                    }
                    CycleSettingCard("ASS Style Override (force = fix MKV styles)", settings.subAssOverride, ASS_OVERRIDE_OPTIONS) {
                        onUpdateSettings(settings.copy(subAssOverride = it))
                    }
                    SettingsSwitchRow(Icons.Default.Subtitles, "Use MKV embedded fonts", "Disable to stop thin embedded fonts overriding style", settings.embeddedFonts) {
                        onUpdateSettings(settings.copy(embeddedFonts = it))
                    }
                    CycleSettingCard("Subtitle Encoding", settings.subCodepage, listOf("auto", "utf-8", "cp1252")) {
                        onUpdateSettings(settings.copy(subCodepage = it))
                    }
                    OutlinedButton(
                        onClick = {
                            onUpdateSettings(
                                settings.copy(
                                    subFontFamily = "Auto",
                                    subFontSize = 52,
                                    subBold = true,
                                    subSpacing = 1.5f,
                                    subBorderSize = 3.2f,
                                    subShadowOffset = 1.5f,
                                    subMarginY = 44,
                                    subColorHex = "#FFFFFFFF",
                                    subBgMode = "None",
                                    subAssOverride = "force",
                                    embeddedFonts = false
                                )
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Reset Subtitle Style to Crisp Defaults", color = NeonCyan, fontWeight = FontWeight.Bold)
                    }
                }

                "gestures" -> {
                    SettingsSwitchRow(Icons.Default.Gesture, "Enable Swipe Gestures", "Left = Brightness, Right = Volume, Horizontal = Seek", settings.swipeGesturesEnabled) {
                        onUpdateSettings(settings.copy(swipeGesturesEnabled = it))
                    }
                    CycleSettingCard("Double-Tap Seek Seconds", "${settings.doubleTapSeekSec}s", listOf("5", "10", "15", "30")) {
                        onUpdateSettings(settings.copy(doubleTapSeekSec = it.toInt()))
                    }
                }

                "developer" -> {
                    Column(modifier = Modifier.fillMaxWidth().neonGlassCard(14).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Global mpv.conf", color = NeonCyan, fontWeight = FontWeight.Bold)
                        OutlinedTextField(
                            value = settings.customMpvConf,
                            onValueChange = { onUpdateSettings(settings.copy(customMpvConf = it)) },
                            modifier = Modifier.fillMaxWidth().height(210.dp),
                            textStyle = LocalTextStyle.current.copy(color = Color.White, fontSize = 12.sp)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = {
                                    onUpdateSettings(settings.copy(customMpvConf = DEFAULT_MPV_CONF))
                                    onApplyMpvConf(DEFAULT_MPV_CONF)
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Reset", color = NeonCyan) }
                            Button(
                                onClick = { onApplyMpvConf(settings.customMpvConf) },
                                colors = ButtonDefaults.buttonColors(containerColor = NeonMagenta),
                                modifier = Modifier.weight(1f)
                            ) { Text("Apply & Save", color = Color.White, fontWeight = FontWeight.Bold) }
                        }
                    }
                }

                "about" -> {
                    Column(modifier = Modifier.fillMaxWidth().neonGlassCard(14).padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("NeonGlass MPV v3.0", color = NeonCyan, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                        Text("Pure video player edition (no audio dubbing or AI models bundled).", color = Color.White, fontSize = 13.sp)
                        Text("Engine: libmpv + FFmpeg + libass + libplacebo", color = Color.White.copy(alpha = 0.85f), fontSize = 13.sp)
                        Text("Subtitle fix: Bold stroke + letter spacing + border + ASS force override + system font copy.", color = NeonMagenta, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, color = NeonCyan, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp, top = 4.dp))
}

@Composable
private fun SettingsMenuItem(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().neonGlassCard(14).clickable { onClick() }.padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = NeonCyan)
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Color.White, fontSize = 15.5.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = Color.White.copy(alpha = 0.65f), fontSize = 11.5.sp)
        }
        Icon(Icons.Default.KeyboardArrowRight, null, tint = Color.White.copy(alpha = 0.45f))
    }
}

@Composable
private fun SettingsSwitchRow(icon: ImageVector, title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().neonGlassCard(14).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Color.White.copy(alpha = 0.85f))
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp)
            Text(subtitle, color = Color.White.copy(alpha = 0.65f), fontSize = 11.5.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun CycleSettingCard(label: String, currentValue: String, options: List<String>, onSelect: (String) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().neonGlassCard(14).clickable {
            val next = options[(options.indexOf(currentValue) + 1) % options.size]
            onSelect(next)
        }.padding(14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        Text(currentValue, color = NeonCyan, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SliderSettingCard(label: String, valueText: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().neonGlassCard(14).padding(14.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = Color.White, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
            Text(valueText, color = NeonCyan, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}
