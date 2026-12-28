package com.abrah.nightmare.prompt

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * A reusable prompt preset stored locally as JSON.
 */
data class PromptPreset(
    val id: String = "p_" + UUID.randomUUID().toString().take(8),
    val title: String,
    val prompt: String,
    val negative: String = "",
    val category: String = "通用",
    val tags: List<String> = emptyList(),
    val favourite: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis(),
)

/**
 * JSON-backed local prompt preset library.
 *
 * Uses atomic temp-file write + rename so a sudden process kill cannot corrupt
 * the user's saved prompts. Requires zero extra database dependencies (no Room/KSP).
 */
class PromptPresetStore(private val file: File) {

    @Synchronized
    fun all(): List<PromptPreset> {
        if (!file.isFile) {
            val defaults = defaultPresets()
            save(defaults)
            return defaults
        }
        return runCatching {
            val arr = JSONArray(file.readText())
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val title = obj.optString("title").trim()
                val prompt = obj.optString("prompt").trim()
                if (title.isEmpty() || prompt.isEmpty()) return@mapNotNull null
                val tagsArr = obj.optJSONArray("tags")
                val tags = if (tagsArr != null) {
                    (0 until tagsArr.length()).mapNotNull { t ->
                        tagsArr.optString(t).trim().takeIf { it.isNotEmpty() }
                    }
                } else emptyList()
                PromptPreset(
                    id = obj.optString("id").ifBlank { "p_${i}_${title.hashCode()}" },
                    title = title,
                    prompt = prompt,
                    negative = obj.optString("negative"),
                    category = obj.optString("category").ifBlank { "通用" },
                    tags = tags,
                    favourite = obj.optBoolean("favourite", false),
                    updatedAtMs = obj.optLong("updatedAtMs", 0L),
                )
            }.sortedWith(compareByDescending<PromptPreset> { it.favourite }.thenByDescending { it.updatedAtMs })
        }.getOrElse { emptyList() }
    }

    @Synchronized
    fun upsert(preset: PromptPreset): List<PromptPreset> {
        val current = all().toMutableList()
        val updated = preset.copy(updatedAtMs = System.currentTimeMillis())
        val idx = current.indexOfFirst { it.id == preset.id }
        if (idx >= 0) current[idx] = updated else current.add(0, updated)
        save(current)
        return all()
    }

    @Synchronized
    fun delete(id: String): List<PromptPreset> {
        val next = all().filterNot { it.id == id }
        save(next)
        return next
    }

    @Synchronized
    fun toggleFavourite(id: String): List<PromptPreset> {
        val next = all().map {
            if (it.id == id) it.copy(favourite = !it.favourite, updatedAtMs = System.currentTimeMillis()) else it
        }
        save(next)
        return all()
    }

    fun categories(list: List<PromptPreset> = all()): List<String> =
        list.map { it.category }.distinct().sorted()

    fun filter(
        list: List<PromptPreset>,
        query: String,
        category: String?,
        favouritesOnly: Boolean,
    ): List<PromptPreset> {
        val q = query.trim().lowercase()
        return list.filter { p ->
            if (favouritesOnly && !p.favourite) return@filter false
            if (category != null && p.category != category) return@filter false
            if (q.isNotEmpty()) {
                val haystack = (p.title + " " + p.prompt + " " + p.category + " " + p.tags.joinToString(" ")).lowercase()
                if (q !in haystack) return@filter false
            }
            true
        }
    }

    fun exportJson(list: List<PromptPreset> = all()): String {
        val arr = JSONArray()
        for (p in list) {
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("title", p.title)
                    .put("prompt", p.prompt)
                    .put("negative", p.negative)
                    .put("category", p.category)
                    .put("tags", JSONArray(p.tags))
                    .put("favourite", p.favourite)
                    .put("updatedAtMs", p.updatedAtMs),
            )
        }
        return arr.toString(2)
    }

    @Synchronized
    private fun save(list: List<PromptPreset>) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(exportJson(list))
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
    }

    companion object {
        fun defaultFile(filesDir: File): File = File(filesDir, "prompt_presets.json")

        fun defaultPresets(): List<PromptPreset> = listOf(
            PromptPreset(
                id = "preset_portrait_natural",
                title = "自然光人像精修",
                prompt = "editorial portrait photography, natural window light, soft skin texture, shallow depth of field, 85mm lens, sharp focus on eyes, high detail, photorealistic",
                negative = "blurry, low quality, deformed hands, extra fingers, watermark, text, oversaturated",
                category = "人像",
                tags = listOf("写实", "85mm", "自然光"),
                favourite = true,
            ),
            PromptPreset(
                id = "preset_studio_lighting",
                title = "棚拍高级光影",
                prompt = "high fashion studio portrait, rim lighting, softbox key light, clean dark backdrop, subtle film grain, magazine cover quality, ultra sharp",
                negative = "harsh flash, flat lighting, bad anatomy, plastic skin, jpeg artifacts",
                category = "人像",
                tags = listOf("棚拍", "轮廓光"),
                favourite = true,
            ),
            PromptPreset(
                id = "preset_anime_clean",
                title = "清透日系插画",
                prompt = "masterpiece, best quality, clean anime illustration, soft cel shading, translucent lighting, expressive eyes, delicate hair strands, vibrant pastel palette",
                negative = "lowres, bad hands, worst quality, mutated, blurry, watermark",
                category = "二次元",
                tags = listOf("日系", "插画", "通透"),
                favourite = false,
            ),
            PromptPreset(
                id = "preset_cyberpunk_night",
                title = "赛博霓虹夜景",
                prompt = "cyberpunk night city street, rain-slicked reflections, neon cyan and magenta signs, volumetric fog, cinematic framing, ultra detailed",
                negative = "washed out, blurry, low contrast, watermark",
                category = "风格",
                tags = listOf("赛博朋克", "夜景", "霓虹"),
                favourite = false,
            ),
            PromptPreset(
                id = "preset_product_minimal",
                title = "极简产品摄影",
                prompt = "minimalist commercial product photography, matte stone podium, soft diffused shadow, crisp reflections, neutral warm gray background, 4k studio shot",
                negative = "cluttered, messy background, distorted logo, low resolution",
                category = "商业",
                tags = listOf("产品", "极简", "静物"),
                favourite = false,
            ),
        )
    }
}
