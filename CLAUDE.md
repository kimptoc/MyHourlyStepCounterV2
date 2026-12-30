# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

**My Hourly Step Counter V2** is a native Android application built with Kotlin and Jetpack Compose. 
The app targets modern Android devices (API 33+) with a focus on Material3 design and adaptive UI patterns. 
The project uses Gradle as the build system with centralized dependency management via a version catalog.

It should use the step sensor directly to get current step total for the current hour.  To keep a history, it should persist the steps and timestamps. 
This means it should be able to work after a reboot.
Basic architecture:
* WorkManager job runs every hour
* Reads current step count from TYPE_STEP_COUNTER
* Calculates delta from last reading
* Stores hourly record in a local Room database
* UI reads from the database

On the home tab, it should also show the total steps for the current day, lower down on the screen in smaller font than the hourly count.
This application should show the date time including minutes and seconds.
At the start of each hour, it should set the displayed hourly count to zero
As the hour progress, it should show the number of steps taken in that hour. The display should update every 3 seconds with the latest step total for that hour.
The Favorites tab should be renamed History and it should show the history of steps taken that day for each hour, for example at midday it would have totals for 11am, 10am , 9am etc listed on the screen.




**Key Technologies:**
- **Language:** Kotlin 2.0.21
- **UI Framework:** Jetpack Compose with Material3
- **Android Gradle Plugin:** 8.13.2
- **Target SDK:** Android 13+ (API 33-36)
- **Build System:** Gradle with version catalog (gradle/libs.versions.toml)

## Project Structure

```
app/
├── src/main/
│   ├── java/com/example/myhourlystepcounterv2/
│   │   ├── MainActivity.kt                  # Entry point with edge-to-edge, permissions
│   │   ├── PermissionHelper.kt              # ACTIVITY_RECOGNITION permission management
│   │   ├── Config.kt                        # App-wide constants (thresholds, max values) - formerly StepTrackerConfig.kt
│   │   ├── data/
│   │   │   ├── StepEntity.kt                # Room entity for hourly step records
│   │   │   ├── StepDao.kt                   # Room DAO with query methods
│   │   │   ├── StepDatabase.kt              # Room database singleton
│   │   │   ├── StepRepository.kt            # Data access layer (abstracts DB/preferences)
│   │   │   └── StepPreferences.kt           # DataStore for caching sensor values
│   │   ├── notifications/                   # Notification management components
│   │   │   ├── AlarmScheduler.kt            # AlarmManager scheduling for reminders and hour boundaries
│   │   │   ├── HourBoundaryReceiver.kt      # BroadcastReceiver for hour boundary processing
│   │   │   ├── NotificationHelper.kt        # Notification creation and management
│   │   │   └── StepReminderReceiver.kt      # BroadcastReceiver for step reminder notifications
│   │   ├── receivers/                       # Broadcast receivers
│   │   │   └── BootReceiver.kt              # BroadcastReceiver for restarting services after boot
│   │   ├── sensor/
│   │   │   └── StepSensorManager.kt         # TYPE_STEP_COUNTER sensor listener
│   │   ├── services/                        # Background services
│   │   │   └── StepCounterForegroundService.kt # Foreground service for persistent step tracking
│   │   ├── worker/
│   │   │   ├── StepCounterWorker.kt         # WorkManager background job (currently for cleanup)
│   │   │   └── WorkManagerScheduler.kt      # WorkManager configuration
│   │   ├── ui/
│   │   │   ├── App.kt                       # Navigation scaffold with AppDestinations
│   │   │   ├── HomeScreen.kt                # Current hour + daily total display
│   │   │   ├── HistoryScreen.kt             # Hourly breakdown list for the day
│   │   │   ├── ProfileScreen.kt             # Configuration display with settings toggles
│   │   │   ├── StepCounterViewModel.kt      # MVVM ViewModel with business logic
│   │   │   ├── StepCounterViewModelFactory.kt # Factory for DI
│   │   │   └── theme/
│   │   │       ├── Theme.kt                 # Material3 dynamic theming
│   │   │       ├── Color.kt                 # Color palette
│   │   │       └── Type.kt                  # Typography
│   │   ├── res/                             # Resources (strings, colors, drawable, mipmap)
│   │   └── AndroidManifest.xml
│   ├── src/test/                            # Unit tests (74 tests across 9 test files)
│   ├── src/androidTest/                     # Instrumented tests (Espresso + Compose)
│   └── build.gradle.kts                     # App module configuration
```

