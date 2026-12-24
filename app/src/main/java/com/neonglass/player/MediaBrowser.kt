package com.neonglass.player

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
    val height: Int,
    val dateModifiedSec: Long
)

data class VideoFolder(
    val name: String,
    val videos: List<VideoItem>
) {
    val totalSizeBytes: Long get() = videos.sumOf { it.sizeBytes }
}

suspend fun scanDeviceVideos(context: Context): List<VideoFolder> = withContext(Dispatchers.IO) {
    val videos = mutableListOf<VideoItem>()
    val projection = arrayOf(
        MediaStore.Video.Media._ID,
        MediaStore.Video.Media.DISPLAY_NAME,
        MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
        MediaStore.Video.Media.DURATION,
        MediaStore.Video.Media.SIZE,
        MediaStore.Video.Media.WIDTH,
        MediaStore.Video.Media.HEIGHT,
        MediaStore.Video.Media.DATE_MODIFIED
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
        val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_MODIFIED)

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
                    height = cursor.getInt(hCol),
                    dateModifiedSec = cursor.getLong(dateCol)
                )
            )
        }
    }

    videos.groupBy { it.folderName }
        .map { (folder, list) -> VideoFolder(folder, list) }
        .sortedBy { it.name.lowercase() }
}

private suspend fun loadVideoThumbnail(context: Context, video: VideoItem): ImageBitmap? =
    withContext(Dispatchers.IO) {
        runCatching {
            val bmp: Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                context.contentResolver.loadThumbnail(video.uri, Size(320, 180), null)
            } else {
                @Suppress("DEPRECATION")
                MediaStore.Video.Thumbnails.getThumbnail(
                    context.contentResolver,
                    video.id,
                    MediaStore.Video.Thumbnails.MINI_KIND,
                    null
                )
            }
            bmp?.asImageBitmap()
        }.getOrNull()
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

private fun resolutionTag(v: VideoItem): String = when {
    v.height >= 2000 || v.width >= 3800 -> "4K"
    v.height >= 1000 || v.width >= 1900 -> "1080p"
    v.height >= 700 || v.width >= 1200 -> "720p"
    else -> "SD"
}

private fun sortVideos(list: List<VideoItem>, mode: String): List<VideoItem> = when (mode) {
    "Name" -> list.sortedBy { it.name.lowercase() }
    "Size" -> list.sortedByDescending { it.sizeBytes }
    "Duration" -> list.sortedByDescending { it.durationMs }
    else -> list.sortedByDescending { it.dateModifiedSec }
}

