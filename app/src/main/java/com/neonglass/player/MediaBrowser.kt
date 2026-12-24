package com.neonglass.player

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class VideoItem(
    val id: Long,
    val uri: Uri,
    val name: String,
    val folderName: String,
    val durationMs: Long,
    val sizeBytes: Long,
    val width: Int,
    val height: Int
)

data class VideoFolder(
    val name: String,
    val videos: List<VideoItem>
)

suspend fun scanDeviceVideos(context: Context): List<VideoFolder> = withContext(Dispatchers.IO) {
    val videos = mutableListOf<VideoItem>()
    val projection = arrayOf(
        MediaStore.Video.Media._ID,
        MediaStore.Video.Media.DISPLAY_NAME,
        MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
        MediaStore.Video.Media.DURATION,
        MediaStore.Video.Media.SIZE,
        MediaStore.Video.Media.WIDTH,
        MediaStore.Video.Media.HEIGHT
    )
    val sortOrder = "${MediaStore.Video.Media.DATE_MODIFIED} DESC"

    context.contentResolver.query(
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
        projection,
        null,
        null,
        sortOrder
    )?.use { cursor ->
        val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
        val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
        val bucketCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
        val durCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
        val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
        val wCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
        val hCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)

        while (cursor.moveToNext()) {
            val id = cursor.getLong(idCol)
            val contentUri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
            videos.add(
                VideoItem(
                    id = id,
                    uri = contentUri,
                    name = cursor.getString(nameCol) ?: "Unknown Video",
                    folderName = cursor.getString(bucketCol) ?: "Internal Storage",
                    durationMs = cursor.getLong(durCol),
                    sizeBytes = cursor.getLong(sizeCol),
                    width = cursor.getInt(wCol),
                    height = cursor.getInt(hCol)
                )
            )
        }
    }

    videos.groupBy { it.folderName }
        .map { (folder, list) -> VideoFolder(folder, list) }
        .sortedBy { it.name.lowercase() }
}

fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

fun formatFileSize(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) "%.2f GB".format(mb / 1024.0) else "%.1f MB".format(mb)
}

@Composable
fun MediaBrowserScreen(
    folders: List<VideoFolder>,
    hasPermission: Boolean,
    aiStatus: String,
    lastPlayedVideo: VideoItem?,
    showFloatingPlayButton: Boolean,
    onRequestPermission: () -> Unit,
    onRefresh: () -> Unit,
    onPickExternalFile: () -> Unit,
    onOpenSettings: () -> Unit,
    onPlayLast: () -> Unit,
    onVideoSelected: (VideoItem) -> Unit
) {
    var selectedFolder by remember { mutableStateOf<VideoFolder?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .neonGlassCard(18)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    if (selectedFolder != null) {
                        IconButton(onClick = { selectedFolder = null }) {
                            Icon(Icons.Default.ArrowBack, "Back", tint = NeonCyan)
                        }
                    }
                    Column {
                        Text(
                            text = selectedFolder?.name ?: "NEONGLASS MPV",
                            color = NeonCyan,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 17.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = aiStatus,
                            color = Color.White.copy(alpha = 0.7f),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Row {
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Default.Refresh, "Refresh", tint = Color.White)
                    }
                    IconButton(onClick = onPickExternalFile) {
                        Icon(Icons.Default.FolderOpen, "Browse Any File", tint = NeonCyan)
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, "Settings", tint = NeonMagenta)
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (!hasPermission) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        modifier = Modifier.neonGlassCard(20).padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Media Permission Required", color = NeonCyan, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text(
                            "Grant video access to display all folders and movies on your phone.",
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 13.sp
                        )
                        Button(
                            onClick = onRequestPermission,
                            colors = ButtonDefaults.buttonColors(containerColor = NeonMagenta)
                        ) {
                            Text("Allow Video Access", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else if (folders.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No videos found. Tap the folder icon above to open any file.", color = Color.White.copy(alpha = 0.7f))
                }
            } else if (selectedFolder == null) {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(folders, key = { it.name }) { folder ->
                        val hasLastPlayed = lastPlayedVideo?.folderName == folder.name
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .neonGlassCard(16)
                                .clickable { selectedFolder = folder }
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Folder, null, tint = NeonCyan, modifier = Modifier.size(34.dp))
                            Spacer(modifier = Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = folder.name,
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${folder.videos.size} video${if (folder.videos.size == 1) "" else "s"}" +
                                        if (hasLastPlayed) " • Last Played" else "",
                                    color = NeonMagenta,
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }
                }
            } else {
                val currentVideos = folders.find { it.name == selectedFolder?.name }?.videos ?: selectedFolder!!.videos
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(currentVideos, key = { it.id }) { video ->
                        val ext = video.name.substringAfterLast('.', "VID").uppercase()
                        val resTag = when {
                            video.height >= 2000 || video.width >= 3800 -> "4K"
                            video.height >= 1000 -> "1080p"
                            video.height >= 700 -> "720p"
                            else -> "SD"
                        }
                        val isLastPlayed = lastPlayedVideo?.id == video.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .neonGlassCard(16)
                                .clickable { onVideoSelected(video) }
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Movie,
                                null,
                                tint = if (isLastPlayed) NeonCyan else NeonMagenta,
                                modifier = Modifier.size(32.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = video.name,
                                    color = if (isLastPlayed) NeonCyan else Color.White,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "$ext • $resTag • ${formatDuration(video.durationMs)} • ${formatFileSize(video.sizeBytes)}",
                                    color = NeonCyan.copy(alpha = 0.85f),
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showFloatingPlayButton) {
            FloatingActionButton(
                onClick = onPlayLast,
                containerColor = NeonMagenta,
                contentColor = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(22.dp)
            ) {
                Icon(Icons.Default.PlayArrow, "Resume Last Played")
            }
        }
    }
}