**Application Package:** `com.example.myhourlystepcounterv2`

## Architecture

The app uses **MVVM architecture with Repository pattern** in a single-activity Jetpack Compose app with sophisticated background processing:

### Presentation Layer (UI)
1. **MainActivity.kt:** Entry point that handles:
   - Edge-to-edge rendering setup
   - Runtime permission requests (ACTIVITY_RECOGNITION, POST_NOTIFICATIONS)
   - ViewModel initialization via factory
   - onResume() hook to refresh step counts when returning from other apps
   - Manages foreground service based on user preferences

2. **MyHourlyStepCounterV2App() (App.kt):** Root composable that:
   - Manages navigation state using `rememberSaveable`
   - Initializes ViewModel in LaunchedEffect with application context
   - Uses NavigationSuiteScaffold for adaptive navigation (rail/bar/drawer based on screen size)

3. **AppDestinations Enum:** Three navigation destinations:
   - **HOME:** Real-time current hour step count (large display) + daily total (smaller)
   - **HISTORY:** LazyColumn showing hourly breakdown for the day with timestamps
   - **PROFILE:** Configuration display with settings toggles (permanent notification, wake-lock)

4. **StepCounterViewModel:** MVVM ViewModel that:
   - Manages UI state via StateFlows (hourlySteps, dailySteps, dayHistory, currentTime)
   - Coordinates sensor, preferences, repository, and background services
   - Handles closure period detection with smart step distribution
   - Detects day boundaries and resets baselines
   - Updates display every second, listens to sensor events
   - Manages interaction with background services

### Data Layer
5. **StepRepository:** Data access abstraction over Room database
   - Provides Flow-based queries for reactive UI updates
   - Saves hourly step records with timestamps

6. **Room Database:**
   - **StepEntity:** Data class with id, timestamp, stepCount
   - **StepDao:** DAO with queries (getStepsForDay, getTotalStepsForDay, saveHourlySteps)
   - **StepDatabase:** Singleton database instance

7. **StepPreferences (DataStore):** Caches critical values across reboots:
   - `hourStartStepCount`: Baseline at hour start
   - `totalStepsDevice`: Last known device total from sensor
   - `currentHourTimestamp`: Current hour's start timestamp
   - `lastStartOfDay`: Midnight timestamp for day boundary detection
   - `lastOpenDate`: Timestamp for closure period detection
   - `permanentNotificationEnabled`: Toggle for persistent notification
   - `useWakeLock`: Toggle for a short-lived wake lock held only during hour-boundary/backfill processing (not continuous)
   - `reminderNotificationEnabled`: Toggle for step reminder notifications
   - `firstReminderMinutesBefore` / `secondReminderMinutesBefore`: User-configurable reminder offsets (defaults 10 and 5 minutes before the hour; the second must be closer to the hour than the first)

### Sensor Layer
8. **StepSensorManager:** Manages TYPE_STEP_COUNTER sensor:
   - SensorEventListener that tracks step count changes
   - Detects sensor resets (e.g., when Samsung Health accesses sensor)
   - Maintains hour baseline and calculates delta for current hour
   - Provides StateFlow for reactive UI updates
   - Thread-safe with Mutex and StateFlow for concurrent access

### Background Processing
9. **Foreground Service:**
   - **StepCounterForegroundService:** Maintains persistent notification and continuous step tracking
   - Updates notification in real-time with current hour and daily totals
   - Uses a high-importance persistent notification channel (`step_counter_channel_v4`) for better visibility
   - Handles hour boundary processing when app is in background
   - Acquires a short-lived wake lock (auto-released after 2 min) only around hour-boundary/backfill work, never held continuously; the device can deep-sleep between hours

10. **AlarmManager:**
   - **AlarmScheduler:** Schedules precise alarms for step reminders (XX:50 and XX:55 by default, configurable in Profile) and hour boundaries (XX:00)
   - **StepReminderReceiver:** BroadcastReceiver that sends step reminder notifications
   - 5-minute reminder uses a dedicated urgent channel with triple-buzz vibration (no sound)
   - **HourBoundaryReceiver:** BroadcastReceiver that processes hour boundaries and saves data
   - Provides backup scheduling when foreground service isn't running

