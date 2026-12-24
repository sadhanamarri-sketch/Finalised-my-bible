package com.example.mybible.data

import com.example.mybible.model.TagDefinition
import org.junit.Assert.assertEquals
import org.junit.Test

/** A backup's tags merged into the phone's. */
class TagsTest {

    private val here = listOf(TagDefinition("Prayer", "Asking"), TagDefinition("Hope"))

    @Test
    fun aBackupsNewTagsAreAdded() {
        val backup = listOf(TagDefinition(" Faith ", "By hearing", createdAt = 7), TagDefinition("prayer", "Other"))
        val (merged, added) = mergeTags(here, backup, emptyMap(), phoneWins = false)
        assertEquals(here + TagDefinition("Faith", "By hearing", createdAt = 7), merged)
        assertEquals(1, added)
    }

    @Test
    fun oneDeletedOrRenamedHereStaysGone() {
        val (merged, added) = mergeTags(here, listOf(TagDefinition("Prayr")), mapOf(tagTombstoneKey("prayr") to 5L), phoneWins = false)
        assertEquals(here, merged)
        assertEquals(0, added)
    }

    @Test
    fun aDescriptionClearedHereIsntPutBackByABackupGoingUp() {
        val backup = listOf(TagDefinition("Hope", "Not seen"))
        assertEquals(here, mergeTags(here, backup, emptyMap(), phoneWins = true).first)
        assertEquals("Not seen", mergeTags(here, backup, emptyMap(), phoneWins = false).first[1].description)
    }
}
