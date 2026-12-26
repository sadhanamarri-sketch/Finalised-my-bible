package com.example.mybible.versescroll

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Verse Scroll's photos on a Tab held upright (made by tools/verse_scroll/make_tab_assets.py). */
class TabScenesTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val phone = json.decodeFromString<SceneCatalog>(File("../app/src/main/assets/verse_scroll/scenes.json").readText()).scenes
    private val tab = json.decodeFromString<TabScenes>(File("src/main/assets/verse_scroll/tab.json").readText())

    @Test fun everyPhotoHasItsDimmingThere() {
        assertEquals(107, phone.size)
        assertEquals(phone.map { it.id }, tab.upright.map { it.id })
        for (scene in tab.upright) assertTrue(scene.id, scene.kd in 0f..0.75f && scene.kl in 0f..0.75f)
    }
}
