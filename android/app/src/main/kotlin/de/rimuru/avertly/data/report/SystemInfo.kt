package de.rimuru.avertly.data.report

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.app.NotificationManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.annotation.RequiresApi
import java.time.Instant

/** How the app's last processes ended, as Android recorded it (Android 11 and newer). */
object ExitReasons {
    private const val MAX = 10
    // The main thread of an ANR's thread dump
    private const val ANR_LINES = 40

    fun read(context: Context): List<String> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R)
            return listOf("unknown before Android 11")
        val manager = context.getSystemService(ActivityManager::class.java)
        return runCatching { manager.getHistoricalProcessExitReasons(context.packageName, 0, MAX) }
            .getOrDefault(emptyList())
            .map(::describe)
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun describe(info: ApplicationExitInfo): String {
        val reason = reasonName(info.reason)
        val memory = if (info.pss > 0) ", pss ${info.pss / 1024} MB" else ""
        val line =
            "${Instant.ofEpochMilli(info.timestamp)} $reason, ${importanceName(info.importance)}$memory"
        // A crash's description holds its message; the others are Android's own words
        val description =
            info.description?.takeIf {
                info.reason != ApplicationExitInfo.REASON_CRASH &&
                    info.reason != ApplicationExitInfo.REASON_CRASH_NATIVE
            }
        val anr = if (info.reason == ApplicationExitInfo.REASON_ANR) mainThread(info) else null
        return listOfNotNull(line, description?.let { "  $it" }, anr).joinToString("\n")
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun mainThread(info: ApplicationExitInfo): String? = runCatching {
        info.traceInputStream?.bufferedReader()?.useLines { lines ->
            lines
                .dropWhile { !it.startsWith("\"main\"") }
                .takeWhile { it.isNotBlank() }
                .take(ANR_LINES)
                .joinToString("\n") { "  $it" }
        }
    }
        .getOrNull()
        ?.takeIf { it.isNotBlank() }

    private fun importanceName(importance: Int) =
        when (importance) {
            ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND -> "in the foreground"
            ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE ->
                "foreground service"
            ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE -> "visible"
            ActivityManager.RunningAppProcessInfo.IMPORTANCE_PERCEPTIBLE -> "perceptible"
            ActivityManager.RunningAppProcessInfo.IMPORTANCE_SERVICE -> "service"
            ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED -> "in the background (cached)"
            ActivityManager.RunningAppProcessInfo.IMPORTANCE_GONE -> "gone"
            else -> "importance $importance"
        }

    // Newer reasons are constants compiled in; older Android never reports them
    @SuppressLint("InlinedApi")
    private fun reasonName(reason: Int) =
        when (reason) {
            ApplicationExitInfo.REASON_ANR -> "not responding (ANR)"
            ApplicationExitInfo.REASON_CRASH -> "crash"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash"
            ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "dependency died"
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "excessive resource use"
            ApplicationExitInfo.REASON_EXIT_SELF -> "exited itself"
            ApplicationExitInfo.REASON_FREEZER -> "frozen"
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "initialization failed"
            ApplicationExitInfo.REASON_LOW_MEMORY -> "low memory"
            ApplicationExitInfo.REASON_OTHER -> "other"
            ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE -> "package state changed"
            ApplicationExitInfo.REASON_PACKAGE_UPDATED -> "updated"
            ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "permission changed"
            ApplicationExitInfo.REASON_SIGNALED -> "signaled"
            ApplicationExitInfo.REASON_USER_REQUESTED -> "stopped by the user"
            else -> "reason $reason"
        }

    /** Kills that took the app down without its doing, counted for the report's summary. */
    // Newer reasons are constants compiled in; older Android never reports them
    @SuppressLint("InlinedApi")
    fun killsBySystem(context: Context, since: Long): Int {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return 0
        val manager = context.getSystemService(ActivityManager::class.java)
        val system =
            setOf(
                ApplicationExitInfo.REASON_ANR,
                ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE,
                ApplicationExitInfo.REASON_LOW_MEMORY,
                ApplicationExitInfo.REASON_FREEZER,
                ApplicationExitInfo.REASON_OTHER,
            )
        return runCatching { manager.getHistoricalProcessExitReasons(context.packageName, 0, MAX) }
            .getOrDefault(emptyList())
            .count { it.timestamp >= since && it.reason in system }
    }
}

/** What Android says about the app right now, as lines of the report. */
object SystemInfo {
    private const val EXEMPTED_BUCKET = 5

    fun lines(context: Context): List<Pair<String, String>> = buildList {
        val power = context.getSystemService(PowerManager::class.java)
        val activity = context.getSystemService(ActivityManager::class.java)
        val notifications = context.getSystemService(NotificationManager::class.java)
        add("security_patch" to Build.VERSION.SECURITY_PATCH)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val usage = context.getSystemService(UsageStatsManager::class.java)
            add("standby_bucket" to bucketName(usage.appStandbyBucket))
            add("background_restricted" to "${activity.isBackgroundRestricted}")
        }
        add("battery_exempt" to "${power.isIgnoringBatteryOptimizations(context.packageName)}")
        add("power_save" to "${power.isPowerSaveMode}")
        add("device_idle" to "${power.isDeviceIdleMode}")
        add("do_not_disturb" to filterName(notifications.currentInterruptionFilter))
        add("dnd_access" to "${notifications.isNotificationPolicyAccessGranted}")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            add("full_screen_allowed" to "${notifications.canUseFullScreenIntent()}")
        }
        notifications.notificationChannels.forEach {
            add(
                "channel_${it.id}" to "importance ${it.importance}, bypass_dnd ${it.canBypassDnd()}"
            )
        }
    }

    private fun bucketName(bucket: Int) =
        when (bucket) {
            UsageStatsManager.STANDBY_BUCKET_ACTIVE -> "active"
            UsageStatsManager.STANDBY_BUCKET_WORKING_SET -> "working set"
            UsageStatsManager.STANDBY_BUCKET_FREQUENT -> "frequent"
            UsageStatsManager.STANDBY_BUCKET_RARE -> "rare"
            UsageStatsManager.STANDBY_BUCKET_RESTRICTED -> "restricted"
            // Hidden constant: apps Android never holds back, e.g. while battery exempt
            EXEMPTED_BUCKET -> "exempted"
            else -> "$bucket"
        }

    private fun filterName(filter: Int) =
        when (filter) {
            NotificationManager.INTERRUPTION_FILTER_ALL -> "off"
            NotificationManager.INTERRUPTION_FILTER_PRIORITY -> "priority only"
            NotificationManager.INTERRUPTION_FILTER_ALARMS -> "alarms only"
            NotificationManager.INTERRUPTION_FILTER_NONE -> "total silence"
            else -> "unknown"
        }
}
