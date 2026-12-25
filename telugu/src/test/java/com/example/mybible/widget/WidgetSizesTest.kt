package com.example.mybible.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.compose
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The home screen widget, in the sizes a phone's and a Tab's home screens give it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class WidgetSizesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    // What's to be seen of [view] and all in it. (Not isShown: that's false for what's in no window.)
    private fun all(view: View): List<View> = if (view.visibility != View.VISIBLE) emptyList() else
        listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else emptyList()

    /** The words on it at [width] by [height], each whole and no taller than its place. */
    protected fun words(name: String, width: Int, height: Int): List<String> = runBlocking {
        context.getSharedPreferences(WIDGET_PREFS_NAME, Context.MODE_PRIVATE).edit().putString("last_book", "1 Thessalonians").putInt("last_chapter", 5).commit()
        val density = context.resources.displayMetrics.density
        val drawn = ContinueReadingWidget().compose(context, size = DpSize(width.dp, height.dp))
        val home = FrameLayout(context)
        val widget = drawn.apply(context, home)
        home.addView(widget, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        val w = (width * density).toInt(); val h = (height * density).toInt()
        repeat(2) {
            home.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            home.layout(0, 0, w, h)
        }
        val picture = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        home.draw(Canvas(picture))
        File("build/screens").apply { mkdirs() }.resolve("60-widget-$name.png").outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        all(home).filterIsInstance<TextView>().filter { it.text.isNotEmpty() }.map { text ->
            assertEquals("$name: ${text.text} cut across", 0, text.layout.getEllipsisCount(0))
            assertTrue("$name: ${text.text} cut across", text.layout.getLineWidth(0) <= text.width + 1)
            var place: View = text
            while (place.parent is View && place.parent !== home) {
                place = place.parent as View
                assertTrue("$name: ${text.text} taller than its place", text.layout.height <= place.height)
            }
            text.text.toString()
        }
    }

    protected val pill = listOf("కొనసాగించండి", "1 థెస్సలొనీకయులకు 5")
    protected val buttons = listOf("రంగు వేసినవి", "వెతుకు", "వచన స్క్రోల్")
}

@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class PhoneWidgetTest : WidgetSizesTest() {
    @Test fun onAPhone() {
        assertEquals(pill, words("phone-4x1", 416, 94))
        assertEquals(pill + buttons, words("phone-4x2", 416, 188))
    }
}

@Config(sdk = [35], qualifiers = "w800dp-h1280dp-port-xhdpi")
class TabWidgetTest : WidgetSizesTest() {
    @Test fun onATab() {
        // One row of a Tab's home screen is anything from 90 dp to over 200, by how it's held and its grid.
        for (height in listOf(94, 126, 140, 157, 163)) assertEquals("$height", pill, words("tab-$height", 520, height))
        for (height in listOf(164, 188, 210, 300, 420)) assertEquals("$height", pill + buttons, words("tab-$height", 700, height))
    }
}
