package com.example.mybible.edition

import com.example.mybible.BuildConfig

/**
 * Which app this code is built into: My Bible (the `:app` module), or the Telugu-only app (`:telugu`),
 * which is the same screens with the English, Greek, Hebrew, Notes and Studied taken out.
 */
object Edition {
    /** Constant per module, so My Bible's build drops the Telugu app's branches. */
    const val TELUGU_ONLY: Boolean = BuildConfig.TELUGU_ONLY
}
