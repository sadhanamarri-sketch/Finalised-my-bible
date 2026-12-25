package com.example.mybible.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.mybible.edition.Text
import com.example.mybible.edition.evenlyBold
import com.example.mybible.edition.tr
import com.example.mybible.ui.theme.WorkSansFontFamily
import kotlin.math.roundToInt

// The spaces across the page, in dp: its edges, between a testament's columns, and between the testaments.
private class Gaps(val edge: Float, val columns: Float, val testaments: Float)

// The roomiest that there's room for.
private val GAPS = listOf(Gaps(28f, 20f, 40f), Gaps(20f, 14f, 28f), Gaps(14f, 8f, 18f))

// How many columns the Old Testament's books go in, and the New's: the first that needs no scrolling, or else
// the one that needs the least.
private val COLUMNS = listOf(2 to 2, 3 to 2, 2 to 1, 1 to 1)

// A row's height, in dp: no lower than a finger needs.
private const val LOWEST_ROW = 44f
private const val HIGHEST_ROW = 56f

/** Where the books go: how wide each testament's columns are (dp), the spaces between, and a row's height. */
internal class BooksPlan private constructor(
    val old: List<Float>,
    val new: List<Float>,
    private val gaps: Gaps,
    val rows: Int,
    val rowHeight: Float
) {
    val edge get() = gaps.edge
    val betweenColumns get() = gaps.columns
    val betweenTestaments get() = gaps.testaments

    companion object {
        /**
         * For a page with [width] by [height] dp for the rows, a book's row needing at least [need] across
         * for its name and number, and [lowest] down. Null when they don't fit even one column a testament.
         */
        fun of(old: List<String>, new: List<String>, width: Float, height: Float, lowest: Float, need: (String) -> Float): BooksPlan? {
            val plans = COLUMNS.mapNotNull { (ofOld, ofNew) ->
                val columns = inColumns(old, ofOld) + inColumns(new, ofNew)
                val needs = columns.map { column -> column.maxOf(need) }
                val rows = columns.maxOf { it.size }
                GAPS.firstNotNullOfOrNull { gaps ->
                    shareOut(width - gaps.edge * 2 - gaps.testaments - gaps.columns * (columns.size - 2), needs)?.let { widths ->
                        BooksPlan(
                            widths.take(ofOld), widths.drop(ofOld), gaps, rows,
                            (height / rows).coerceAtMost(HIGHEST_ROW).coerceAtLeast(maxOf(LOWEST_ROW, lowest))
                        )
                    }
                }
            }
            return plans.firstOrNull { it.rows * it.rowHeight <= height } ?: plans.minByOrNull { it.rows }
        }

        /** [books] down [columns] columns, the last perhaps shorter. */
        fun inColumns(books: List<String>, columns: Int): List<List<String>> = books.chunked((books.size + columns - 1) / columns)

        /** [width] shared out evenly, but to one that [needs] more than its share, what it needs. Null when it's too little. */
        fun shareOut(width: Float, needs: List<Float>): List<Float>? {
            if (needs.sum() > width) return null
            var share = width / needs.size
            repeat(needs.size) {
                val (more, less) = needs.partition { it > share }
                if (less.isNotEmpty()) share = (width - more.sum()) / less.size
            }
            return needs.map { maxOf(it, share) }
        }
    }
}

// A row's own spaces: at its ends, and at least so much between a book's name and its number of chapters.
private const val ROW_END = 6f
private const val NAME_TO_NUMBER = 10f

/**
 * Every book in sight at once, on a Tab: the Old Testament's down two or three columns, and the New's beside
 * them, no name cut. On a small one they scroll, the book being read in view. [asList] when they can't go side
 * by side at all, the phone's letters set as large as they go.
 */
@Composable
internal fun AllBooks(currentBook: String, goldColor: Color, onBookSelected: (String) -> Unit, asList: @Composable () -> Unit) {
    val old = remember { BIBLE_BOOKS.subList(0, BIBLE_BOOKS.indexOf("Matthew")) }
    val new = remember { BIBLE_BOOKS.subList(old.size, BIBLE_BOOKS.size) }
    val density = LocalDensity.current
    val textStyle = LocalTextStyle.current
    val measurer = rememberTextMeasurer(cacheSize = 0)
    // How wide each book's name and number are as they're drawn (dp), and how high a line of them is.
    val (needs, lineHeight) = remember(currentBook, density, textStyle) {
        var line = 0
        fun width(text: String, size: Float, weight: FontWeight): Int {
            val style = evenlyBold(textStyle.merge(TextStyle(fontSize = size.sp, fontWeight = weight, fontFamily = WorkSansFontFamily)))
            return measurer.measure(tr(text), style, maxLines = 1).size.also { line = maxOf(line, it.height) }.width
        }
        val wide = BIBLE_BOOKS.associateWith { book ->
            val name = width(book, 17f, if (book == currentBook) FontWeight.SemiBold else FontWeight.Normal)
            val chapters = width("${BOOK_CHAPTER_COUNTS[book] ?: 1}", 13.5f, FontWeight.Normal)
            // A little over, for what's lost rounding to the screen's dots.
            with(density) { (name + chapters).toDp().value } + NAME_TO_NUMBER + ROW_END * 2 + 2f
        }
        wide to with(density) { line.toDp().value }
    }
    val bottom = 12.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The testaments' names over their columns.
        val heading = 24f + lineHeight
        val plan = remember(needs, maxWidth, maxHeight, bottom) {
            BooksPlan.of(old, new, maxWidth.value, maxHeight.value - heading - bottom.value, lineHeight + 6f) { needs.getValue(it) }
        } ?: return@BoxWithConstraints asList()

        // Scrolling, the book being read is in the middle.
        val here = listOf(old to plan.old, new to plan.new)
            .maxOf { (books, columns) -> BooksPlan.inColumns(books, columns.size).maxOf { it.indexOf(currentBook) } }
        val scroll = remember(plan) {
            ScrollState(with(density) { (heading + plan.rowHeight * (here + 0.5f) - maxHeight.value / 2).dp.toPx().roundToInt().coerceAtLeast(0) })
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(plan.betweenTestaments.dp),
            modifier = Modifier.fillMaxSize().verticalScroll(scroll).padding(start = plan.edge.dp, end = plan.edge.dp, bottom = bottom)
        ) {
            listOf(Triple("Old Testament", old, plan.old), Triple("New Testament", new, plan.new)).forEach { (title, books, widths) ->
                Column {
                    BookListGroupBanner(title, goldColor, 12.5.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(plan.betweenColumns.dp)) {
                        BooksPlan.inColumns(books, widths.size).forEachIndexed { at, column ->
                            Column(Modifier.width(widths[at].dp)) {
                                column.forEach { book ->
                                    BookCell(book, isCurrent = book == currentBook, Modifier.height(plan.rowHeight.dp)) { onBookSelected(book) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BookCell(book: String, isCurrent: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(if (isCurrent) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = ROW_END.dp)
            .testTag(if (isCurrent) "book_row_current" else "book_row_$book"),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = book,
            fontSize = 17.sp,
            fontFamily = WorkSansFontFamily,
            letterSpacing = 0.sp,
            maxLines = 1,
            fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Normal,
            color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground
        )
        Text(
            text = "${BOOK_CHAPTER_COUNTS[book] ?: 1}",
            fontSize = 13.5.sp,
            fontFamily = WorkSansFontFamily,
            letterSpacing = 0.sp,
            maxLines = 1,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
