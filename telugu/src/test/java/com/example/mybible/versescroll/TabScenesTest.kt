package com.example.mybible.versescroll

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile

/** Verse Scroll's photos for a Tab (made by tools/verse_scroll/make_tab_assets.py). */
class TabScenesTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val shared = File("../app/src/main/assets/verse_scroll")
    private val own = File("src/main/assets/verse_scroll")
    private val phone = json.decodeFromString<SceneCatalog>(shared.resolve("scenes.json").readText()).scenes
    private val tab = json.decodeFromString<TabScenes>(own.resolve("tab.json").readText())

    // A lossy WebP's width and height, from its header.
    private fun sizeOf(webp: File): Pair<Int, Int> = RandomAccessFile(webp, "r").use { file ->
        val head = ByteArray(30).also(file::readFully)
        assertEquals("${webp.name} is a WebP", "RIFF" to "WEBPVP8 ", String(head, 0, 4) to String(head, 8, 8))
        fun side(at: Int) = ((head[at].toInt() and 0xFF) or (head[at + 1].toInt() and 0xFF shl 8)) and 0x3FFF
        side(26) to side(28)
    }

    @Test fun everyPhotoHasAWideOne() {
        assertEquals(107, phone.size)
        assertEquals(phone.map { "${it.id}.webp" }.sorted(), own.resolve("wide").list()!!.sorted())
        for (scene in phone) assertEquals(scene.id, 1920 to 1200, sizeOf(own.resolve("wide/${scene.id}.webp")))
    }

    @Test fun andItsDimmingEachWayUp() {
        for (scenes in listOf(tab.wide, tab.upright)) {
            assertEquals(phone.map { it.id }, scenes.map { it.id })
            for (scene in scenes) assertTrue(scene.id, scene.kd in 0f..0.75f && scene.kl in 0f..0.75f)
        }
    }
}