11. **WorkManager:**
   - **StepCounterWorker:** Background job for periodic cleanup tasks (database maintenance)
   - **WorkManagerScheduler:** Configures periodic work requests
   - Handles edge cases: permission denied, sensor reset, stale timestamps
   - **TrackingStallMonitor:** Run by `HourBoundaryCheckWorker` every 15 minutes; posts a "Hourly tracking has stopped" notification when no hour has been closed for two hour changes (8am-10pm, at most every 6 hours). It checks the saved hour rather than loop crashes, because `HourBoundaryCloser` catches its own errors and the alarms can close hours without the loop

12. **Broadcast Receivers:**
   - **BootReceiver:** Restarts services and schedules alarms after device reboot
   - Registered in AndroidManifest.xml to handle system events

### Key Patterns
- **Closure Period Handling:** When app reopens after being backgrounded, distributes missed steps intelligently (early morning vs. later in day)
- **Fallback Priority:** Sensor > DataStore Cache > Safe Default (0)
- **Data Validation:** Clamps negative deltas to 0, caps unreasonable values at 10,000 steps/hour
- **Extensive Logging:** Diagnostic logs at every critical decision point for production debugging
- **Multi-Component Coordination:** Foreground service, AlarmManager, and WorkManager work together for reliable background operation
- **User Control:** Configurable settings for notification behavior and power management

## Common Development Tasks

### Build the App
```bash
./gradlew assembleDebug      # Build debug APK
./gradlew assembleRelease    # Build shrunk release APK (R8, signed with the debug key)
./gradlew build              # Full build with all checks
```

### Run the App
```bash
./gradlew installDebug       # Install debug APK on connected device
adb shell am start -n com.example.myhourlystepcounterv2/.MainActivity  # Launch app
```

### Run Tests
```bash
./gradlew test               # Run unit tests only
./gradlew connectedAndroidTest  # Run instrumented tests (requires device/emulator)
./gradlew connectedCheck     # Run all tests on connected device
```

### Linting and Code Quality
```bash
./gradlew lint               # Run Android lint checks
./gradlew check              # Run all checks including lint and tests
```

### Development Build and Deploy
```bash
./gradlew installDebug && adb shell am start -n com.example.myhourlystepcounterv2/.MainActivity
```

### Clean Build
```bash
./gradlew clean build        # Clean and rebuild everything
```

## Dependency Management

Dependencies are centralized in `gradle/libs.versions.toml`. When adding new dependencies:

1. Add the version to the `[versions]` section
2. Add the library definition to the `[libraries]` section
3. Reference it in `app/build.gradle.kts` using `libs.groupname.libraryname`

**Current Key Dependencies:**
- `androidx.core:core-ktx` - Core Kotlin extensions
- `androidx.activity:activity-compose` - Compose integration with activities
- `androidx.compose.*` - Compose UI framework (material3, adaptive-navigation-suite)
- `androidx.lifecycle:lifecycle-runtime-ktx` / `lifecycle-viewmodel-compose` - Lifecycle management and ViewModel
- `androidx.room:room-runtime` / `room-ktx` - Room database for persistence
- `androidx.datastore:datastore-preferences` - DataStore for caching sensor values
- `androidx.work:work-runtime-ktx` - WorkManager for hourly background jobs
- Testing: JUnit 4, Espresso, Compose UI test framework, Room testing

## Theme and Styling

The app uses **Material3 dynamic theming** (`Theme.kt`):
- On Android 12+: Dynamic colors are extracted from the system wallpaper
- Below Android 12: Falls back to predefined color schemes (Light/Dark)
- Colors defined in `Color.kt` (Purple40, Purple80, PurpleGrey40, PurpleGrey80, Pink40, Pink80)
- Typography defined in `Type.kt`

When adding new UI components, always wrap them with `MyHourlyStepCounterV2Theme` for theming consistency in previews.

## Key Configurations

**Android SDK Versions:**
- Compile SDK: 36
- Min SDK: 33 (Android 13)
- Target SDK: 36 (Android 15)
- Java Target: JVM 11

