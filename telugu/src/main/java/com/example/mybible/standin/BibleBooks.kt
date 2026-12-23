@file:Suppress("PackageDirectoryMismatch")

package com.example.mybible.ui.components

import com.mybible.telugu.BOOKS

/** Stands in for My Bible's own list, which the shared picture code reads picture names with. */
val BIBLE_BOOKS: List<String> = BOOKS.map { it.english }
