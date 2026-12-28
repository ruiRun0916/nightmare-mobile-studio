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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.abrah.nightmare.prompt.PromptPreset
import com.abrah.nightmare.prompt.PromptPresetStore

/**
 * Interactive prompt preset selector & manager.
 *
 * Supports:
 * - Search, category filtering, favourites filter
 * - Quick replace (tap card), append (`+ 追加`), and multi-select for Batch Matrix
 * - Create / Edit / Delete presets persisted in [PromptPresetStore]
 */
@Composable
fun PromptPresetSheet(
    store: PromptPresetStore,
    onDismiss: () -> Unit,
    onSelectReplace: (PromptPreset) -> Unit,
    onSelectAppend: (PromptPreset) -> Unit,
    onUseForBatch: (List<PromptPreset>) -> Unit,
) {
    var presets by remember { mutableStateOf(store.all()) }
    var query by remember { mutableStateOf("") }
    var pickedCategory by remember { mutableStateOf<String?>(null) }
    var favOnly by remember { mutableStateOf(false) }
    var multiMode by remember { mutableStateOf(false) }
    var pickedIds by remember { mutableStateOf(emptySet<String>()) }
    var editing by remember { mutableStateOf<PromptPreset?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<PromptPreset?>(null) }

    val categories = remember(presets) { store.categories(presets) }
    val shown = remember(presets, query, pickedCategory, favOnly) {
        store.filter(presets, query, pickedCategory, favOnly)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .heightIn(max = 680.dp),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 6.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // Header
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column {
                        Text(
                            "提示词预设库",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "共 ${presets.size} 条 · 点击填入，或开启多选用于批量矩阵",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FilterChip(
                            selected = multiMode,
                            onClick = {
                                multiMode = !multiMode
                                if (!multiMode) pickedIds = emptySet()
                            },
                            label = { Text(if (multiMode) "退出多选" else "多选批量", fontSize = 12.sp) },
                        )
                        IconButton(onClick = { creating = true }) {
                            Icon(Icons.Filled.Add, contentDescription = "新增预设")
                        }
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.Filled.Close, contentDescription = "关闭")
                        }
                    }
                }

                // Search
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("搜索标题、提示词或标签…") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                // Categories + Favourites
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = favOnly,
                        onClick = { favOnly = !favOnly },
                        label = { Text("收藏", fontSize = 12.sp) },
                        leadingIcon = {
                            Icon(
                                Icons.Filled.Star,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp),
                            )
                        },
                    )
                    FilterChip(
                        selected = pickedCategory == null,
                        onClick = { pickedCategory = null },
                        label = { Text("全部", fontSize = 12.sp) },
                    )
                    categories.forEach { cat ->
                        FilterChip(
                            selected = pickedCategory == cat,
                            onClick = { pickedCategory = if (pickedCategory == cat) null else cat },
                            label = { Text(cat, fontSize = 12.sp) },
                        )
                    }
                }

                // Preset list
                if (shown.isEmpty()) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .padding(vertical = 28.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            "没有匹配的提示词预设，点击右上角 + 新增",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(shown, key = { it.id }) { preset ->
                            val isPicked = preset.id in pickedIds
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        if (multiMode) {
                                            pickedIds = if (isPicked) pickedIds - preset.id else pickedIds + preset.id
                                        } else {
                                            onSelectReplace(preset)
                                            onDismiss()
                                        }
                                    },
                                shape = RoundedCornerShape(14.dp),
                                color = if (isPicked) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainer
                                },
                                border = BorderStroke(
                                    width = if (isPicked) 1.5.dp else 1.dp,
                                    color = if (isPicked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                ),
                            ) {
                                Column(
                                    Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        if (multiMode) {
                                            Box(
                                                Modifier
                                                    .size(20.dp)
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(
                                                        if (isPicked) MaterialTheme.colorScheme.primary
                                                        else MaterialTheme.colorScheme.surfaceContainerHighest,
                                                    ),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                if (isPicked) {
                                                    Icon(
                                                        Icons.Filled.Check,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.onPrimary,
                                                        modifier = Modifier.size(14.dp),
                                                    )
                                                }
                                            }
                                            Spacer(Modifier.width(8.dp))
                                        }
                                        Text(
                                            preset.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                        ) {
                                            Text(
                                                preset.category,
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                        IconButton(
                                            onClick = { presets = store.toggleFavourite(preset.id) },
                                            modifier = Modifier.size(30.dp),
                                        ) {
                                            Icon(
                                                Icons.Filled.Star,
                                                contentDescription = "收藏",
                                                tint = if (preset.favourite) Warning else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }

                                    Text(
                                        preset.prompt,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )

                                    Row(
                                        Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            preset.tags.take(3).forEach { tag ->
                                                Text(
                                                    "#$tag",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.studio.accentText,
                                                )
                                            }
                                        }
                                        if (!multiMode) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                TextButton(onClick = {
                                                    onSelectAppend(preset)
                                                    onDismiss()
                                                }) { Text("追加", fontSize = 12.sp) }
                                                IconButton(
                                                    onClick = { editing = preset },
                                                    modifier = Modifier.size(30.dp),
                                                ) {
                                                    Icon(Icons.Filled.Edit, contentDescription = "编辑", modifier = Modifier.size(16.dp))
                                                }
                                                IconButton(
                                                    onClick = { deleting = preset },
                                                    modifier = Modifier.size(30.dp),
                                                ) {
                                                    Icon(Icons.Filled.Delete, contentDescription = "删除", modifier = Modifier.size(16.dp))
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Multi-select confirm bar
                if (multiMode) {
                    val chosen = presets.filter { it.id in pickedIds }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        StudioOutlinedButton(
                            onClick = { pickedIds = shown.map { it.id }.toSet() },
                        ) { Text("全选") }
                        StudioButton(
                            onClick = {
                                onUseForBatch(chosen)
                                onDismiss()
                            },
                            enabled = chosen.isNotEmpty(),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("用于批量生成 (${chosen.size})")
                        }
                    }
                }
            }
        }
    }

    if (creating || editing != null) {
        PromptPresetEditDialog(
            initial = editing,
            onDismiss = {
                creating = false
                editing = null
            },
            onSave = { next ->
                presets = store.upsert(next)
                creating = false
                editing = null
            },
        )
    }

    deleting?.let { target ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("删除提示词预设") },
            text = { Text("确定删除「${target.title}」吗？") },
            confirmButton = {
                StudioButton(onClick = {
                    presets = store.delete(target.id)
                    pickedIds = pickedIds - target.id
                    deleting = null
                }) { Text("删除") }
            },
            dismissButton = {
                StudioOutlinedButton(onClick = { deleting = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun PromptPresetEditDialog(
    initial: PromptPreset?,
    onDismiss: () -> Unit,
    onSave: (PromptPreset) -> Unit,
) {
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var category by remember { mutableStateOf(initial?.category ?: "通用") }
    var prompt by remember { mutableStateOf(initial?.prompt.orEmpty()) }
    var negative by remember { mutableStateOf(initial?.negative.orEmpty()) }
    var tagsText by remember { mutableStateOf(initial?.tags?.joinToString(", ").orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "新增提示词预设" else "编辑提示词预设") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("标题") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it },
                    label = { Text("分类") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = { Text("正向提示词") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = negative,
                    onValueChange = { negative = it },
                    label = { Text("反向提示词（可选）") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = tagsText,
                    onValueChange = { tagsText = it },
                    label = { Text("标签（逗号分隔）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            StudioButton(
                enabled = title.isNotBlank() && prompt.isNotBlank(),
                onClick = {
                    val tags = tagsText.split(',', '，').map { it.trim() }.filter { it.isNotEmpty() }
                    onSave(
                        (initial ?: PromptPreset(title = title.trim(), prompt = prompt.trim())).copy(
                            title = title.trim(),
                            category = category.trim().ifBlank { "通用" },
                            prompt = prompt.trim(),
                            negative = negative.trim(),
                            tags = tags,
                        ),
                    )
                },
            ) { Text("保存") }
        },
        dismissButton = {
            StudioOutlinedButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
