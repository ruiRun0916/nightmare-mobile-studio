package com.abrah.nightmare.batch

import android.content.Context
import android.os.SystemClock
import com.abrah.nightmare.BackendKeepAliveService
import com.abrah.nightmare.RunWakeLock
import kotlinx.coroutines.delay

/**
 * Strictly serial job-queue coordinator for [BatchMatrixSpec].
 *
 * Responsibilities:
 * - Tracks live [BatchQueueState] (progress `第 X / Y 张`, elapsed, ETA, pause/cancel).
 * - Acquires [RunWakeLock] and notifies [BackendKeepAliveService] for long runs
 *   to prevent Doze/HyperOS background kills.
 * - Executes one job at a time and calls [onAfterItem] after each render so the
 *   ViewModel can immediately release temporary Bitmap caches (anti-OOM for 12GB RAM).
 */
class BatchQueueController(
    private val context: Context,
    private val onState: (BatchQueueState) -> Unit,
) {
    @Volatile var paused: Boolean = false
        private set

    @Volatile var cancelled: Boolean = false
        private set

    @Volatile var keepScreenOn: Boolean = false
        private set

    fun pause() {
        paused = true
    }

    fun resume() {
        paused = false
    }

    fun cancel() {
        cancelled = true
        paused = false
    }

    /**
     * Runs [items] strictly serially, invoking [runItem] once per item and
     * [onAfterItem] immediately afterwards to release temporary memory.
     */
    suspend fun execute(
        items: List<BatchMatrixItem>,
        keepScreenOn: Boolean,
        runItem: suspend (BatchMatrixItem) -> String?,
        onAfterItem: () -> Unit,
    ): BatchQueueState {
        paused = false
        cancelled = false
        this.keepScreenOn = keepScreenOn
        val startedMs = SystemClock.elapsedRealtime()
        var completed = 0
        var lastError: String? = null
        val holdTag = "batch_matrix"

        RunWakeLock.begin(context)
        runCatching { BackendKeepAliveService.hold(context, holdTag, "批量队列运行中 (0/${items.size})") }

        var state = BatchQueueState(
            running = true,
            totalCount = items.size,
            currentIndex = 1,
        )
        onState(state)

        try {
            for (item in items) {
                while (paused && !cancelled) {
                    state = state.copy(
                        paused = true,
                        elapsedMs = SystemClock.elapsedRealtime() - startedMs,
                    )
                    onState(state)
                    delay(250L)
                }
                if (cancelled) {
                    state = state.copy(cancelled = true, paused = false)
                    break
                }

                RunWakeLock.moved("batch ${item.index}/${item.total}")
                state = state.copy(
                    paused = false,
                    currentIndex = item.index,
                    currentBaseUri = item.baseImageUri,
                    currentPrompt = item.prompt,
                    currentLabel = item.label,
                    elapsedMs = SystemClock.elapsedRealtime() - startedMs,
                )
                onState(state)

                val err = runItem(item)
                completed++
                val elapsed = SystemClock.elapsedRealtime() - startedMs
                val avg = if (completed > 0) elapsed / completed else 0L

                // Immediately drop temporary bitmaps/caches between jobs to prevent OOM.
                runCatching { onAfterItem() }

                state = state.copy(
                    completedCount = completed,
                    elapsedMs = elapsed,
                    averagePerItemMs = avg,
                    lastError = err,
                )
                onState(state)

                if (err != null) {
                    lastError = err
                    break
                }
            }
        } finally {
            this.keepScreenOn = false
            runCatching { BackendKeepAliveService.release(context, holdTag) }
            RunWakeLock.end()
        }

        val finalState = state.copy(
            running = false,
            paused = false,
            cancelled = cancelled,
            elapsedMs = SystemClock.elapsedRealtime() - startedMs,
            lastError = lastError,
        )
        onState(finalState)
        return finalState
    }
}
