package com.example.myhourlystepcounterv2.worker

import android.Manifest
import android.app.ForegroundServiceStartNotAllowedException
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.SystemClock
import android.text.format.DateUtils
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import com.example.myhourlystepcounterv2.PermissionHelper
import com.example.myhourlystepcounterv2.data.StepPreferences
import com.example.myhourlystepcounterv2.notifications.NotificationHelper
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class TrackingStallMonitorTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val preferences = StepPreferences(context)
    private val monitor = TrackingStallMonitor(context, preferences)
    private val notifications = Shadows.shadowOf(
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    )

    private fun at(hour: Int, minute: Int = 0): Long = Calendar.getInstance().apply {
        set(2026, Calendar.JUNE, 10, hour, minute, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    private fun warning() = notifications.getNotification(NotificationHelper.TRACKING_STOPPED_NOTIFICATION_ID)

    private suspend fun seed(savedHour: Long, baseline: Int = 1000, total: Int = 1200) {
        preferences.saveHourData(baseline, savedHour, total)
    }

    @Before
    fun setUp() = runBlocking { preferences.clearAll() }

    @Test
    fun oneLateHourChange_doesNotWarn() = runTest {
        seed(at(14))
        monitor.warnIfStalled(at(15, 59))
        assertNull(warning())
    }

    @Test
    fun twoMissedHourChanges_warnsWithTheHourItStopped() = runTest {
        seed(at(14))
        monitor.warnIfStalled(at(16))
        val text = warning()?.extras?.getString(NotificationCompat.EXTRA_TEXT)
        assertNotNull(text)
        assertTrue(text!!, text.contains(DateUtils.formatDateTime(context, at(14), DateUtils.FORMAT_SHOW_TIME)))
    }

    @Test
    fun freshInstall_doesNotWarn() = runTest {
        monitor.warnIfStalled(at(16))
        assertNull(warning())
    }

    @Test
    fun dismissedWarning_returnsOnlyAfterSixHours() = runTest {
        seed(at(9))
        monitor.warnIfStalled(at(11))
        assertNotNull(warning())
        NotificationHelper.cancelTrackingStoppedNotification(context)

        monitor.warnIfStalled(at(16, 59))
        assertNull(warning())
        monitor.warnIfStalled(at(17))
        assertNotNull(warning())
    }

    @Test
    fun recovery_clearsWarning_andNextStallWarnsStraightAway() = runTest {
        seed(at(9))
        monitor.warnIfStalled(at(11))
        seed(at(11))
        monitor.warnIfStalled(at(11, 15))
        assertNull(warning())

        monitor.warnIfStalled(at(13))
        assertNotNull(warning())
    }

    @Test
    fun overnightStall_waitsForMorning() = runTest {
        seed(at(1))
        monitor.warnIfStalled(at(7, 59))
        assertNull(warning())
        monitor.warnIfStalled(at(8))
        assertNotNull(warning())
    }

    @Test
    fun noStepsSinceHourBegan_warnsOnlyIfServiceWentQuiet() = runTest {
        seed(at(9), baseline = 1000, total = 1000)
        preferences.saveDeviceTotalSnapshot(at(11, 50), 1000)
        monitor.warnIfStalled(at(12))
        assertNull(warning())

        monitor.warnIfStalled(at(13))
        assertNotNull(warning())
    }

    @Test
    fun warningThatCouldNotBeShown_isRetriedAtTheNextCheck() = runTest {
        seed(at(9))
        notifications.setNotificationsEnabled(false)
        monitor.warnIfStalled(at(11))
        NotificationHelper.cancelTrackingStoppedNotification(context)

        notifications.setNotificationsEnabled(true)
        monitor.warnIfStalled(at(11, 15))
        assertNotNull(warning())
    }

    @Test
    fun clockMovedBack_leavesWarningAlone() = runTest {
        seed(at(9))
        monitor.warnIfStalled(at(11))
        monitor.warnIfStalled(at(8))
        assertNotNull(warning())
        assertFalse(TrackingStallMonitor.hasNothingToRecord(1000, 1000, lastSnapshot = at(12), now = at(11)))
    }

    @Test
    fun appAsksForNotificationPermission() {
        assertTrue(Manifest.permission.POST_NOTIFICATIONS in PermissionHelper.getRequiredPermissions())
    }

    @Test
    fun counterNotStartedAfterReboot_isNotAStall() {
        assertTrue(TrackingStallMonitor.hasNothingToRecord(0, 0, lastSnapshot = 0, now = at(12)))
        assertFalse(TrackingStallMonitor.hasNothingToRecord(500, 0, lastSnapshot = 0, now = at(12)))
    }

    @Test
    fun worker_warnsWhenServiceDoesNotCatchUp() = runTest {
        SystemClock.setCurrentTimeMillis(at(16, 5))
        seed(at(13))
        val worker = TestListenableWorkerBuilder<HourBoundaryCheckWorker>(context).build()

        assertEquals(ListenableWorker.Result.success(), worker.doWork())
        assertNotNull(warning())
    }

    @Test
    fun worker_backsOffInsteadOfRequeuingItself_whenServiceStartIsRefused() = runTest {
        SystemClock.setCurrentTimeMillis(at(16, 5))
        seed(at(13))
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        val refusing = object : ContextWrapper(context) {
            override fun getApplicationContext(): Context = this
            override fun startForegroundService(service: Intent): ComponentName =
                throw ForegroundServiceStartNotAllowedException("refused")
        }
        val worker = TestListenableWorkerBuilder<HourBoundaryCheckWorker>(refusing).build()

        assertEquals(ListenableWorker.Result.retry(), worker.doWork())
        assertNotNull(warning())
        assertTrue(
            WorkManager.getInstance(context).getWorkInfosForUniqueWork("hour_boundary_check_once").get().isEmpty()
        )
    }

    @Test
    fun worker_clearsWarningWhenBackgroundTrackingIsTurnedOff() = runTest {
        SystemClock.setCurrentTimeMillis(at(16, 5))
        seed(at(13))
        preferences.savePermanentNotificationEnabled(false)
        NotificationHelper.sendTrackingStoppedNotification(context, at(13))
        assertNotNull(warning())
        val worker = TestListenableWorkerBuilder<HourBoundaryCheckWorker>(context).build()

        assertEquals(ListenableWorker.Result.success(), worker.doWork())
        assertNull(warning())
    }
}
