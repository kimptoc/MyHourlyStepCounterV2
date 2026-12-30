package com.example.myhourlystepcounterv2.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.text.format.DateUtils
import androidx.core.app.NotificationCompat
import com.example.myhourlystepcounterv2.MainActivity
import com.example.myhourlystepcounterv2.R
import com.example.myhourlystepcounterv2.StepTrackerConfig

object NotificationHelper {
    private const val CHANNEL_ID = "step_reminder_channel"
    private const val URGENT_CHANNEL_ID = "step_reminder_urgent_channel_v2"
    private const val LEGACY_URGENT_CHANNEL_ID = "step_reminder_urgent_channel"
    private const val NOTIFICATION_ID = 100
    private const val URGENT_NOTIFICATION_ID = 102
    private const val ACHIEVEMENT_NOTIFICATION_ID = 101
    internal const val TRACKING_STOPPED_CHANNEL_ID = "tracking_stopped_channel"
    internal const val TRACKING_STOPPED_NOTIFICATION_ID = 103

    fun sendStepReminderNotification(context: Context, currentSteps: Int, goal: Int = StepTrackerConfig.STEP_REMINDER_THRESHOLD) {
        createReminderNotificationChannel(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(context.getString(R.string.reminder_notification_title))
            .setContentText(
                context.getString(
                    R.string.reminder_notification_text,
                    currentSteps,
                    goal
                )
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setVibrate(StepTrackerConfig.FIRST_REMINDER_VIBRATION_PATTERN)
            .build()

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(NOTIFICATION_ID, notification)
    }

    fun sendSecondStepReminderNotification(
        context: Context,
        currentSteps: Int,
        goal: Int = StepTrackerConfig.STEP_REMINDER_THRESHOLD,
        minutesBefore: Int = StepTrackerConfig.SECOND_REMINDER_MINUTES_BEFORE_DEFAULT
    ) {
        createUrgentReminderNotificationChannel(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            2, // Different request code
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(context, URGENT_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(context.getString(R.string.second_reminder_notification_title, minutesBefore))
            .setContentText(
                context.getString(
                    R.string.second_reminder_notification_text,
                    currentSteps,
                    goal,
                    minutesBefore
                )
            )
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(
                    context.getString(
                        R.string.second_reminder_notification_text,
                        currentSteps,
                        goal,
                        minutesBefore
                    )
                )
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setVibrate(StepTrackerConfig.URGENT_REMINDER_VIBRATION_PATTERN)
            .setSound(null) // No sound, vibration only
            .build()

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        // Use a dedicated ID so the second reminder posts as a fresh alert (more noticeable on Samsung)
        notificationManager.notify(URGENT_NOTIFICATION_ID, notification)
    }

    fun sendStepAchievementNotification(context: Context, currentSteps: Int) {
        createReminderNotificationChannel(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            1,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(context.getString(R.string.achievement_notification_title))
            .setContentText(
                context.getString(
                    R.string.achievement_notification_text,
                    currentSteps
                )
            )
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .setVibrate(longArrayOf(0, 200, 100, 200, 100))
            .build()

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(ACHIEVEMENT_NOTIFICATION_ID, notification)
    }

    /**
     * @param stoppedHour start of the hour that was in progress when hours stopped being saved
     * @return false if the user has notifications switched off, so nothing was shown
     */
    fun sendTrackingStoppedNotification(context: Context, stoppedHour: Long): Boolean {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.createNotificationChannel(
            NotificationChannel(
                TRACKING_STOPPED_CHANNEL_ID,
                context.getString(R.string.tracking_stopped_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.tracking_stopped_channel_description)
            }
        )

        val pendingIntent = PendingIntent.getActivity(
            context,
            3, // Different request code
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val timeFormat = DateUtils.FORMAT_SHOW_TIME or
            if (DateUtils.isToday(stoppedHour)) 0 else DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_DATE
        val text = context.getString(
            R.string.tracking_stopped_notification_text,
            DateUtils.formatDateTime(context, stoppedHour, timeFormat)
        )

        val notification = NotificationCompat.Builder(context, TRACKING_STOPPED_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(context.getString(R.string.tracking_stopped_notification_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()
        notificationManager.notify(TRACKING_STOPPED_NOTIFICATION_ID, notification)
        return notificationManager.areNotificationsEnabled()
    }

    fun cancelTrackingStoppedNotification(context: Context) {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.cancel(TRACKING_STOPPED_NOTIFICATION_ID)
    }

    private fun createReminderNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = context.getString(R.string.reminder_channel_name)
            val descriptionText = context.getString(R.string.reminder_channel_description)
            val importance = NotificationManager.IMPORTANCE_HIGH

            val channel = NotificationChannel(CHANNEL_ID, name, importance).apply {
                description = descriptionText
                enableVibration(true)
                vibrationPattern = StepTrackerConfig.FIRST_REMINDER_VIBRATION_PATTERN
            }

            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }

    private fun createUrgentReminderNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = context.getString(R.string.reminder_channel_urgent_name)
            val descriptionText = context.getString(R.string.reminder_channel_urgent_description)
            val importance = NotificationManager.IMPORTANCE_HIGH
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            // Cleanup old urgent channel after channel versioning to avoid stale settings entries.
            notificationManager.deleteNotificationChannel(LEGACY_URGENT_CHANNEL_ID)

            val channel = NotificationChannel(URGENT_CHANNEL_ID, name, importance).apply {
                description = descriptionText
                enableVibration(true)
                vibrationPattern = StepTrackerConfig.URGENT_REMINDER_VIBRATION_PATTERN
                setSound(null, null)
            }

            notificationManager.createNotificationChannel(channel)
        }
    }
}
