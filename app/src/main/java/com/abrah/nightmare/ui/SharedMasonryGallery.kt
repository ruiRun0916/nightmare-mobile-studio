package com.abrah.nightmare.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.abrah.nightmare.SharedGalleryItem
import com.abrah.nightmare.SharedGallerySync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Full-screen Masonry / Waterfall gallery backed directly by the shared public
 * `Pictures/Nightmare/` MediaStore directory (Single Source of Truth).
 *
 * - Automatically reflects images added or deleted by the official Nightmare app
 *   via [SharedGallerySync.watch] (`ContentObserver` + `FileObserver`).
 * - Displays every picture at its real aspect ratio using [LazyVerticalStaggeredGrid].
 * - Deleting an image removes both the MediaStore row and the disk file.
 */
@Composable
fun SharedMasonryGallery(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<SharedGalleryItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var viewingIndex by remember { mutableStateOf<Int?>(null) }
    val thumbCache = remember { mutableStateMapOf<Long, Bitmap>() }

    fun reload() {
        scope.launch {
            loading = true
            val scanned = withContext(Dispatchers.IO) { SharedGallerySync.scan(context) }
            val validIds = scanned.map { it.id }.toSet()
            // Evict thumbnails for externally deleted files immediately.
            thumbCache.keys.filter { it !in validIds }.forEach { thumbCache.remove(it) }
            items = scanned
            loading = false
        }
    }

    LaunchedEffect(Unit) { reload() }

    DisposableEffect(context) {
        val watcher = SharedGallerySync.watch(context) { reload() }
        onDispose { watcher.close() }
    }

    Column(modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "共享瀑布流图库",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    "数据源：${SharedGallerySync.RELATIVE_PREFIX}/ · 共 ${items.size} 张（与官方版实时同步）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = { reload() }) {
                Icon(Icons.Filled.Refresh, contentDescription = "刷新图库")
            }
        }

        if (!loading && items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    "Pictures/Nightmare/ 暂无图片\n官方版或修改版保存到相册的图片会自动出现在这里",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Adaptive(148.dp),
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalItemSpacing = 8.dp,
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(items, key = { _, it -> it.id }) { index, item ->
                    val bmp = thumbCache[item.id]
                    LaunchedEffect(item.id) {
                        if (bmp == null) {
                            val decoded = withContext(Dispatchers.IO) {
                                SharedGallerySync.decodeThumbnail(context, item, maxEdge = 512)
                            }
                            if (decoded != null) thumbCache[item.id] = decoded
                        }
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(item.aspectRatio)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable { viewingIndex = index },
                    ) {
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = item.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }
    }

    viewingIndex?.let { startIdx ->
        if (items.isNotEmpty()) {
            SharedGalleryViewerDialog(
                items = items,
                startIndex = startIdx.coerceIn(0, items.lastIndex),
                onDismiss = { viewingIndex = null },
                onDelete = { item ->
                    scope.launch {
                        withContext(Dispatchers.IO) { SharedGallerySync.delete(context, item) }
                        thumbCache.remove(item.id)
                        reload()
                    }
                },
            )
        }
    }
}

@Composable
private fun SharedGalleryViewerDialog(
    items: List<SharedGalleryItem>,
    startIndex: Int,
    onDismiss: () -> Unit,
    onDelete: (SharedGalleryItem) -> Unit,
) {
    val context = LocalContext.current
    val pagerState = rememberPagerState(initialPage = startIndex) { items.size }
    var confirmDelete by remember { mutableStateOf<SharedGalleryItem?>(null) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                val item = items[page]
                var bmp by remember(item.id) { mutableStateOf<Bitmap?>(null) }
                LaunchedEffect(item.id) {
                    bmp = withContext(Dispatchers.IO) {
                        SharedGallerySync.decodeThumbnail(context, item, maxEdge = 1920)
                    }
                }
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    bmp?.let {
                        Image(
                            bitmap = it.asImageBitmap(),
                            contentDescription = item.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }

            // Top bar
            val current = items.getOrNull(pagerState.currentPage)
            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .align(Alignment.TopCenter),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Filled.Close, contentDescription = "关闭", tint = Color.White)
                }
                current?.let {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.Black.copy(alpha = 0.55f),
                    ) {
                        Text(
                            "${pagerState.currentPage + 1}/${items.size} · ${it.width}×${it.height}",
                            color = Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
                IconButton(onClick = { confirmDelete = current }) {
                    Icon(Icons.Filled.Delete, contentDescription = "删除", tint = Color.White)
                }
            }

            // Bottom filename strip
            current?.let {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .align(Alignment.BottomCenter),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        it.name,
                        color = Color.White,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        "${it.sizeBytes / 1024} KB",
                        color = Color.White.copy(alpha = 0.75f),
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
        }
    }

    confirmDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("删除图片") },
            text = { Text("将同步从相册和磁盘删除「${target.name}」，不可恢复。") },
            confirmButton = {
                StudioButton(onClick = {
                    onDelete(target)
                    confirmDelete = null
                    if (items.size <= 1) onDismiss()
                }) { Text("删除") }
            },
            dismissButton = {
                StudioOutlinedButton(onClick = { confirmDelete = null }) { Text("取消") }
            },
        )
    }
}
