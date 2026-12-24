package com.example.mybible.data

import com.example.mybible.model.TagDefinition
import java.util.Locale

/** The record that a tag was deleted, or given another name, for merging backups. */
fun tagTombstoneKey(name: String) = "tag:${name.lowercase(Locale.US)}"

/**
 * A backup's tags merged into [existing], by name whatever its capitals: one deleted or renamed here ([tombstones])
 * isn't brought back. One here with no description takes the backup's, unless [phoneWins] (see
 * [BibleRepository.importFromBackup]). Returns the merged list and how many tags the backup added.
 */
fun mergeTags(
    existing: List<TagDefinition>,
    incoming: List<TagDefinition>,
    tombstones: Map<String, Long>,
    phoneWins: Boolean
): Pair<List<TagDefinition>, Int> {
    val merged = existing.toMutableList()
    var added = 0
    for (tag in incoming) {
        val name = tag.name.trim()
        if (name.isBlank() || tagTombstoneKey(name) in tombstones) continue
        val idx = merged.indexOfFirst { it.name.equals(name, ignoreCase = true) }
        if (idx < 0) {
            merged += tag.copy(name = name, description = tag.description.trim())
            added++
        } else if (!phoneWins && merged[idx].description.isBlank()) {
            merged[idx] = merged[idx].copy(description = tag.description.trim())
        }
    }
    return merged to added
}
