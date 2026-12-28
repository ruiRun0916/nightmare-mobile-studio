package com.abrah.nightmare.batch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

class BatchMatrixTest {

    @Test
    fun mode1_singleImageSinglePromptRepeat() {
        val spec = BatchMatrixSpec(
            baseImageUris = listOf("content://img/1"),
            prompts = listOf("a cat"),
            repeatsPerCombo = 3,
        )
        assertEquals(BatchMatrixMode.SINGLE_IMAGE_SINGLE_PROMPT_REPEAT, spec.detectMode())
        assertEquals(3, spec.totalRuns)
        val items = spec.expand(Random(123))
        assertEquals(3, items.size)
        assertTrue(items.all { it.baseImageUri == "content://img/1" && it.prompt == "a cat" })
        // Seeds must be distinct across repeats
        assertEquals(3, items.map { it.seed }.toSet().size)
    }

    @Test
    fun mode2_multiImageSinglePromptRepeat() {
        val spec = BatchMatrixSpec(
            baseImageUris = listOf("content://img/1", "content://img/2", "content://img/3", "content://img/4", "content://img/5"),
            prompts = listOf("studio portrait"),
            repeatsPerCombo = 3,
        )
        assertEquals(BatchMatrixMode.MULTI_IMAGE_SINGLE_PROMPT, spec.detectMode())
        assertEquals(15, spec.totalRuns)
        val items = spec.expand(Random(7))
        assertEquals(15, items.size)
        // Outer loop is base image
        assertEquals("content://img/1", items[0].baseImageUri)
        assertEquals("content://img/1", items[2].baseImageUri)
        assertEquals("content://img/2", items[3].baseImageUri)
    }

    @Test
    fun mode3_singleImageMultiPrompt() {
        val spec = BatchMatrixSpec(
            baseImageUris = listOf("content://img/1"),
            prompts = listOf("p1", "p2", "p3"),
            repeatsPerCombo = 2,
        )
        assertEquals(BatchMatrixMode.SINGLE_IMAGE_MULTI_PROMPT, spec.detectMode())
        assertEquals(6, spec.totalRuns)
        assertEquals(6, spec.expand(Random(9)).size)
    }

    @Test
    fun mode4_cartesianProductMultiImageMultiPrompt() {
        val spec = BatchMatrixSpec(
            baseImageUris = listOf("content://img/a", "content://img/b"),
            prompts = listOf("style A", "style B", "style C"),
            repeatsPerCombo = 2,
        )
        assertEquals(BatchMatrixMode.MULTI_IMAGE_MULTI_PROMPT, spec.detectMode())
        assertEquals(12, spec.totalRuns)
        val items = spec.expand(Random(42))
        assertEquals(12, items.size)
        assertEquals(1, items.first().index)
        assertEquals(12, items.last().index)
    }

    @Test
    fun emptyPromptsRejected() {
        val spec = BatchMatrixSpec(baseImageUris = listOf("content://img/1"), prompts = listOf("  ", ""))
        assertFalse(spec.isValid)
        assertEquals(0, spec.totalRuns)
        assertTrue(spec.expand().isEmpty())
    }
}
