package com.abrah.nightmare.prompt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
class PromptPresetStoreTest {

    @Test
    fun seedsDefaultsAndSupportsCrud() {
        val dir = createTempDir("preset_test")
        try {
            val store = PromptPresetStore(File(dir, "presets.json"))
            val initial = store.all()
            assertTrue(initial.isNotEmpty())

            val added = PromptPreset(
                id = "custom_1",
                title = "Test Preset",
                prompt = "clean studio shot, 85mm",
                category = "测试",
                tags = listOf("棚拍", "测试"),
            )
            store.upsert(added)
            assertTrue(store.all().any { it.id == "custom_1" })

            store.toggleFavourite("custom_1")
            assertTrue(store.all().first { it.id == "custom_1" }.favourite)

            val filtered = store.filter(store.all(), query = "85mm", category = "测试", favouritesOnly = true)
            assertEquals(1, filtered.size)

            store.delete("custom_1")
            assertFalse(store.all().any { it.id == "custom_1" })
        } finally {
            dir.deleteRecursively()
        }
    }
}
