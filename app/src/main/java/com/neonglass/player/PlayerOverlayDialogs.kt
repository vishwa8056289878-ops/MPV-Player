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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

@Composable
fun AudioTrackDialog(
    tracks: List<MpvTrack>,
    audioDelay: Double,
    stereoDownmix: Boolean,
    volumeBoost: Int,
    maxVolumeBoost: Int,
    onSelectTrack: (Int) -> Unit,
    onAudioDelayChange: (Double) -> Unit,
    onToggleStereo: (Boolean) -> Unit,
    onVolumeBoostChange: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    Box(
        modifier = Modifier.fillMaxSize().background(Color(0x99000000)).clickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .width(340.dp)
                .heightIn(max = 380.dp)
                .neonGlassCard(20)
                .clickable(enabled = false) {}
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("AUDIO TRACKS", color = NeonCyan, fontWeight = FontWeight.Bold, fontSize = 14.sp)

            Row(
                modifier = Modifier.fillMaxWidth().clickable { onSelectTrack(0); onDismiss() }.padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Disable Audio", color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp)
            }

            if (tracks.isEmpty()) {
                Text("Default embedded audio track", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
            } else {
                tracks.forEach { t ->
                    val label = buildString {
                        append("Track ${t.id}")
                        if (t.lang.isNotBlank()) append(" [${t.lang.uppercase(Locale.US)}]")
                        if (t.title.isNotBlank()) append(" • ${t.title}")
                        if (t.codec.isNotBlank()) append(" (${t.codec.uppercase(Locale.US)}${if (t.channels > 0) " ${t.channels}ch" else ""})")
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onSelectTrack(t.id); onDismiss() }.padding(vertical = 7.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(label, color = if (t.selected) NeonCyan else Color.White, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
                        if (t.selected) Icon(Icons.Default.Check, null, tint = NeonCyan, modifier = Modifier.size(18.dp))
                    }
                }
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.15f))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Stereo Downmix (5.1 → 2.0)", color = Color.White, fontSize = 12.sp)
                Switch(checked = stereoDownmix, onCheckedChange = onToggleStereo)
            }
            Text("Software Volume: $volumeBoost%", color = NeonCyan, fontSize = 12.sp)
            Slider(
                value = volumeBoost.toFloat(),
                onValueChange = { onVolumeBoostChange(it.toInt()) },
                valueRange = 0f..maxVolumeBoost.toFloat()
            )
            InlineDelayRow("Audio Delay", audioDelay, onAudioDelayChange)
        }
    }
}