**Build Features:**
- Compose is enabled (`buildFeatures { compose = true }`)
- Edge-to-edge rendering is enabled in MainActivity

## Testing Strategy

The app has **74 comprehensive unit tests** across 9 test files covering edge cases and production reliability scenarios.

### Test Coverage
1. **Unit Tests** (`app/src/test/`): Test business logic using JUnit 4
   - **WorkerEdgeCasesTest:** DataStore cached device total = 0, negative deltas, unreasonably large deltas, stale timestamps, permission denied, multiple edge cases combined
   - **DataStoreFallbackTest:** Sensor timeout fallback, stale cache handling, cache corruption, race conditions, concurrent writes
   - **SensorRolloverAndResetTest:** Sensor decreases (device reboot), sensor jumps unreasonably large (health app sync), boundary conditions, consecutive resets
   - **ClosurePeriodHandlingTest:** Day boundary crossing, early morning reopening, step distribution across multiple hours, clamping to max
   - **StepCounterViewModelTest, StepCounterEdgeCasesTest, StepCounterInitializationTest, InitializationOrderingTest, SensorInitializationTimeoutTest:** ViewModel initialization, sensor timing, closure period logic
   - **StepRepositoryTest, SensorResetDetectionTest:** Data layer and sensor behavior

2. **Instrumented Tests** (`app/src/androidTest/`): Test UI and Android-specific functionality using Compose test framework

### Running Tests
```bash
./gradlew test                           # Run all unit tests (74 tests)
./gradlew testDebug                      # Run tests for debug variant only
./gradlew test -Dorg.gradle.debug=true   # Run with debugging
./gradlew connectedAndroidTest           # Run instrumented tests (requires device)
./gradlew testDebug -k                   # Continue after failures
./gradlew testDebug --tests "ClosurePeriodHandlingTest"  # Run specific test file
```

### Test Philosophy
- **Edge Case Focus:** Tests cover scenarios that occur in production (device reboots, corrupted preferences, permission changes, sensor resets)
- **Conservative Validation:** Tests verify that invalid data is rejected and safe defaults are used
- **Data Integrity:** Tests ensure step counts are never negative, never exceed reasonable maximums, and are preserved across edge cases

## Navigation Pattern

**Current Implementation (App.kt):**
```kotlin
enum class AppDestinations(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Filled.Home),
    HISTORY("History", Icons.AutoMirrored.Filled.List),  // List icon for historical records
    PROFILE("Profile", Icons.Filled.AccountBox),
}

// In MyHourlyStepCounterV2App composable
when (currentDestination) {
    AppDestinations.HOME -> HomeScreen(viewModel, modifier)
    AppDestinations.HISTORY -> HistoryScreen(viewModel, modifier)
    AppDestinations.PROFILE -> ProfileScreen(modifier)
}
```

**Adding new destination screens:**
1. Add entry to `AppDestinations` enum with label and icon
2. Create `@Composable` screen function (pass ViewModel if needed)
3. Add `when` branch in `MyHourlyStepCounterV2App()` to render the screen

Example (adding Settings):
```kotlin
// In AppDestinations enum
SETTINGS("Settings", Icons.Default.Settings),

// In MyHourlyStepCounterV2App when block
AppDestinations.SETTINGS -> SettingsScreen(viewModel, modifier)
```

## Resources

- App resources are in `app/src/main/res/`
- String resources: `res/values/strings.xml`
- App name is defined as `@string/app_name` in manifest and can be changed in strings.xml
- App icons are in `res/mipmap-*` directories for different densities

## Common Issues

1. **Build fails with "Unable to strip native libraries"**: This is a warning for the graphics path library and doesn't affect functionality.
2. **Theme not applying**: Ensure all Compose functions are wrapped with `MyHourlyStepCounterV2Theme` in previews and the root composable.
3. **Navigation state lost on rotation**: State is preserved with `rememberSaveable` which handles configuration changes automatically.
4. **Step count shows 0 after long closure**: Check logcat for "Closure period detected" logs. Verify smart distribution logic is distributing to correct hours.
5. **Daily total doesn't match Samsung Health**: Check sensor reset logs. May indicate another app is accessing the sensor mid-read.

