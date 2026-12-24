package com.example.mybible.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import java.util.Calendar

private const val PREFS_NAME = "my_bible_prefs"
private const val KEY_ENABLED = "reminders_enabled"
private const val KEY_FREQUENCY = "reminders_frequency"
private const val KEY_START_MINUTES = "reminders_start_minutes"
private const val KEY_END_MINUTES = "reminders_end_minutes"
private const val KEY_ENABLED_THEMES = "reminders_enabled_themes"
private const val REQUEST_CODE_BASE = 78000

/** How far apart notifications land within the active-hours window —
 *  replaces the old hardcoded "every 3 hours." */
enum class ReminderFrequency(val label: String, val stepHours: Int) {
    GENTLE("Gentle", 4),
    REGULAR("Regular", 3),
    FREQUENT("Frequent", 2)
}

/**
 * Schedules the reading reminders. Originally matched the Capacitor app's
 * hourly `READING_REMINDER_HOURS`/`scheduleReadingReminders` (16/day);
 * reduced to 4 a day, 8am-8pm, to be less intrusive — both the cadence
 * (see [ReminderFrequency]) and the active-hours window are changed in
 * Settings, and the window on the page that offers them (see RemindersFlow).
 *
 * These are normal scheduled notifications, not exact alarms — `setAndAllowWhileIdle`
 * still wakes the device from Doze, but Android is free to batch/delay delivery by
 * up to ~15 minutes. That's a fine trade-off for a reading nudge, and it means the
 * app never needs the special "Alarms & reminders" permission (Android 12+).
 *
 * `AlarmManager` has no built-in "repeat exactly every 24h" — `setRepeating`
 * is inexact and drifts over time. Instead each alarm is one-shot, and
 * [ReminderReceiver] reschedules the same slot's alarm for +24h every time it
 * fires — a standard, drift-free pattern for daily reminders. [BootReceiver]
 * re-arms everything after a device reboot, since these alarms don't survive one.
 */
object ReminderScheduler {

    // The selectable active-hours window (Settings' start/end time pickers),
    // in minutes-since-midnight, at 30-minute steps — 6:00 AM through 9:00
    // PM. MIN_GAP_MINUTES is the "end must be at least 4 hours after start"
    // rule, so even the coarsest frequency (Gentle, every 4h) always fires
    // at least twice in the window.
    const val WINDOW_START_MINUTES = 6 * 60
    const val WINDOW_END_MINUTES = 21 * 60
    const val MINUTE_STEP = 30
    const val MIN_GAP_MINUTES = 4 * 60

    // The window until another's chosen.
    private const val FIRST_START_MINUTES = 8 * 60
    private const val FIRST_END_MINUTES = 20 * 60