@Composable
fun SubtitleDialog(
    tracks: List<SubtitleTrackInfo>,
    settings: AppSettings,
    subDelay: Double,
    onSelectTrack: (SubtitleTrackInfo?) -> Unit,
    onPickForcedTrack: () -> Unit,
    onRefreshTracks: () -> Unit,
    onReloadStyle: () -> Unit,
    onLoadExternalFile: () -> Unit,
    onUpdateSettings: (AppSettings) -> Unit,
    onSubDelayChange: (Double) -> Unit,
    onDismiss: () -> Unit
) {
    val activeTrack = tracks.firstOrNull { it.isSelected }
    val bgModes = listOf("None", "Translucent", "Black")

    Box(
        modifier = Modifier.fillMaxSize().background(Color(0x99000000)).clickable { onDismiss() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .width(360.dp)
                .heightIn(max = 420.dp)
                .neonGlassCard(20)
                .clickable(enabled = false) {}
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("SUBTITLES & CRISP STYLE", color = NeonCyan, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Row {
                    IconButton(onClick = onRefreshTracks, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.Refresh, "Refresh tracks", tint = NeonCyan, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.Close, "Close", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
            }

            // Quick Actions Row
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = onLoadExternalFile, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
                    Icon(Icons.Default.FolderOpen, null, tint = NeonMagenta, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Load .SRT/.ASS", color = NeonMagenta, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(onClick = onPickForcedTrack, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp)) {
                    Text("Pick Forced", color = NeonCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }

            // Track List
            Row(modifier = Modifier.fillMaxWidth().clickable { onSelectTrack(null); onDismiss() }.padding(vertical = 4.dp)) {
                Text("Disable Subtitles", color = if (activeTrack == null) NeonCyan else Color.White.copy(alpha = 0.75f), fontSize = 12.5.sp)
            }
            if (tracks.isEmpty()) {
                Text("No subtitle tracks detected yet.", color = Color.Gray, fontSize = 11.5.sp)
            } else {
                tracks.forEach { t ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onSelectTrack(t); onDismiss() }.padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = t.displayLabel,
                            color = if (t.isSelected) NeonCyan else if (t.looksForced) NeonMagenta else Color.White,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                        if (t.isSelected) Icon(Icons.Default.Check, null, tint = NeonCyan, modifier = Modifier.size(18.dp))
                    }
                }
            }

            if (activeTrack?.isBitmap == true) {
                Text(
                    "Note: This is a bitmap track (PGS/DVD/DVB). Font, bold, spacing & colour only apply to text subtitles (SRT/ASS/VTT).",
                    color = Color(0xFFFFB74D),
                    fontSize = 11.sp
                )
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Forced Subtitles Only", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text("Shows forced signs/dialogue lines only", color = Color.White.copy(alpha = 0.6f), fontSize = 10.sp)
                }
                Switch(
                    checked = settings.forcedOnlyMode,
                    onCheckedChange = { onUpdateSettings(settings.copy(forcedOnlyMode = it)) }
                )
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.15f))

            // Quick Script Presets
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier.weight(1f).neonGlassPill(NeonCyan).clickable {
                        onUpdateSettings(
                            settings.copy(
                                subFontFamily = "Noto Sans",
                                subBold = true,
                                subFontSize = 56,
                                subSpacing = 1.8f,
                                subBorderSize = 3.0f,
                                subShadowOffset = 1.8f,
                                subAssOverride = "strip",
                                embeddedFonts = false
                            )
                        )
                    }.padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("English Crisp", color = NeonCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                Box(
                    modifier = Modifier.weight(1f).neonGlassPill(NeonMagenta).clickable {
                        onUpdateSettings(
                            settings.copy(
                                subFontFamily = "Noto Sans Tamil",
                                subBold = true,
                                subFontSize = 56,
                                subSpacing = 0.0f,
                                subBorderSize = 2.8f,
                                subShadowOffset = 1.8f,
                                subAssOverride = "strip",
                                embeddedFonts = false
                            )
                        )
                    }.padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("Tamil Crisp (0 sp)", color = NeonMagenta, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }

            // Font Family Cycle
            Row(
                modifier = Modifier.fillMaxWidth().neonGlassPill().clickable {
                    val idx = SUB_FONT_OPTIONS.indexOf(settings.subFontFamily).let { if (it < 0) 0 else it }
                    val next = SUB_FONT_OPTIONS[(idx + 1) % SUB_FONT_OPTIONS.size]
                    val adjustedSpacing = when {
                        next == "Noto Sans Tamil" -> 0.0f
                        settings.subFontFamily == "Noto Sans Tamil" && settings.subSpacing == 0.0f -> 1.8f
                        else -> settings.subSpacing
                    }
                    onUpdateSettings(settings.copy(subFontFamily = next, subSpacing = adjustedSpacing))
                }.padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Font Family (Tap to switch)", color = Color.White, fontSize = 12.sp)
                Text(settings.subFontFamily, color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Bold Text (Anti-Thin)", color = Color.White, fontSize = 12.sp)
                Switch(checked = settings.subBold, onCheckedChange = { onUpdateSettings(settings.copy(subBold = it)) })
            }
            Text("Font Size: ${settings.subFontSize}", color = Color.White, fontSize = 12.sp)
            Slider(value = settings.subFontSize.toFloat(), onValueChange = { onUpdateSettings(settings.copy(subFontSize = it.toInt())) }, valueRange = 24f..90f)

            Text(
                "Letter Spacing: ${String.format(Locale.US, "%.1f", settings.subSpacing)}" +
                    if (settings.subFontFamily == "Noto Sans Tamil") " (keep 0.0 for Tamil)" else " (Anti-Joined)",
                color = Color.White,
                fontSize = 12.sp
            )
            Slider(value = settings.subSpacing, onValueChange = { onUpdateSettings(settings.copy(subSpacing = it)) }, valueRange = 0f..6f)

            Text("Outline Thickness: ${String.format(Locale.US, "%.1f", settings.subBorderSize)}", color = Color.White, fontSize = 12.sp)
            Slider(value = settings.subBorderSize, onValueChange = { onUpdateSettings(settings.copy(subBorderSize = it)) }, valueRange = 0f..6f)

            Text("Shadow Depth: ${String.format(Locale.US, "%.1f", settings.subShadowOffset)}", color = Color.White, fontSize = 12.sp)
            Slider(value = settings.subShadowOffset, onValueChange = { onUpdateSettings(settings.copy(subShadowOffset = it)) }, valueRange = 0f..4f)

            Text("Vertical Margin: ${settings.subMarginY}", color = Color.White, fontSize = 12.sp)
            Slider(value = settings.subMarginY.toFloat(), onValueChange = { onUpdateSettings(settings.copy(subMarginY = it.toInt())) }, valueRange = 10f..120f)

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                SUB_COLOR_OPTIONS.forEach { (_, hex) ->
                    val sel = settings.subColorHex == hex
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(parseHexColor(hex))
                            .border(if (sel) 2.5.dp else 1.dp, if (sel) NeonMagenta else Color.Gray, CircleShape)
                            .clickable { onUpdateSettings(settings.copy(subColorHex = hex)) }
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.weight(1f).neonGlassPill().clickable {
                        val next = ASS_OVERRIDE_OPTIONS[(ASS_OVERRIDE_OPTIONS.indexOf(settings.subAssOverride).coerceAtLeast(0) + 1) % ASS_OVERRIDE_OPTIONS.size]
                        onUpdateSettings(settings.copy(subAssOverride = next))
                    }.padding(horizontal = 8.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("ASS", color = Color.White, fontSize = 11.5.sp)
                    Text(settings.subAssOverride, color = NeonCyan, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }
                Row(
                    modifier = Modifier.weight(1f).neonGlassPill().clickable {
                        val next = bgModes[(bgModes.indexOf(settings.subBgMode).coerceAtLeast(0) + 1) % bgModes.size]
                        onUpdateSettings(settings.copy(subBgMode = next))
                    }.padding(horizontal = 8.dp, vertical = 7.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("BG", color = Color.White, fontSize = 11.5.sp)
                    Text(settings.subBgMode, color = NeonCyan, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                }
            }

            InlineDelayRow("Sub Delay", subDelay, onSubDelayChange)

            OutlinedButton(onClick = onReloadStyle, modifier = Modifier.fillMaxWidth()) {
                Text("Redraw / Reload Active Subtitle", color = NeonCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun AdvancedEngineDrawer(
    settings: AppSettings,
    chapters: List<MpvChapter>,
    aspectMode: String,
    rotationDeg: Int,
    speed: Double,
    showStats: Boolean,
    brightnessEq: Int,
    contrastEq: Int,
    saturationEq: Int,
    gammaEq: Int,
    abState: String,
    onSelectPreset: (String) -> Unit,
    onCycleHwDec: () -> Unit,
    onCycleToneMap: () -> Unit,
    onCycleFrameDrop: () -> Unit,
    onCycleCache: () -> Unit,
    onCycleAspect: () -> Unit,
    onRotate90: () -> Unit,
    onSpeedChange: (Double) -> Unit,
    onToggleStats: (Boolean) -> Unit,
    onEqChange: (Int, Int, Int, Int) -> Unit,
    onResetEq: () -> Unit,
    onAbAction: () -> Unit,
    onJumpChapter: (Int) -> Unit,
    onApplyConf: (String) -> Unit,
    onClose: () -> Unit
) {
    var confText by remember(settings.customMpvConf) { mutableStateOf(settings.customMpvConf) }

    Column(
        modifier = Modifier
            .fillMaxHeight()
            .width(320.dp)
            .padding(10.dp)
            .neonGlassCard(20)
            .clickable(enabled = false) {}
            .padding(14.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("ADVANCED 4K ENGINE", color = NeonMagenta, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
            IconButton(onClick = onClose, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.Close, "Close", tint = Color.White)
            }
        }

        // Quick 4K Profiles
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            listOf(PRESET_BALANCED_4K to "4K HDR", PRESET_ULTRA_CACHE to "512M", PRESET_CPU_FALLBACK to "CPU").forEach { (preset, shortLabel) ->
                val sel = settings.activePreset == preset
                Box(
                    modifier = Modifier.weight(1f).neonGlassPill(if (sel) NeonMagenta else NeonCyan).clickable { onSelectPreset(preset) }.padding(vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(shortLabel, color = if (sel) NeonMagenta else Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        DrawerCycleRow("HW Decode", settings.hwDecMode, onCycleHwDec)
        DrawerCycleRow("HDR Tone Map", settings.toneMapping, onCycleToneMap)
        DrawerCycleRow("Frame Drop", settings.frameDrop, onCycleFrameDrop)
        DrawerCycleRow("Cache Size", settings.cacheSize, onCycleCache)
        DrawerCycleRow("Aspect Ratio", aspectMode, onCycleAspect)
        DrawerCycleRow("Rotation", "${rotationDeg}°", onRotate90)
        DrawerCycleRow("A-B Loop", abState, onAbAction)

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Show Live Stats Overlay", color = Color.White, fontSize = 12.sp)
            Switch(checked = showStats, onCheckedChange = onToggleStats)
        }

        Text("Speed: ${String.format(Locale.US, "%.2f", speed)}x", color = NeonCyan, fontSize = 12.sp)
        Slider(value = speed.toFloat(), onValueChange = { onSpeedChange(it.toDouble()) }, valueRange = 0.25f..3.0f)

        HorizontalDivider(color = Color.White.copy(alpha = 0.15f))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("VIDEO EQUALIZER", color = NeonCyan, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            Text("Reset", color = NeonMagenta, fontSize = 11.sp, modifier = Modifier.clickable { onResetEq() })
        }
        Text("Brightness: $brightnessEq", color = Color.White, fontSize = 11.sp)
        Slider(value = brightnessEq.toFloat(), onValueChange = { onEqChange(it.toInt(), contrastEq, saturationEq, gammaEq) }, valueRange = -50f..50f)
        Text("Contrast: $contrastEq", color = Color.White, fontSize = 11.sp)
        Slider(value = contrastEq.toFloat(), onValueChange = { onEqChange(brightnessEq, it.toInt(), saturationEq, gammaEq) }, valueRange = -50f..50f)
        Text("Saturation: $saturationEq", color = Color.White, fontSize = 11.sp)
        Slider(value = saturationEq.toFloat(), onValueChange = { onEqChange(brightnessEq, contrastEq, it.toInt(), gammaEq) }, valueRange = -50f..50f)
        Text("Gamma: $gammaEq", color = Color.White, fontSize = 11.sp)
        Slider(value = gammaEq.toFloat(), onValueChange = { onEqChange(brightnessEq, contrastEq, saturationEq, it.toInt()) }, valueRange = -50f..50f)

        if (chapters.isNotEmpty()) {
            HorizontalDivider(color = Color.White.copy(alpha = 0.15f))
            Text("CHAPTERS (${chapters.size})", color = NeonCyan, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            chapters.forEach { ch ->
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { onJumpChapter(ch.index) }.padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(ch.title, color = Color.White, fontSize = 11.5.sp, modifier = Modifier.weight(1f))
                    Text(formatDuration((ch.timeSec * 1000).toLong()), color = NeonCyan, fontSize = 11.sp)
                }
            }
        }

        HorizontalDivider(color = Color.White.copy(alpha = 0.15f))
        OutlinedTextField(
            value = confText,
            onValueChange = { confText = it },
            label = { Text("mpv.conf", color = NeonCyan) },
            modifier = Modifier.fillMaxWidth().height(90.dp),
            textStyle = LocalTextStyle.current.copy(color = Color.White, fontSize = 11.sp)
        )
        Button(
            onClick = { onApplyConf(confText) },
            colors = ButtonDefaults.buttonColors(containerColor = NeonMagenta),
            modifier = Modifier.fillMaxWidth()
        ) { Text("Apply & Save mpv.conf", color = Color.White, fontWeight = FontWeight.Bold) }
    }
}

@Composable
fun StatsOverlayCard(stats: PlaybackStats, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .neonGlassCard(12)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text("STATS", color = NeonCyan, fontWeight = FontWeight.Bold, fontSize = 10.sp)
        StatLine("Video", "${stats.videoCodec} • ${stats.resolution}")
        StatLine("FPS / Bitrate", "${stats.fps} • ${stats.bitrateMbps}")
        StatLine("Decoder", "${stats.hwdecActive} (Drop: ${stats.droppedFrames})")
        StatLine("Colour", stats.colorInfo)
        StatLine("Audio", "${stats.audioCodec} • ${stats.audioChannels}")
        StatLine("Cache", stats.cacheSeconds)
    }
}

@Composable
private fun StatLine(k: String, v: String) {
    Text("$k: $v", color = Color.White, fontSize = 10.sp)
}

@Composable
private fun DrawerCycleRow(label: String, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().neonGlassPill().clickable { onClick() }.padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = Color.White, fontSize = 12.sp)
        Text(value, color = NeonCyan, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    }
}

@Composable
private fun InlineDelayRow(label: String, delaySec: Double, onUpdate: (Double) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text("$label: ${String.format(Locale.US, "%+.1f", delaySec)}s", color = Color.White, fontSize = 12.sp)
        Row {
            IconButton(onClick = { onUpdate(delaySec - 0.1) }, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.Remove, "Minus", tint = NeonCyan)
            }
            IconButton(onClick = { onUpdate(0.0) }, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.Refresh, "Reset", tint = Color.White)
            }
            IconButton(onClick = { onUpdate(delaySec + 0.1) }, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.Add, "Plus", tint = NeonMagenta)
            }
        }
    }
}