## Key Configuration Constants

**StepTrackerConfig.kt** - Read-only app-wide constants:
```kotlin
object StepTrackerConfig {
    const val MORNING_THRESHOLD_HOUR = 10          // Before 10am = early morning
    const val MAX_STEPS_PER_HOUR = 10000           // Cap for unreasonable values
    const val MORNING_THRESHOLD_DISPLAY = "10:00 AM"
    const val MAX_STEPS_DISPLAY = "10,000"
}
```

**PermissionHelper.kt** - ACTIVITY_RECOGNITION permission management:
- `hasActivityRecognitionPermission(context)`: Check if permission granted
- `getRequiredPermissions()`: Returns array of permissions to request (API-level aware)
- MainActivity requests permissions via `registerForActivityResult()` launcher

**Important:** Do not allow user editing of StepTrackerConfig values. These are production-validated constants that ensure data integrity. ProfileScreen displays these values read-only for transparency.

---

## Session Summary: Closure Period Handling & Comprehensive Testing

### Key Decisions Made

1. **Smart Step Distribution:** When app reopens after closure, distribute steps intelligently based on time of day—early morning (before 10am) puts all steps in current hour; later (10am+) distributes evenly across waking hours assuming normal activity.
2. **Day Boundary Handling:** Save yesterday's incomplete hour as 0 steps, assuming sleep period, preventing data corruption from incomplete hours.
3. **Conservative Fallback:** When uncertain (sensor unavailable, corrupted data, permission denied), use 0 or cached values rather than risking invalid data.
4. **Maximum Clamping:** Enforce 10,000 steps/hour maximum to prevent health app sync anomalies and sensor glitches from corrupting data.

### Code Patterns Established

- **Config.kt:** Centralized constants (MORNING_THRESHOLD_HOUR, MAX_STEPS_PER_HOUR) with read-only Profile display—no user edits allowed.
- **Graceful Degradation:** Fallback priority: Sensor > DataStore Cache > Safe Default (0). Handles timeouts, permissions, and corruption independently.
- **Preference Tracking:** Added `lastOpenDate` preference to detect day boundaries; tracks hour baselines across reboots.
- **Extensive Logging:** Diagnostic logs at every decision point (day boundary, distribution logic, sensor reads) for production debugging.

### Next Steps Identified

1. **Integration Testing:** Add WorkManager TestDriver instrumentation tests to verify hourly boundary triggering end-to-end.
2. **Permission Smoke Tests:** Test runtime permission grant/deny scenarios at app level.
3. **Production Monitoring:** Watch for edge case logs in real usage; adjust thresholds if needed.
4. **Optional Low-Priority:** Consider UI improvements to show "estimated" label for distributed hours.

---

## Session Summary: Hour Distribution Bug Fix

### Key Decisions Made

1. **Calendar Iteration Bug Root Cause:** Identified critical bug where `calendar.apply { add(Calendar.HOUR_OF_DAY, 1) }` inside a loop **accumulates**—each iteration compounds the previous addition, skipping the first hour and adding an extra hour at the end.
2. **Fix Strategy:** Replace accumulative `add()` with direct hour assignment using `set(Calendar.HOUR_OF_DAY, threshold + hour)`, creating a fresh calendar for each iteration to avoid side effects.
3. **Impact Quantified:** Bug caused distribution of 1000 sensor-detected steps to only ~400 recorded steps (missing 600 steps from missed hours).

### Code Patterns Established

- **Fresh Calendar Per Iteration:** When calculating multiple hour timestamps in a loop, use `Calendar.getInstance()` each iteration and set absolute hour values instead of relative adjustments. Avoids mutation bugs.
- **Direct Assignment vs Incremental:** Replace `calendar.apply { add(field, delta) }` patterns with `calendar.set(field, absoluteValue)` when iterating—safer and more readable.
- **Diagnostic Logging in Loops:** Added per-iteration logs showing which hour receives which step count, enabling production debugging of distribution logic.

### Next Steps Identified

1. **Real-World Testing:** Deploy fix and verify daily totals match Samsung Health across closure scenarios.
2. **Edge Case Regression Testing:** Run existing ClosurePeriodHandlingTest suite to ensure fix didn't break other closure logic.
3. **Monitor Distributed Hour Logs:** Watch device logs for hour distribution patterns to confirm all hours are captured correctly.
4. **Optional: Add Integration Test:** Create instrumentation test specifically for multi-hour closure scenarios to prevent regression.

