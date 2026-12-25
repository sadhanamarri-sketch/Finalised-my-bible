package com.example.mybible.edition

import android.content.Context
import android.hardware.display.DisplayManager
import android.util.DisplayMetrics
import android.view.Display
import com.example.mybible.BuildConfig

/**
 * Which app this code is built into: My Bible (the `:app` module), or the Telugu-only app (`:telugu`),
 * which is the same screens with the English, Greek, Hebrew, Notes and Studied taken out.
 */
object Edition {
    /** Constant per module, so My Bible's build drops the Telugu app's branches. */
    const val TELUGU_ONLY: Boolean = BuildConfig.TELUGU_ONLY
}

/** Android's own line between phones and Tabs: a screen at least this wide (dp) on its narrow side. */
const val TAB_DP = 600

/**
 * Whether the Telugu app is on a Tab, by the whole of its screen, however much of it another app has now (for
 * how much there is for this one, see Room). My Bible is the same on every screen.
 */
fun isTab(context: Context): Boolean {
    if (!Edition.TELUGU_ONLY) return false
    val screen = DisplayMetrics()
    @Suppress("DEPRECATION")
    context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(screen)
    return minOf(screen.widthPixels, screen.heightPixels) / screen.density >= TAB_DP
}