    // Used only for cancellation, so that changing the window or frequency
    // can't leave orphaned alarms self-rearming forever for a slot that's no
    // longer part of the current schedule. Covers every half-hour slot the
    // window could ever hold, not just the ones currently scheduled.
    private val ALL_POSSIBLE_SLOTS =
        generateSequence(WINDOW_START_MINUTES) { it + MINUTE_STEP }.takeWhile { it <= WINDOW_END_MINUTES }.toList()

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, false)

    fun getFrequency(context: Context): ReminderFrequency {
        val stored = prefs(context).getString(KEY_FREQUENCY, null)
        return ReminderFrequency.entries.find { it.name == stored }
            // Regular was the first one while the hours still had to be chosen: it stays so for those who chose them.
            ?: if (prefs(context).contains(KEY_START_MINUTES)) ReminderFrequency.REGULAR else ReminderFrequency.GENTLE
    }

    fun setFrequency(context: Context, frequency: ReminderFrequency) {
        prefs(context).edit().putString(KEY_FREQUENCY, frequency.name).apply()
        if (isEnabled(context)) scheduleAll(context)
    }

    /** When the first one of the day comes, in minutes since midnight. */
    fun getStartMinutes(context: Context): Int = prefs(context).getInt(KEY_START_MINUTES, FIRST_START_MINUTES)

    /** When they end, in minutes since midnight: the last one comes then, or less than a step before. */
    fun getEndMinutes(context: Context): Int =
        prefs(context).getInt(KEY_END_MINUTES, maxOf(FIRST_END_MINUTES, getStartMinutes(context) + MIN_GAP_MINUTES))

    /** The end moves along with a start less than [MIN_GAP_MINUTES] before it. */
    fun setStartMinutes(context: Context, startMinutes: Int) =
        setHours(context, startMinutes, maxOf(getEndMinutes(context), startMinutes + MIN_GAP_MINUTES))

    fun setEndMinutes(context: Context, endMinutes: Int) = setHours(context, getStartMinutes(context), endMinutes)

    private fun setHours(context: Context, startMinutes: Int, endMinutes: Int) {
        prefs(context).edit()
            .putInt(KEY_START_MINUTES, startMinutes)
            .putInt(KEY_END_MINUTES, endMinutes)
            // As it's been so far, chosen or not (see getFrequency).
            .putString(KEY_FREQUENCY, getFrequency(context).name)
            .apply()
        if (isEnabled(context)) scheduleAll(context)
    }

    /** The times a start can be chosen from. */
    fun startChoices(): List<Int> = (WINDOW_START_MINUTES..WINDOW_END_MINUTES - MIN_GAP_MINUTES step MINUTE_STEP).toList()

    /** The times an end can be chosen from, when they start at [startMinutes]. */
    fun endChoices(startMinutes: Int): List<Int> =
        (startMinutes + MIN_GAP_MINUTES..WINDOW_END_MINUTES step MINUTE_STEP).toList()

    fun getEnabledThemes(context: Context): Set<ReminderTheme> {
        val stored = prefs(context).getStringSet(KEY_ENABLED_THEMES, null) ?: return ReminderTheme.entries.toSet()
        val resolved = stored.mapNotNull { name -> ReminderTheme.entries.find { it.name == name } }.toSet()
        // Guards against an empty rotation pool (e.g. every theme was
        // unchecked at some point) rather than leaving reminders silently
        // stuck with nothing to say.
        return resolved.ifEmpty { ReminderTheme.entries.toSet() }
    }

    fun setThemeEnabled(context: Context, theme: ReminderTheme, enabled: Boolean) {
        val current = getEnabledThemes(context).toMutableSet()
        if (enabled) current.add(theme) else current.remove(theme)
        // Never persist an empty set — same reasoning as the fallback in
        // getEnabledThemes, applied at write time too so the in-memory
        // state (e.g. MainViewModel's StateFlow) can't briefly show every
        // theme unchecked.
        if (current.isEmpty()) return
        prefs(context).edit().putStringSet(KEY_ENABLED_THEMES, current.map { it.name }.toSet()).apply()
    }

    /** The times of day, in minutes since midnight, they come at with this window and [frequency]. */
    fun slots(startMinutes: Int, endMinutes: Int, frequency: ReminderFrequency): List<Int> =
        (startMinutes..endMinutes step frequency.stepHours * 60).toList()

    /** The times of day they come at as they're set now. */
    fun slotsMinutes(context: Context): List<Int> =
        slots(getStartMinutes(context), getEndMinutes(context), getFrequency(context))

    /** Persists the flag and (re)schedules or cancels the alarms to match. Does NOT request
     *  the POST_NOTIFICATIONS permission — that's the caller's job (needs an Activity). */
    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
        if (enabled) scheduleAll(context) else cancelAll(context)
    }

    fun scheduleAll(context: Context) {
        cancelAll(context) // clears any stale alarms left over from a previous schedule
        slotsMinutes(context).forEach { minutesOfDay -> scheduleForSlot(context, minutesOfDay) }
    }

    fun cancelAll(context: Context) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        ALL_POSSIBLE_SLOTS.forEach { minutesOfDay ->
            alarmManager.cancel(pendingIntentFor(context, minutesOfDay))
        }
    }

    fun scheduleForSlot(context: Context, minutesOfDay: Int) {
        val alarmManager = context.getSystemService(AlarmManager::class.java) ?: return
        val triggerAtMillis = nextOccurrenceMillis(minutesOfDay)
        val pendingIntent = pendingIntentFor(context, minutesOfDay)
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAtMillis, pendingIntent)
    }

    private fun pendingIntentFor(context: Context, minutesOfDay: Int): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).putExtra("minutesOfDay", minutesOfDay)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_BASE + minutesOfDay,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun nextOccurrenceMillis(minutesOfDay: Int): Long {
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, minutesOfDay / 60)
            set(Calendar.MINUTE, minutesOfDay % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= System.currentTimeMillis()) {
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }
        return cal.timeInMillis
    }
}