---

## Session Summary: Documentation Update & UI Polish

### Key Decisions Made

1. **Code Review Against Spec:** Conducted comprehensive review of implementation against CLAUDE.md requirements. Identified documentation drift—architecture section described simple placeholder UI, but production has full MVVM + Repository pattern with 74 tests.
2. **Documentation Overhaul:** Completely rewrote CLAUDE.md to reflect actual architecture (data/sensor/worker/ui packages), all dependencies (Room, DataStore, WorkManager), comprehensive test coverage, and key patterns (closure handling, fallback priority, validation).
3. **UI Consistency Fix:** Fixed History tab icon duplication (was using Home icon). Selected `Icons.AutoMirrored.Filled.List` as semantically appropriate for historical records display.

### Code Patterns Established

- **Documentation as Code:** CLAUDE.md must stay synchronized with implementation. Document actual architecture, not aspirational or outdated descriptions.
- **Semantic Icon Selection:** Choose Material icons that represent function (List for records history, not generic placeholders).
- **Complete Architecture Documentation:** Document all layers (presentation, data, sensor, background), key patterns, and production-validated constants in project guidance files.

### Next Steps Identified

1. **Display Update Frequency:** Spec requires 3-second step count updates, but implementation uses event-driven sensor + 1-second clock. Monitor if current behavior is acceptable or needs throttling adjustment.
2. **Documentation Maintenance:** Keep CLAUDE.md updated as architecture evolves to prevent future drift.
3. **Optional: Deprecation Warnings:** Consider updating ProfileScreen to use `HorizontalDivider` instead of deprecated `Divider`.

---

## Session Summary: Service Behavior Specification Clarification

### Key Decisions Made

1. **Clarify Service Restart Behavior:** When the foreground service is killed by the OS and restarts hours later, it detects missed hour boundaries and saves the accumulated steps to the last missed hour. This preserves the total step count but attributes all missed steps to a single hour. This is the intended behavior to maintain data integrity while simplifying the logic. The total daily step count remains accurate, which is the primary goal.

2. **Document Current Approach Benefits:** The current approach ensures that all steps taken during downtime are preserved, uses simple implementation logic that's easy to maintain, maintains accurate daily totals, and provides robust recovery from service restarts.

3. **Acknowledge Trade-offs:** Recognize that the current approach trades hourly granularity for simplicity - steps from multiple missed hours are attributed to a single hour, and individual hour records may not reflect actual hourly activity.

### Code Patterns Established

- **Preserve Total Accuracy:** Prioritize maintaining accurate total daily step counts over perfect hourly distribution.
- **Simple Recovery Logic:** Use straightforward logic for handling service restarts after being killed by the OS.
- **Data Integrity Focus:** Ensure no steps are lost during service interruptions, even if distribution across hours is not optimal.

### Next Steps Identified

1. **Monitor User Feedback:** Watch for user reports about hourly step distribution accuracy after service interruptions.
2. **Consider Future Enhancements:** Evaluate if more sophisticated step distribution algorithms are needed based on user needs.
3. **Maintain Current Behavior:** Continue using the current approach as it meets the primary requirement of preserving total step counts.

---

## Session Summary: Enhanced Missed Boundary Detection Implementation

### Key Decisions Made

1. **Implement Defense in Depth:** Added multiple recovery points to ensure missed hour boundaries are detected and handled even if one mechanism fails. The system now checks for missed boundaries in three independent locations.

2. **Multi-Point Detection Strategy:** Implemented missed boundary detection at:
   - Service startup (`onStartCommand()` in `StepCounterForegroundService`)
   - Each loop iteration (in the hour boundary loop)
   - AlarmManager backups (`HourBoundaryReceiver`)

3. **Self-Healing Architecture:** The system now automatically detects and recovers from missed hour boundaries through multiple independent pathways, providing redundancy and reliability.

### Code Patterns Established

