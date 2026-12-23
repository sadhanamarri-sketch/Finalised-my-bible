package com.example.mybible.audio

import com.example.mybible.edition.Edition
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Reading aloud's settings, kept between visits: the language, and for English and for Telugu each its
 * own speech engine, speed, pitch and voice, and whether it's played from its recording on the phone.
 */
class ReadAloudSettings(context: Context) : ReadAloudPrefs {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override var language by mutableStateOf(if (Edition.TELUGU_ONLY) ReadLanguage.TELUGU else ReadLanguage.from(prefs.getString(KEY_LANGUAGE, null)))
        private set

    // One speed and pitch for both, as kept before they were each language's, starts each one's.
    var englishSpeed by mutableFloatStateOf(kept(KEY_ENGLISH_SPEED, KEY_SPEED, DEFAULT_SPEED).coerceIn(MIN_SPEED, MAX_SPEED))
        private set

    var teluguSpeed by mutableFloatStateOf(kept(KEY_TELUGU_SPEED, KEY_SPEED, DEFAULT_SPEED).coerceIn(MIN_SPEED, MAX_SPEED))
        private set

    // Books read at their own speed, each language's ("Just for Psalms", backlog 64): book to speed.
    var englishBookSpeeds by mutableStateOf(bookSpeeds(KEY_ENGLISH_BOOK_SPEEDS))
        private set

    var teluguBookSpeeds by mutableStateOf(bookSpeeds(KEY_TELUGU_BOOK_SPEEDS))
        private set

    var englishPitch by mutableFloatStateOf(kept(KEY_ENGLISH_PITCH, KEY_PITCH, DEFAULT_PITCH).coerceIn(MIN_PITCH, MAX_PITCH))
        private set

    var teluguPitch by mutableFloatStateOf(kept(KEY_TELUGU_PITCH, KEY_PITCH, DEFAULT_PITCH).coerceIn(MIN_PITCH, MAX_PITCH))
        private set

    // The speech engine for each language (its package): null, the phone's usual one.
    var englishEngine by mutableStateOf(prefs.getString(KEY_ENGLISH_ENGINE, null))
        private set

    var teluguEngine by mutableStateOf(prefs.getString(KEY_TELUGU_ENGINE, null))
        private set

    var englishVoice by mutableStateOf(prefs.getString(KEY_ENGLISH_VOICE, null))
        private set

    var teluguVoice by mutableStateOf(prefs.getString(KEY_TELUGU_VOICE, null))
        private set

    override var continueReading by mutableStateOf(prefs.getBoolean(KEY_CONTINUE, false))
        private set

    // Each language played from its recording on the phone (once there's one), rather than read by the phone's voice.
    var englishRecording by mutableStateOf(prefs.getBoolean(KEY_ENGLISH_RECORDING, false))
        private set

    var teluguRecording by mutableStateOf(prefs.getBoolean(KEY_TELUGU_RECORDING, false))
        private set

    private fun kept(key: String, before: String, default: Float): Float = prefs.getFloat(key, prefs.getFloat(before, default))

    override fun speed(telugu: Boolean): Float = if (telugu) teluguSpeed else englishSpeed

    override fun speed(telugu: Boolean, book: String?): Float =
        book?.let { (if (telugu) teluguBookSpeeds else englishBookSpeeds)[it] } ?: speed(telugu)

    /** Whether [book] is read at its own speed in a language. */
    fun hasBookSpeed(telugu: Boolean, book: String): Boolean = book in (if (telugu) teluguBookSpeeds else englishBookSpeeds)

    /** [book] read at its own speed in a language, starting from the usual one; or ([own] false) at the usual again. */
    fun setBookSpeed(telugu: Boolean, book: String, own: Boolean) {
        val speeds = if (telugu) teluguBookSpeeds else englishBookSpeeds
        saveBookSpeeds(telugu, if (own) speeds + (book to speed(telugu)) else speeds - book)
    }

    /** A Speed slider's value: [book]'s own speed, when it has one, else the usual one. */
    fun updateSpeed(telugu: Boolean, value: Float, book: String?) {
        if (book == null || !hasBookSpeed(telugu, book)) return updateSpeed(telugu, value)
        val speeds = if (telugu) teluguBookSpeeds else englishBookSpeeds
        saveBookSpeeds(telugu, speeds + (book to value.coerceIn(MIN_SPEED, MAX_SPEED)))
    }

    // Kept a line a book: "Psalms=0.9".
    private fun bookSpeeds(key: String): Map<String, Float> =
        prefs.getString(key, null).orEmpty().lines().mapNotNull { line ->
            val at = line.lastIndexOf('=')
            val speed = line.substring(at + 1).toFloatOrNull()?.coerceIn(MIN_SPEED, MAX_SPEED)
            if (at <= 0 || speed == null) null else line.substring(0, at) to speed
        }.toMap()

    private fun saveBookSpeeds(telugu: Boolean, speeds: Map<String, Float>) {
        if (telugu) teluguBookSpeeds = speeds else englishBookSpeeds = speeds
        prefs.edit().putString(
            if (telugu) KEY_TELUGU_BOOK_SPEEDS else KEY_ENGLISH_BOOK_SPEEDS,
            speeds.entries.joinToString("\n") { "${it.key}=${it.value}" }
        ).apply()
    }

    override fun pitch(telugu: Boolean): Float = if (telugu) teluguPitch else englishPitch

    override fun voice(telugu: Boolean): String? = if (telugu) teluguVoice else englishVoice

    override fun engine(telugu: Boolean): String? = if (telugu) teluguEngine else englishEngine

