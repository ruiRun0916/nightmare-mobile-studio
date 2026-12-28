package com.abrah.nightmare.ui

import android.Manifest
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.abrah.nightmare.ModelStorage
import com.abrah.nightmare.SharedGalleryItem
import com.abrah.nightmare.SharedGallerySync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Full-screen Masonry / Waterfall gallery backed directly by the shared public
 * `Pictures/Nightmare/` folder (Single Source of Truth).
 *
 * - Requests / guides the user to grant `MANAGE_EXTERNAL_STORAGE` or `READ_MEDIA_IMAGES`
 *   (required on Android 13+/HyperOS to see images saved by the official Nightmare app).
 * - Automatically refreshes on `ON_RESUME`, MediaStore changes, and `FileObserver` events.
 * - Displays every picture at its real aspect ratio using [LazyVerticalStaggeredGrid].
 * - Deleting an image removes both the MediaStore row and the disk file.
 */
@Composable
fun SharedMasonryGallery(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<SharedGalleryItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var hasAccess by remember { mutableStateOf(SharedGallerySync.hasPermission(context)) }
    var hasAllFiles by remember { mutableStateOf(ModelStorage.hasAccess()) }
    var viewingIndex by remember { mutableStateOf<Int?>(null) }
    val thumbCache = remember { mutableStateMapOf<Long, Bitmap>() }

    fun reload() {
        hasAccess = SharedGallerySync.hasPermission(context)
        hasAllFiles = ModelStorage.hasAccess()
        scope.launch {
            loading = true
            val scanned = withContext(Dispatchers.IO) { SharedGallerySync.scan(context) }
            val validIds = scanned.map { it.id }.toSet()
            thumbCache.keys.filter { it !in validIds }.forEach { thumbCache.remove(it) }
            items = scanned
            loading = false
        }
    }

    val mediaPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { reload() }

    fun openAllFilesSettings() {
        runCatching {
            val intent = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}"),
            )
            context.startActivity(intent)
        }.onFailure {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
        }
    }

    LaunchedEffect(Unit) { reload() }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                reload()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        val watcher = SharedGallerySync.watch(context) { reload() }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            watcher.close()
        }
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

        // Prominent permission card when Android hides other apps' images
        if (!hasAccess) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
            ) {
                Column(
                    Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        "需要授权才能看到官方版生成的图片与共享模型",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Text(
                        "Android 13+ 默认屏蔽其他应用写入的图片。请点击下方按钮授权后自动刷新。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StudioButton(onClick = { openAllFilesSettings() }) {
                            Text("授权所有文件访问")
                        }
                        StudioOutlinedButton(onClick = {
                            val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                Manifest.permission.READ_MEDIA_IMAGES
                            } else {
                                Manifest.permission.READ_EXTERNAL_STORAGE
                            }
                            mediaPermLauncher.launch(perm)
                        }) {
                            Text("仅相册读取")
                        }
                    }
                }
            }
        } else if (!hasAllFiles) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Row(
                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        "已开启相册读取；如需同时共享模型目录请授权所有文件访问",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    StudioOutlinedButton(onClick = { openAllFilesSettings() }) {
                        Text("去授权")
                    }
                }
            }
        }

        if (!loading && items.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    "Pictures/Nightmare/ 暂无可见图片。\n\n" +
                        "提示：请确认官方版已将图片「保存到相册」到 Pictures/Nightmare/ 目录；" +
                        "未手动保存的图仅存在于官方版私有目录（Android/data/com.abrah.nightmare），" +
                        "受系统隔离其他应用无法直接读取。",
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
