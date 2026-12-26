package com.example.mybible.data

import com.example.mybible.data.local.AppDatabase
import com.example.mybible.data.local.CrossReferenceEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BibleDataInitializerTest {
    /** All the app needs is in it: related verses from the first moment, and those an earlier version downloaded let go. */
    @Test fun everythingFromTheAppItself() = runBlocking {
        val context = RuntimeEnvironment.getApplication()
        val dao = AppDatabase.getInstance(context).bibleDao()
        val repository = BibleRepository(context)
        // Nothing put in place yet.
        assertEquals(0, dao.countAllVerses())
        val links = repository.getCrossReferences("John", 3, 16)
        assertEquals(listOf("Romans 5:8", "1 John 4:9", "John 3:15"), links.take(3).map { "${it.targetBook} ${it.targetChapter}:${it.targetVerse}" })
        assertEquals(20, links.size)
        assertTrue(links.all { it.previewText.isNotBlank() })
        assertEquals((1..36).toSet(), repository.getCrossReferenceVerseNumbers("John", 3))

        dao.insertCrossReferences((1..176).map { CrossReferenceEntity("Psalms", 119, it, "Psalms", 1, 1, 1, votes = 7) })
        val initializer = BibleDataInitializer.getInstance(context, dao)
        initializer.ensureImported()
        assertNull(initializer.progress.value); assertNull(initializer.errorMessage.value)
        assertEquals(31_101, dao.countAllVerses()); assertEquals(0, dao.countCrossReferences())
        assertEquals(links, repository.getCrossReferences("John", 3, 16))
    }
}