    override fun recording(telugu: Boolean): Boolean = if (telugu) teluguRecording else englishRecording

    fun updateLanguage(value: ReadLanguage) {
        language = value
        prefs.edit().putString(KEY_LANGUAGE, value.name).apply()
    }

    fun updateSpeed(telugu: Boolean, value: Float) {
        val speed = value.coerceIn(MIN_SPEED, MAX_SPEED)
        if (telugu) teluguSpeed = speed else englishSpeed = speed
        prefs.edit().putFloat(if (telugu) KEY_TELUGU_SPEED else KEY_ENGLISH_SPEED, speed).apply()
    }

    fun updatePitch(telugu: Boolean, value: Float) {
        val pitch = value.coerceIn(MIN_PITCH, MAX_PITCH)
        if (telugu) teluguPitch = pitch else englishPitch = pitch
        prefs.edit().putFloat(if (telugu) KEY_TELUGU_PITCH else KEY_ENGLISH_PITCH, pitch).apply()
    }

    /**
     * The speech engine a language is read with ([engine] its package, null the phone's usual one). A
     * voice chosen before was the other engine's, so it goes.
     */
    fun updateEngine(telugu: Boolean, engine: String?) {
        if (engine == engine(telugu)) return
        if (telugu) teluguEngine = engine else englishEngine = engine
        prefs.edit().putString(if (telugu) KEY_TELUGU_ENGINE else KEY_ENGLISH_ENGINE, engine).apply()
        updateVoice(telugu, null)
    }

    /** [name] null: the deepest of the phone's voices for the language (see VoiceDepths), or its usual one. */
    fun updateVoice(telugu: Boolean, name: String?) {
        if (telugu) teluguVoice = name else englishVoice = name
        prefs.edit().putString(if (telugu) KEY_TELUGU_VOICE else KEY_ENGLISH_VOICE, name).apply()
    }

    fun updateRecording(telugu: Boolean, on: Boolean) {
        if (telugu) teluguRecording = on else englishRecording = on
        prefs.edit().putBoolean(if (telugu) KEY_TELUGU_RECORDING else KEY_ENGLISH_RECORDING, on).apply()
    }

    fun updateContinueReading(on: Boolean) {
        continueReading = on
        prefs.edit().putBoolean(KEY_CONTINUE, on).apply()
    }

    /** Where a reading in the Reader stops: at its chapter's end (as it started), its book's, or never. */
    var readUntil by mutableStateOf(ReadUntil.from(prefs.getString(KEY_READ_UNTIL, null)))
        private set

    fun updateReadUntil(value: ReadUntil) {
        readUntil = value
        prefs.edit().putString(KEY_READ_UNTIL, value.name).apply()
    }

    override var pauseBetweenCards by mutableIntStateOf(prefs.getInt(KEY_PAUSE, DEFAULT_PAUSE).takeIf { it in PAUSE_CHOICES } ?: DEFAULT_PAUSE)
        private set

    fun updatePauseBetweenCards(seconds: Int) {
        pauseBetweenCards = seconds
        prefs.edit().putInt(KEY_PAUSE, seconds).apply()
    }

    /** The Reader's one-line hint over its reading bar ("Tap a verse to hear it"), shown once. */
    var tapHintShown by mutableStateOf(prefs.getBoolean(KEY_TAP_HINT, false))
        private set

    fun markTapHintShown() {
        tapHintShown = true
        prefs.edit().putBoolean(KEY_TAP_HINT, true).apply()
    }

    companion object {
        const val PREFS_NAME = "read_aloud"

        // Speed and pitch: 1 is the voice's own; the sliders go in steps of 0.05.
        const val DEFAULT_SPEED = 1f
        const val MIN_SPEED = 0.5f
        const val MAX_SPEED = 3f
        // Lower than the voice's own: the phone's usual voices tend to sound shrill reading at length.
        const val DEFAULT_PITCH = 0.85f
        const val MIN_PITCH = 0.5f
        const val MAX_PITCH = 1.5f

        // A sleep timer's choices, in minutes.
        val SLEEP_CHOICES = listOf(15, 30, 45, 60, 90)

        // Verse Scroll's pause between cards, in seconds: Off (0) and these.
        val PAUSE_CHOICES = listOf(0, 2, 3, 5, 10)
        const val DEFAULT_PAUSE = 3

        private const val KEY_LANGUAGE = "language"
        private const val KEY_ENGLISH_SPEED = "english_speed"
        private const val KEY_TELUGU_SPEED = "telugu_speed"
        private const val KEY_ENGLISH_BOOK_SPEEDS = "english_book_speeds"
        private const val KEY_TELUGU_BOOK_SPEEDS = "telugu_book_speeds"
        private const val KEY_ENGLISH_PITCH = "english_pitch"
        private const val KEY_TELUGU_PITCH = "telugu_pitch"
        // Kept before each language had its own.
        private const val KEY_SPEED = "speed"
        private const val KEY_PITCH = "pitch"
        private const val KEY_ENGLISH_VOICE = "english_voice"
        private const val KEY_TELUGU_VOICE = "telugu_voice"
        private const val KEY_CONTINUE = "continue_reading"
        private const val KEY_ENGLISH_ENGINE = "english_engine"
        private const val KEY_TELUGU_ENGINE = "telugu_engine"
        private const val KEY_ENGLISH_RECORDING = "english_recording"
        private const val KEY_TELUGU_RECORDING = "telugu_recording"
        private const val KEY_TAP_HINT = "tap_hint_shown"
        private const val KEY_PAUSE = "pause_between_cards"
        private const val KEY_READ_UNTIL = "read_until"
    }
}