- **Defense in Depth:** Multiple independent recovery points ensure missed boundaries are caught from different angles.
- **Non-Blocking Error Handling:** Each detection point uses try-catch to ensure failures don't break the main functionality.
- **Clear Logging:** Comprehensive logging at each detection point for debugging and monitoring.
- **Self-Healing:** Automatic recovery mechanisms that continue operation even after failures.

### Next Steps Identified

1. **Monitor Effectiveness:** Observe how well the multi-point detection handles real-world scenarios where services are killed by the OS.
2. **Performance Impact:** Monitor battery usage and performance to ensure multiple checks don't negatively impact the user experience.
3. **Log Analysis:** Review logs to verify that missed boundaries are being detected and handled appropriately across all three points.

---

## Session Summary: Multi-Layer Error Recovery and Health Monitoring

### Key Decisions Made

1. **Implement Multi-Layer Error Recovery:** Added two-tier error handling in the hour boundary processing loop:
   - **Layer 1 (Inner Loop):** Per-iteration error handling that catches exceptions within each hour boundary processing cycle but keeps the loop running
   - **Layer 2 (Outer Loop):** Restart mechanism that recreates the entire loop if it crashes, with exponential backoff and failure limits

2. **Add Health Monitoring:** Implemented health check mechanisms to monitor the status of the hour boundary processing:
   - `lastSuccessfulHourBoundary`: Tracks the timestamp of the last successful boundary processing
   - `consecutiveFailures`: Counts consecutive failures to detect stuck loops
   - `hourBoundaryLoopActive`: Volatile flag to track if the loop is actively running
   - `isHourBoundaryLoopHealthy()`: Public method to check if the loop is functioning properly

3. **Implement WorkManager Backup:** Added `HourBoundaryCheckWorker` that runs every 15 minutes as an additional safety net to detect and process any missed hour boundaries that weren't caught by the foreground service or AlarmManager.

### Code Patterns Established

- **Multi-Layer Error Handling:** Separate error handling for individual iterations vs. complete loop failures
- **Graceful Degradation:** Exponential backoff delays (1-5 minutes) to prevent tight error loops
- **Failure Limits:** Maximum of 10 restart attempts before giving up to prevent infinite restart cycles
- **Special Cancellation Handling:** CancellationException is treated specially and stops the loop without triggering restarts
- **Comprehensive Logging:** Detailed logging for successes, failures, restarts, and health checks
- **Redundant Safety Nets:** Multiple independent systems (FG Service + AlarmManager + WorkManager) to ensure coverage

### Next Steps Identified

1. **Monitor Health Metrics:** Use the health check methods to monitor service reliability in production
2. **Analyze Failure Patterns:** Review logs to understand common failure modes and refine error handling
3. **Battery Impact Assessment:** Monitor the impact of additional checks and logging on battery life
4. **Verify Backup Effectiveness:** Ensure the WorkManager backup effectively catches boundaries missed by primary systems

---

## Session Summary: Notification Rate Limiting Prevention

### Key Decisions Made

1. **Implement Throttling:** Added `.sample(3.seconds)` operator to the notification update flow to limit updates to once every 3 seconds, preventing Android's notification rate limiting errors.

2. **Preserve Real-Time UI:** Keep the main UI (HomeScreen) updating in real-time via ViewModel while only throttling the background notification service.

3. **Maintain Spec Compliance:** The 3-second throttle aligns with the spec requirement: "display should update every 3 seconds with the latest step total."

### Code Patterns Established

- **Flow Throttling:** Use Kotlin Coroutines Flow's `sample()` operator for efficient rate limiting
- **Separate Update Paths:** Different update frequencies for UI (real-time) vs. notifications (throttled)
- **Rate Limit Prevention:** Proactive throttling to avoid Android system limitations

### Next Steps Identified

1. **Monitor Notification Performance:** Verify that throttled notifications still provide adequate user feedback
2. **Battery Usage Monitoring:** Assess the impact of the new flow architecture on battery consumption
3. **User Experience Validation:** Confirm that 3-second notification updates meet user expectations

---

## Session Summary: Enhanced ViewModel Initialization for Missed Boundaries

### Key Decisions Made

1. **Improved Missed Boundary Detection:** Enhanced the ViewModel initialization logic to better detect when multiple hour boundaries were missed while the app was closed. The system now calculates the difference between the saved hour timestamp and current hour timestamp to identify multiple missed boundaries.

