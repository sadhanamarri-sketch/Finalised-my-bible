package com.example.mybible.reminders

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.mybible.MainActivity
import com.example.mybible.R
import com.example.mybible.widget.WidgetActionKeys

// NOTE: channel importance is locked in at creation time — Android will not
// let the app raise or lower it later via code, only the user can via system
// Settings. This is a NEW channel id (v2) specifically so it's created fresh
// at IMPORTANCE_HIGH rather than trying to "upgrade" the old
// "bible_reading_reminders" (DEFAULT) channel, which wouldn't work for
// anyone who already has the app installed with the old channel present.
private const val CHANNEL_ID = "bible_reading_reminders_v2"

/** What's off in the phone's settings, when it doesn't show the reminders. */
enum class NotificationsOff {
    /** All of the app's: refused, not asked for yet, or turned off since. */
    ALL,

    /** The reminders alone, which have a switch of their own there. */
    REMINDERS
}

object NotificationHelper {

    /** What keeps the phone from showing the reminders; null when nothing does. */
    fun whatsOff(context: Context): NotificationsOff? {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return NotificationsOff.ALL
        val channel = context.getSystemService(NotificationManager::class.java)?.getNotificationChannel(CHANNEL_ID)
        return if (channel?.importance == NotificationManager.IMPORTANCE_NONE) NotificationsOff.REMINDERS else null
    }

    /** The page of the phone's settings where they're turned on again. */
    fun settingsPage(context: Context): Intent =
        Intent(
            if (whatsOff(context) == NotificationsOff.REMINDERS) Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS
            else Settings.ACTION_APP_NOTIFICATION_SETTINGS
        )
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, CHANNEL_ID)

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Reading reminders",
            NotificationManager.IMPORTANCE_HIGH // heads-up banner + sound, not just a shade entry
        ).apply {
            description = "Gentle nudges throughout the day to open the Bible"
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }

    fun show(context: Context, notificationId: Int, body: String) {
        ensureChannel(context)

        // The Reader where it was left, as the message says, whichever page the app's on.
        val contentIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(WidgetActionKeys.EXTRA_CONTINUE_READING, true)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            contentIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("My Bible")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH) // pre-Oreo fallback; channel importance governs Oreo+
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        // POST_NOTIFICATIONS (Android 13+) should already be granted by the
        // time this fires — MainActivity requests it when the user first
        // enables reminders — but guard here too since this can run from a
        // background AlarmManager receiver with no Activity to ask again.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            manager.notify(notificationId, notification)
        }
    }
}
