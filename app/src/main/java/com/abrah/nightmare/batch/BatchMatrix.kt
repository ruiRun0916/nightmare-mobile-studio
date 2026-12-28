package com.abrah.nightmare.batch

import java.util.Random

/**
 * The four Batch Matrix execution modes supported by the Mod build.
 */
enum class BatchMatrixMode(val labelZh: String) {
    SINGLE_IMAGE_SINGLE_PROMPT_REPEAT("单图 × 单提示词 × 多次"),
    MULTI_IMAGE_SINGLE_PROMPT("多图 × 单提示词"),
    SINGLE_IMAGE_MULTI_PROMPT("单图 × 多提示词"),
    MULTI_IMAGE_MULTI_PROMPT("多图 × 多提示词（笛卡尔积）"),
}

/**
 * One concrete, strictly serial job expanded from a [BatchMatrixSpec].
 *
 * [baseImageUri] is explicitly dedicated to the **base image queue** and is
 * never wired into `EXTRA_REFS` (reference image ports).
 */
data class BatchMatrixItem(
    val index: Int,
    val total: Int,
    val baseImageUri: String?,
    val baseImageIndex: Int,
    val prompt: String,
    val promptIndex: Int,
    val repeatIndex: Int,
    val seed: Long,
) {
    val label: String
        get() = buildString {
            if (baseImageUri != null) append("图${baseImageIndex} · ")
            append("词${promptIndex} · #${repeatIndex}")
            if (seed > 0L) append(" · s$seed")
        }
}

/**
 * Configuration for a Batch Matrix run.
 */
data class BatchMatrixSpec(
    val baseImageUris: List<String> = emptyList(),
    val prompts: List<String> = emptyList(),
    val repeatsPerCombo: Int = 1,
    val randomizeSeeds: Boolean = true,
    val fixedSeed: Long = 42L,
    val keepScreenOn: Boolean = true,
) {
    private val effectiveImages: List<String?>
        get() = if (baseImageUris.isEmpty()) listOf(null) else baseImageUris

    private val effectivePrompts: List<String>
        get() = prompts.map { it.trim() }.filter { it.isNotEmpty() }

    val repeats: Int
        get() = repeatsPerCombo.coerceIn(1, MAX_REPEATS)

    val totalRuns: Int
        get() = if (effectivePrompts.isEmpty()) 0 else effectiveImages.size * effectivePrompts.size * repeats

    val isValid: Boolean
        get() = totalRuns in 1..MAX_TOTAL_RUNS

    fun detectMode(): BatchMatrixMode {
        val imgCount = effectiveImages.size
        val promptCount = effectivePrompts.size.coerceAtLeast(1)
        return when {
            imgCount > 1 && promptCount > 1 -> BatchMatrixMode.MULTI_IMAGE_MULTI_PROMPT
            imgCount > 1 -> BatchMatrixMode.MULTI_IMAGE_SINGLE_PROMPT
            promptCount > 1 -> BatchMatrixMode.SINGLE_IMAGE_MULTI_PROMPT
            else -> BatchMatrixMode.SINGLE_IMAGE_SINGLE_PROMPT_REPEAT
        }
    }

    /**
     * Expands the matrix into a strictly ordered serial queue.
     *
     * Ordering: `baseImage` (outer) -> `prompt` (middle) -> `repeat` (inner).
     * Keeping the base image as the outer loop maximizes executor cache reuse
     * (photo load / crop / mask / encode stay cached across prompts and repeats).
     */
    fun expand(rng: Random = Random()): List<BatchMatrixItem> {
        val ps = effectivePrompts
        if (ps.isEmpty()) return emptyList()
        val imgs = effectiveImages
        val r = repeats
        val total = imgs.size * ps.size * r
        if (total <= 0 || total > MAX_TOTAL_RUNS) return emptyList()

        val usedSeeds = HashSet<Long>()
        val out = ArrayList<BatchMatrixItem>(total)
        var idx = 1
        for ((imgIdx, uri) in imgs.withIndex()) {
            for ((pIdx, prompt) in ps.withIndex()) {
                for (rep in 1..r) {
                    val seed = if (randomizeSeeds) {
                        var candidate: Long
                        do {
                            candidate = (rng.nextInt(Int.MAX_VALUE - 1) + 1).toLong()
                        } while (!usedSeeds.add(candidate) && usedSeeds.size < 1_000_000)
                        candidate
                    } else {
                        fixedSeed + (rep - 1)
                    }
                    out += BatchMatrixItem(
                        index = idx++,
                        total = total,
                        baseImageUri = uri,
                        baseImageIndex = imgIdx + 1,
                        prompt = prompt,
                        promptIndex = pIdx + 1,
                        repeatIndex = rep,
                        seed = seed,
                    )
                }
            }
        }
        return out
    }

    companion object {
        const val MAX_REPEATS = 20
        const val MAX_TOTAL_RUNS = 200
    }
}

/**
 * Live observable state of the serial Batch Matrix queue.
 */
data class BatchQueueState(
    val running: Boolean = false,
    val paused: Boolean = false,
    val cancelled: Boolean = false,
    val currentIndex: Int = 0,
    val totalCount: Int = 0,
    val completedCount: Int = 0,
    val currentBaseUri: String? = null,
    val currentPrompt: String = "",
    val currentLabel: String = "",
    val elapsedMs: Long = 0L,
    val averagePerItemMs: Long = 0L,
    val lastError: String? = null,
) {
    val progressFraction: Float
        get() = if (totalCount <= 0) 0f else (completedCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)

    val progressLabel: String
        get() = if (totalCount <= 0) "" else "第 ${currentIndex.coerceAtMost(totalCount)} / $totalCount 张"

    val etaMs: Long?
        get() {
            if (!running || averagePerItemMs <= 0L) return null
            val remaining = (totalCount - completedCount).coerceAtLeast(0)
            return remaining * averagePerItemMs
        }
}

/**
 * Formats milliseconds into compact Chinese/numeric duration text (e.g. `1m 24s` or `18s`).
 */
fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return if (min > 0) "${min}分${sec}秒" else "${sec}秒"
}