2. **Retroactive Step Distribution:** When multiple hour boundaries are detected as missed, the system now distributes the total steps taken during the closure period across the missed hours proportionally, rather than attributing all steps to a single hour.

3. **Robust Boundary Processing:** Added checks to ensure that when the app resumes after being closed for extended periods, it properly handles the closure period by retroactively saving steps to appropriate hours and setting correct baselines for ongoing tracking.

### Code Patterns Established

- **Time-Based Distribution:** Distribute steps proportionally across missed hours based on time difference
- **Validation Checks:** Clamp step values to reasonable limits (MAX_STEPS_PER_HOUR) to prevent anomalies
- **Future-Proofing:** Skip hours that might be in the future (validation check) to prevent invalid entries
- **Baseline Preservation:** Maintain correct step count baselines to ensure ongoing accuracy after retroactive processing

### Next Steps Identified

1. **Validate Distribution Logic:** Monitor real-world usage to ensure step distribution across missed hours is reasonable
2. **Performance Monitoring:** Assess the impact of enhanced initialization logic on app startup time
3. **Edge Case Testing:** Verify the logic handles unusual scenarios (very long closure periods, system time changes, etc.)

---

## Session Summary: Hourly Switch Closing an Hour on the Wrong Value

### Key Decisions Made

1. **The Hourly Switch Belongs to the Boundary Handler:** `checkMissedHourBoundaries()` treated a saved-hour timestamp exactly one hour behind the current hour as a missed-boundary gap. It is not — it is the ordinary hourly switch. Backfill cannot close it: the just-completed hour still carries the in-progress checkpoint row written mid-hour, backfill treats any stored row as final, and it then marks the boundary processed, so `handleHourBoundary()` (the only path that recomputes the hour from its baseline) dedups itself out and the hour's real total is never saved. A gap of exactly one hour now hands off to `handleHourBoundary()`.

2. **Why It Surfaced with the Short-Lived Wake Lock:** With a continuous wake lock the boundary loop's `delay()` fired on time at XX:00 and won the race, so the backfill path always found the boundary already processed. Without it the device deep-sleeps, the XX:00 alarm wakes it first, `onStartCommand` runs the missed-boundary check, and the backfill path started closing every hour.

3. **What Was Shown Is What Gets Saved:** The persistent notification and the goal-achieved alert use the sensor's displayed in-hour count, which is monotonic and offset-inclusive; the boundary save recomputed from the hour baseline and could land lower. The saved value now takes the higher of the two, so a timeline marker cannot contradict a "goal achieved" notification for the same hour. When counter continuity is broken (reboot, adjusted baseline) the displayed value is not evidence and the computed value stands.

4. **Post-Reboot Guards Stay With Backfill:** The hand-off is refused when the sensor has not reported yet or a reboot was detected — `handleHourBoundary()` would reset the hour baseline from a stale saved total, which is what the backfill path's own reboot guards exist to prevent.

### Code Patterns Established

- **One Owner Per Hour Close:** `boundaryMutex` serializes the boundary loop and the alarm-driven check. Each has a public wrapper that takes the lock and a `...Locked()` body; the cross-calls between them use the `Locked` variants, since a Kotlin `Mutex` is not reentrant.
- **A Stored Row Is Not Automatically Final:** During backfill an existing row may be a partial checkpoint. Where device-total snapshots bracket the hour, the measured delta raises it; the stored row only stands when it is already the higher value.
- **Reconcile Before Persisting:** When two representations of the same quantity exist (recomputed vs. displayed), decide explicitly which wins rather than letting the write path pick silently.

### Next Steps Identified

1. **Confirm on Device:** Watch the `Delegating to the boundary handler` and `Saving completed hour` logs across a few hour boundaries with the screen off, and check the timeline markers against the reminder/achievement notifications for the same hours.
2. **Checkpoint Cadence During Doze:** The 5-minute checkpoint loop also stalls in deep sleep, so a stale partial row is the norm rather than the exception — worth confirming the boundary save is now consistently the value that lands.
3. **Backfill for Real Gaps:** Multi-hour gaps still attribute unsnapshotted steps evenly across missed hours; unchanged here, but the raised-checkpoint path should be watched for hours that already had rows.