@Composable
fun MediaBrowserScreen(
    folders: List<VideoFolder>,
    hasPermission: Boolean,
    lastPlayedUri: String?,
    lastPlayedFolder: String?,
    showFloatingPlayButton: Boolean,
    sortMode: String,
    gridLayout: Boolean,
    getSavedProgress: (String) -> Float,
    onChangeSort: (String) -> Unit,
    onToggleLayout: () -> Unit,
    onRequestPermission: () -> Unit,
    onRefresh: () -> Unit,
    onPickExternalFile: () -> Unit,
    onOpenNetworkStream: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onPlayLast: () -> Unit,
    onVideoSelected: (VideoItem, List<VideoItem>) -> Unit
) {
    var selectedFolder by remember { mutableStateOf<VideoFolder?>(null) }
    var activeTab by remember { mutableStateOf(0) } // 0 = Folders, 1 = All Videos
    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showSortMenu by remember { mutableStateOf(false) }
    var showUrlDialog by remember { mutableStateOf(false) }
    var streamUrlInput by remember { mutableStateOf("") }

    val allVideos = remember(folders, sortMode) {
        sortVideos(folders.flatMap { it.videos }, sortMode)
    }

    val filteredFolders = remember(folders, searchQuery) {
        if (searchQuery.isBlank()) folders
        else folders.filter { f ->
            f.name.contains(searchQuery, ignoreCase = true) ||
                f.videos.any { it.name.contains(searchQuery, ignoreCase = true) }
        }
    }

    val currentFolderVideos = remember(selectedFolder, folders, searchQuery, sortMode) {
        val raw = folders.find { it.name == selectedFolder?.name }?.videos ?: selectedFolder?.videos.orEmpty()
        val sorted = sortVideos(raw, sortMode)
        if (searchQuery.isBlank()) sorted else sorted.filter { it.name.contains(searchQuery, ignoreCase = true) }
    }

    val filteredAllVideos = remember(allVideos, searchQuery) {
        if (searchQuery.isBlank()) allVideos
        else allVideos.filter { it.name.contains(searchQuery, ignoreCase = true) }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
            // Neon Glass Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .neonGlassCard(18)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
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
                            text = "${folders.size} folders • ${allVideos.size} videos",
                            color = Color.White.copy(alpha = 0.7f),
                            fontSize = 11.sp
                        )
                    }
                }
                Row {
                    IconButton(onClick = {
                        showSearch = !showSearch
                        if (!showSearch) searchQuery = ""
                    }) {
                        Icon(if (showSearch) Icons.Default.Clear else Icons.Default.Search, "Search", tint = Color.White)
                    }
                    Box {
                        IconButton(onClick = { showSortMenu = true }) {
                            Icon(Icons.Default.Sort, "Sort", tint = Color.White)
                        }
                        DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                            listOf("Date", "Name", "Size", "Duration").forEach { mode ->
                                DropdownMenuItem(
                                    text = { Text(if (mode == sortMode) "$mode ✓" else mode) },
                                    onClick = { onChangeSort(mode); showSortMenu = false }
                                )
                            }
                        }
                    }
                    IconButton(onClick = { showUrlDialog = true }) {
                        Icon(Icons.Default.Link, "Stream URL", tint = NeonCyan)
                    }
                    IconButton(onClick = onPickExternalFile) {
                        Icon(Icons.Default.FolderOpen, "Browse File", tint = Color.White)
                    }
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, "Settings", tint = NeonMagenta)
                    }
                }
            }

            if (showSearch) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search videos or folders...", color = Color.Gray) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = LocalTextStyle.current.copy(color = Color.White, fontSize = 14.sp)
                )
            }

            // Tabs (only when not inside a folder)
            if (selectedFolder == null && hasPermission) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = activeTab == 0,
                        onClick = { activeTab = 0 },
                        label = { Text("Folders", color = if (activeTab == 0) NeonCyan else Color.White) }
                    )
                    FilterChip(
                        selected = activeTab == 1,
                        onClick = { activeTab = 1 },
                        label = { Text("All Videos", color = if (activeTab == 1) NeonCyan else Color.White) }
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Default.Refresh, "Rescan", tint = Color.White.copy(alpha = 0.85f))
                    }
                    IconButton(onClick = onToggleLayout) {
                        Icon(
                            if (gridLayout) Icons.Default.ViewList else Icons.Default.GridView,
                            "Toggle Layout",
                            tint = NeonCyan
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            when {
                !hasPermission -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            modifier = Modifier.neonGlassCard(20).padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text("Media Permission Required", color = NeonCyan, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Text(
                                "Allow video access so NeonGlass MPV can list your folders and movies.",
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
                }

                folders.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            "No videos found. Tap the folder icon or link icon above to open media.",
                            color = Color.White.copy(alpha = 0.7f)
                        )
                    }
                }

                selectedFolder == null && activeTab == 0 -> {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(filteredFolders, key = { it.name }) { folder ->
                            val isLastFolder = folder.name == lastPlayedFolder
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .neonGlassCard(16)
                                    .clickable { selectedFolder = folder }
                                    .padding(15.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Folder, null, tint = NeonCyan, modifier = Modifier.size(34.dp))
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = folder.name,
                                        color = if (isLastFolder) NeonCyan else Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${folder.videos.size} video${if (folder.videos.size == 1) "" else "s"} • ${formatFileSize(folder.totalSizeBytes)}" +
                                            if (isLastFolder) " • Last Played" else "",
                                        color = NeonMagenta,
                                        fontSize = 12.sp
                                    )
                                }
                                Icon(Icons.Default.KeyboardArrowRight, null, tint = Color.White.copy(alpha = 0.5f))
                            }
                        }
                    }
                }

                else -> {
                    val listToShow = if (selectedFolder != null) currentFolderVideos else filteredAllVideos
                    if (gridLayout) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(listToShow, key = { it.id }) { video ->
                                VideoGridCard(
                                    video = video,
                                    isLastPlayed = video.uri.toString() == lastPlayedUri,
                                    progress = getSavedProgress(video.uri.toString()),
                                    onClick = { onVideoSelected(video, listToShow) }
                                )
                            }
                        }
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            items(listToShow, key = { it.id }) { video ->
                                VideoListRow(
                                    video = video,
                                    isLastPlayed = video.uri.toString() == lastPlayedUri,
                                    progress = getSavedProgress(video.uri.toString()),
                                    onClick = { onVideoSelected(video, listToShow) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Network Stream URL Dialog (HTTP/HTTPS/HLS/TorrServer)
        if (showUrlDialog) {
            AlertDialog(
                onDismissRequest = { showUrlDialog = false },
                containerColor = Color(0xFF101828),
                title = { Text("Open Network Stream", color = NeonCyan, fontWeight = FontWeight.Bold) },
                text = {
                    OutlinedTextField(
                        value = streamUrlInput,
                        onValueChange = { streamUrlInput = it },
                        label = { Text("HTTP / HLS (.m3u8) / RTSP URL", color = Color.LightGray) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        textStyle = LocalTextStyle.current.copy(color = Color.White, fontSize = 13.sp)
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            val clean = streamUrlInput.trim()
                            if (clean.isNotEmpty()) {
                                showUrlDialog = false
                                onOpenNetworkStream(clean)
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = NeonMagenta)
                    ) { Text("Play", color = Color.White) }
                },
                dismissButton = {
                    TextButton(onClick = { showUrlDialog = false }) { Text("Cancel", color = NeonCyan) }
                }
            )
        }

        if (showFloatingPlayButton && lastPlayedUri != null) {
            FloatingActionButton(
                onClick = onPlayLast,
                containerColor = NeonMagenta,
                contentColor = Color.White,
                modifier = Modifier.align(Alignment.BottomEnd).padding(22.dp)
            ) {
                Icon(Icons.Default.PlayArrow, "Resume Last Played")
            }
        }
    }
}

@Composable
private fun VideoListRow(
    video: VideoItem,
    isLastPlayed: Boolean,
    progress: Float,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    var thumb by remember(video.id) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(video.id) { thumb = loadVideoThumbnail(context, video) }

    val ext = video.name.substringAfterLast('.', "VID").uppercase()
    val res = resolutionTag(video)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .neonGlassCard(14)
            .clickable { onClick() }
            .padding(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .width(96.dp)
                    .height(58.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(0xFF1A1033)),
                contentAlignment = Alignment.Center
            ) {
                if (thumb != null) {
                    Image(
                        bitmap = thumb!!,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(Icons.Default.Movie, null, tint = NeonMagenta, modifier = Modifier.size(28.dp))
                }
                Text(
                    text = formatDuration(video.durationMs),
                    color = Color.White,
                    fontSize = 10.sp,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .background(Color(0xAA000000))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = video.name,
                    color = if (isLastPlayed) NeonCyan else Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(5.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    BadgeTag(res, if (res == "4K") NeonMagenta else NeonCyan)
                    BadgeTag(ext, Color.White.copy(alpha = 0.85f))
                    Text(
                        text = formatFileSize(video.sizeBytes),
                        color = Color.White.copy(alpha = 0.7f),
                        fontSize = 11.sp
                    )
                }
            }
        }
        if (progress > 0.02f) {
            Spacer(modifier = Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)),
                color = NeonCyan,
                trackColor = Color.White.copy(alpha = 0.15f)
            )
        }
    }
}

