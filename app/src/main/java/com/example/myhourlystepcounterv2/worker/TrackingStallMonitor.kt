package com.example.myhourlystepcounterv2.worker

import android.content.Context
import com.example.myhourlystepcounterv2.data.StepPreferences
import com.example.myhourlystepcounterv2.notifications.NotificationHelper
import com.example.myhourlystepcounterv2.services.StepCounterForegroundService
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Calendar

/**
 * Warns the user when hours stop being closed.
 *
 * Judges by the result (the saved hour falling behind the clock) rather than by errors or the
 * boundary loop's health. HourBoundaryCloser logs its own exceptions instead of throwing, so a
 * failing loop never reports a crash, and a dead service cannot report anything; conversely the
 * alarms can keep closing hours after the loop has given up.
 */
internal class TrackingStallMonitor(
    private val context: Context,
    private val preferences: StepPreferences
) {
    companion object {
        private const val HOUR_MS = 60 * 60 * 1000L

        /** Hours behind before warning. One can be an ordinary switch that is running late. */
        const val STALLED_AFTER_HOURS = 2
        const val RECOVERY_WAIT_MS = 90_000L
        const val REPEAT_WARNING_MS = 6 * HOUR_MS
        /** The service snapshots the counter every 5 minutes while it is running. */
        const val SNAPSHOT_FRESH_MS = 30 * 60 * 1000L

        fun isHourOverdue(savedHour: Long, now: Long): Boolean =
            savedHour > 0 && now - savedHour >= (STALLED_AFTER_HOURS * HOUR_MS)

        /**
         * True when an overdue hour is hiding no steps: the counter has not started since a
         * reboot, or a running service has seen no steps since the hour began (a night's sleep).
         */
        fun hasNothingToRecord(deviceTotal: Int, hourBaseline: Int, lastSnapshot: Long, now: Long): Boolean {
            if (deviceTotal <= 0 && hourBaseline <= 0) return true
            return deviceTotal <= hourBaseline && lastSnapshot in (now - SNAPSHOT_FRESH_MS)..now
        }

        /** Same hours as the step reminders, so a stall overnight is reported in the morning. */
        fun isWarningAllowedAt(now: Long): Boolean {
            val hour = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
            return hour >= StepCounterForegroundService.ACTIVE_WINDOW_START_HOUR &&
                hour < StepCounterForegroundService.ACTIVE_WINDOW_END_HOUR
        }
    }

    /** Returns as soon as hours are up to date, or after [RECOVERY_WAIT_MS] if they stay behind. */
    suspend fun awaitRecovery() {
        withTimeoutOrNull(RECOVERY_WAIT_MS) {
            preferences.currentHourTimestamp.first { !isHourOverdue(it, System.currentTimeMillis()) }
        }
    }

    suspend fun warnIfStalled(now: Long = System.currentTimeMillis()) {
        val state = preferences.getTrackingState()
        val savedHour = state.currentHour
        val lastWarning = state.lastWarning
        // The clock was moved back: this says nothing about tracking either way.
        if (savedHour > now) return

        if (!isHourOverdue(savedHour, now)) {
            NotificationHelper.cancelTrackingStoppedNotification(context)
            if (lastWarning != 0L) preferences.saveLastTrackingWarningTime(0)
            return
        }

        val nothingToRecord = hasNothingToRecord(state.deviceTotal, state.hourBaseline, state.lastSnapshot, now)
        android.util.Log.e(
            "TrackingStallMonitor",
            "Hours are not being closed: saved=${java.util.Date(savedHour)}, now=${java.util.Date(now)}, " +
                "nothingToRecord=$nothingToRecord, lastWarning=$lastWarning"
        )
        if (nothingToRecord || !isWarningAllowedAt(now)) return
        // A warning time in the future means the clock was moved back; don't let it mute this.
        if (lastWarning in (now - REPEAT_WARNING_MS + 1)..now) return

        // Notify before saving: storage that no longer accepts writes is itself a likely cause.
        // If it could not be shown, leave the repeat timer alone so the next check tries again.
        if (NotificationHelper.sendTrackingStoppedNotification(context, savedHour)) {
            preferences.saveLastTrackingWarningTime(now)
        }
    }
}
