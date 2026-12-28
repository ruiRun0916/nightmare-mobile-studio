package com.abrah.nightmare.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.abrah.nightmare.batch.BatchMatrixSpec
import com.abrah.nightmare.batch.BatchQueueState
import com.abrah.nightmare.batch.formatDurationMs
import com.abrah.nightmare.canvas.rememberImagePick

/**
 * Full-combination Batch Matrix configuration dialog.
 *
 * Explicitly separates the **Batch Base Image Queue** from **Reference Images**
 * (`EXTRA_REFS`) so picking multiple base images never overwrites reference slots.
 */
@Composable
fun BatchMatrixDialog(
    initialPrompt: String,
    initialPromptsFromPresets: List<String> = emptyList(),
    onOpenPromptPresets: () -> Unit,
    onDismiss: () -> Unit,
    onStart: (BatchMatrixSpec) -> Unit,
) {
    var baseUris by remember { mutableStateOf(emptyList<String>()) }
    var promptText by remember(initialPromptsFromPresets) {
        mutableStateOf(
            when {
                initialPromptsFromPresets.isNotEmpty() -> initialPromptsFromPresets.joinToString("\n")
                initialPrompt.isNotBlank() -> initialPrompt.trim()
                else -> ""
            },
        )
    }
    var repeats by remember { mutableIntStateOf(1) }
    var randomSeed by remember { mutableStateOf(true) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val modPrefs = remember(ctx) {
        ctx.getSharedPreferences("nightmare_mod.prefs", android.content.Context.MODE_PRIVATE)
    }
    var keepScreenOn by remember { mutableStateOf(modPrefs.getBoolean("batch_keep_screen_on", true)) }

    val pickBaseImages = rememberImagePick(
        onPickedMany = { uris -> baseUris = (baseUris + uris).distinct() },
        onPicked = { uri -> if (uri !in baseUris) baseUris = baseUris + uri },
    )

    val prompts = remember(promptText) {
        promptText.lines().map { it.trim() }.filter { it.isNotEmpty() }
    }
    val spec = remember(baseUris, prompts, repeats, randomSeed, keepScreenOn) {
        BatchMatrixSpec(
            baseImageUris = baseUris,
            prompts = prompts,
            repeatsPerCombo = repeats,
            randomizeSeeds = randomSeed,
            keepScreenOn = keepScreenOn,
        )
    }
    val mode = spec.detectMode()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .heightIn(max = 720.dp),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 6.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                Modifier
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Header
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text(
                            "批量生成矩阵",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            mode.labelZh,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.studio.accentText,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "关闭")
                    }
                }

                // 1. Dedicated Base Image Queue (clearly separated from Reference Image!)
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "批量底图队列 (${baseUris.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    "仅用于批量轮换底图，不会占用参考图（Reference Image）槽位",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (baseUris.isNotEmpty()) {
                                TextButton(onClick = { baseUris = emptyList() }) { Text("清空", fontSize = 12.sp) }
                            }
                        }

                        Row(
                            Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            baseUris.forEachIndexed { i, uri ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                ) {
                                    Row(
                                        Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            "底图 ${i + 1}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Medium,
                                        )
                                        IconButton(
                                            onClick = { baseUris = baseUris.filterNot { it == uri } },
                                            modifier = Modifier.size(22.dp),
                                        ) {
                                            Icon(Icons.Filled.Close, contentDescription = "移除", modifier = Modifier.size(14.dp))
                                        }
                                    }
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { pickBaseImages() },
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text("添加底图", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }

                // 2. Multi-Prompt List
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "提示词列表 (${prompts.size} 条，每行一条)",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Medium,
                            )
                            TextButton(onClick = onOpenPromptPresets) {
                                Text("从预设库多选", fontSize = 12.sp)
                            }
                        }
                        OutlinedTextField(
                            value = promptText,
                            onValueChange = { promptText = it },
                            placeholder = { Text("每行输入一条提示词…") },
                            minLines = 3,
                            maxLines = 6,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                        )
                    }
                }

                // 3. Repeats & Stability options
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "每组重复次数",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                        )
                        Row(
                            Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            listOf(1, 2, 3, 5, 8, 10).forEach { n ->
                                FilterChip(
                                    selected = repeats == n,
                                    onClick = { repeats = n },
                                    label = { Text("${n} 次") },
                                )
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("每次随机种子（便于复现单张）", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = randomSeed, onCheckedChange = { randomSeed = it })
                        }
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("批量期间保持亮屏（防息屏杀后台）", style = MaterialTheme.typography.bodyMedium)
                            Switch(checked = keepScreenOn, onCheckedChange = { keepScreenOn = it })
                        }
                        Text(
                            "严格串行执行：每完成 1 张自动清理临时 Bitmap 缓存，适配 12GB RAM 长时运行防 OOM。",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // Summary & Start button
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "共 ${spec.totalRuns} 张",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (spec.isValid) MaterialTheme.studio.accentText else MaterialTheme.colorScheme.error,
                        )
                        Text(
                            "${baseUris.size.coerceAtLeast(1)} 底图 × ${prompts.size} 提示词 × $repeats 次",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    StudioButton(
                        enabled = spec.isValid,
                        onClick = { onStart(spec) },
                    ) {
                        Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("开始队列 (${spec.totalRuns})")
                    }
                }
            }
        }
    }
}

/**
 * Compact live progress card for a running/paused serial Batch Matrix queue.
 */
@Composable
fun BatchQueueStatusCard(
    state: BatchQueueState,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (!state.running && state.completedCount == 0) return
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = when {
                        state.paused -> "已暂停 · ${state.progressLabel}"
                        state.running -> "批量运行中 · ${state.progressLabel}"
                        else -> "批量已完成 · ${state.completedCount} / ${state.totalCount}"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = buildString {
                        append("已用 ${formatDurationMs(state.elapsedMs)}")
                        state.etaMs?.let { append(" · 预计剩余 ${formatDurationMs(it)}") }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            LinearProgressIndicator(
                progress = { state.progressFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
            )
            if (state.currentPrompt.isNotBlank()) {
                Text(
                    state.currentPrompt,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            state.lastError?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (state.running) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (state.paused) {
                        StudioButton(onClick = onResume) { Text("继续") }
                    } else {
                        StudioOutlinedButton(onClick = onPause) { Text("暂停") }
                    }
                    Spacer(Modifier.width(8.dp))
                    StudioTextButton(onClick = onCancel) { Text("取消队列") }
                }
            }
        }
    }
}