@Composable
private fun VideoGridCard(
    video: VideoItem,
    isLastPlayed: Boolean,
    progress: Float,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    var thumb by remember(video.id) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(video.id) { thumb = loadVideoThumbnail(context, video) }
    val res = resolutionTag(video)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .neonGlassCard(14)
            .clickable { onClick() }
            .padding(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF1A1033)),
            contentAlignment = Alignment.Center
        ) {
            if (thumb != null) {
                Image(
                    bitmap = thumb!!,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(Icons.Default.Movie, null, tint = NeonMagenta, modifier = Modifier.size(30.dp))
            }
            Text(
                text = res,
                color = if (res == "4K") NeonMagenta else NeonCyan,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopStart).background(Color(0xBB000000)).padding(4.dp, 1.dp)
            )
            Text(
                text = formatDuration(video.durationMs),
                color = Color.White,
                fontSize = 10.sp,
                modifier = Modifier.align(Alignment.BottomEnd).background(Color(0xBB000000)).padding(4.dp, 1.dp)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = video.name,
            color = if (isLastPlayed) NeonCyan else Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        if (progress > 0.02f) {
            Spacer(modifier = Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(3.dp),
                color = NeonCyan,
                trackColor = Color.White.copy(alpha = 0.15f)
            )
        }
    }
}

@Composable
private fun BadgeTag(text: String, color: Color) {
    Text(
        text = text,
        color = color,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .neonGlassPill(color)
            .padding(horizontal = 6.dp, vertical = 1.dp)
    )
}
