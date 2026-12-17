package de.rimuru.avertly.alarm

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import de.rimuru.avertly.BuildConfig
import de.rimuru.avertly.MainActivity
import de.rimuru.avertly.R
import de.rimuru.avertly.data.health.SelfTest
import de.rimuru.avertly.data.installation.Releases
import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.EndReason
import de.rimuru.avertly.data.protocol.Level
import de.rimuru.avertly.domain.alarm.AlarmEntry
import de.rimuru.avertly.domain.alarm.AlarmPolicy
import de.rimuru.avertly.domain.versions.Compatibility
import de.rimuru.avertly.ui.alarm.AlarmActivity
import de.rimuru.avertly.ui.common.alarmIcon
import de.rimuru.avertly.ui.common.alarmPalette
import de.rimuru.avertly.ui.common.levelColor
import de.rimuru.avertly.ui.common.levelIcon
import io.github.timoptr.mdiicons.toBitmap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Notification channels and the notification of every active alarm: grouped, the most important
 * first, colored by level. See docs/technical/android-app.md#notifications.
 */
@Singleton
class AlarmNotifications
@Inject
constructor(@param:ApplicationContext private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    fun createChannels() {
        val alarmAudio =
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        val ringAudio =
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        val notificationAudio =
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        val channels =
            listOf(
                // The service plays sound and vibration itself
                silentChannel(CHANNEL_ALARM, R.string.channel_alarm, IMPORTANCE_HIGH).apply {
                    setBypassDnd(true)
                },
                // Alerts follow Do Not Disturb
                silentChannel(CHANNEL_ALERT, R.string.channel_alert, IMPORTANCE_HIGH),
                // Alarms that no longer ring stay visible without a sound
                silentChannel(
                    CHANNEL_ACTIVE,
                    R.string.channel_active,
                    NotificationManager.IMPORTANCE_LOW,
                ),
                NotificationChannel(
                        CHANNEL_FALLBACK,
                        context.getString(R.string.channel_fallback),
                        IMPORTANCE_HIGH,
                    )
                    .apply {
                        setSound(rawSound(context, SOUND_FALLBACK), alarmAudio)
                        enableVibration(true)
                        setBypassDnd(true)
                    },
                // Follows the phone profile like a ringing alert: the ring stream is muted on
                // vibrate and silent, and Do Not Disturb holds it back
                NotificationChannel(
                        CHANNEL_ALERT_FALLBACK,
                        context.getString(R.string.channel_alert_fallback),
                        IMPORTANCE_HIGH,
                    )
                    .apply {
                        setSound(rawSound(context, SOUND_ALERT_FALLBACK), ringAudio)
                        enableVibration(true)
                    },
                // Rings once with the app's notification sound; changeable in Android's settings
                NotificationChannel(
                        CHANNEL_INFO,
                        context.getString(R.string.channel_info),
                        NotificationManager.IMPORTANCE_DEFAULT,
                    )
                    .apply { setSound(rawSound(context, SOUND_INFO), notificationAudio) },
                NotificationChannel(
                    CHANNEL_SELF_TEST,
                    context.getString(R.string.channel_self_test),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ),
                NotificationChannel(
                    CHANNEL_UPDATES,
                    context.getString(R.string.channel_updates),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ),
                // Alarms may not arrive: as urgent as the self-test's problems, but shown as a
                // banner
                NotificationChannel(
                    CHANNEL_COMPATIBILITY,
                    context.getString(R.string.channel_compatibility),
                    IMPORTANCE_HIGH,
                ),
            )
        context
            .getSystemService(NotificationManager::class.java)
            .createNotificationChannels(channels)
    }

    private fun silentChannel(id: String, name: Int, importance: Int) =
        NotificationChannel(id, context.getString(name), importance).apply {
            setSound(null, null)
            enableVibration(false)
        }

    /**
     * The ringing alarm as a foreground service notification, which may be colorized; its
     * full-screen intent opens the alarm screen.
     */
    fun ringing(entry: AlarmEntry): Notification =
        alarm(if (entry.level == Level.EMERGENCY) CHANNEL_ALARM else CHANNEL_ALERT, entry)
            .setColorized(true)
            .setFullScreenIntent(alarmScreen(entry.alarmId), true)
            .build()

    /**
     * Brings every alarm's own notification and the group summary in line with the alarms. The one
     * the service rings is left to the service's notification, see [ringing].
     */
    fun render(entries: List<AlarmEntry>, now: Long) {
        val visible = entries.filterNot { it.dismissed }
        // Alone, an alarm needs no summary; removing it may take the group with it, so it goes
        // first and the alarms are posted again below
        if (visible.size >= 2) post(SUMMARY_ID, summary(visible)) else manager.cancel(SUMMARY_ID)
        val sounding = AlarmPolicy.ringing(entries, now)?.alarmId
        for (entry in visible) {
            if (entry.alarmId == sounding) {
                // Shown by the service; its own notification would appear twice
                manager.cancel(id(entry.alarmId))
                continue
            }
            val channel = if (entry.rings(now)) CHANNEL_ALERT else CHANNEL_ACTIVE
            post(id(entry.alarmId), alarm(channel, entry).build())
        }
    }

    private fun alarm(channel: String, entry: AlarmEntry): NotificationCompat.Builder {
        val lines = buildList {
            context.resources.acknowledgedByYou(entry)?.let(::add)
            entry.content.text?.let(::add)
            delayHint(entry.delaySeconds)?.let { (hint, amount) ->
                add(context.getString(hint, amount))
            }
            context.resources.acknowledgedByOthers(entry)?.let(::add)
        }
        val text = lines.joinToString("\n").ifEmpty { null }
        return NotificationCompat.Builder(context, channel)
            .setSmallIcon(icon(entry.content))
            .setColor(color(entry.content))
            .setContentTitle(marked(entry.content.title))
            .setContentText(lines.firstOrNull())
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            // Counts up from the alarm's start, also for a late alarm
            .setWhen(entry.startedAt * 1000)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setGroup(GROUP)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setSortKey(AlarmPolicy.sortKey(entry))
            .setContentIntent(alarmScreen(entry.alarmId, review = entry.acknowledged))
            .setDeleteIntent(dismissed(entry.alarmId))
            .apply {
                if (!entry.acknowledged) {
                    addAction(
                        R.drawable.ic_check,
                        context.getString(R.string.alarm_acknowledge),
                        acknowledge(entry.alarmId),
                    )
                }
                if (entry.canEnd) {
                    addAction(
                        R.drawable.ic_close,
                        context.getString(R.string.alarm_end),
                        alarmScreen(entry.alarmId, review = true, confirmEnd = true),
                    )
                }
            }
    }

    private fun summary(entries: List<AlarmEntry>): Notification {
        val ordered = entries.sortedBy(AlarmPolicy::sortKey)
        val first = ordered.first()
        val style = NotificationCompat.InboxStyle()
        ordered.forEach { style.addLine(it.content.title) }
        return NotificationCompat.Builder(context, CHANNEL_ACTIVE)
            .setSmallIcon(icon(first.content))
            .setColor(color(first.content))
            .setContentTitle(
                marked(
                    context.resources.getQuantityString(
                        R.plurals.alarm_summary,
                        entries.size,
                        entries.size,
                    )
                )
            )
            .setContentText(ordered.joinToString { it.content.title })
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(entries.any { !it.acknowledged })
            .setGroup(GROUP)
            .setGroupSummary(true)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setContentIntent(alarmScreen(null))
            .setDeleteIntent(dismissed(null))
            .build()
    }

    /**
     * Replaces the alarm's notification with a short, silent note that it ended, which goes away on
     * its own.
     */
    fun showEnded(entry: AlarmEntry, reason: EndReason?, endedBy: String?, endedAt: Long) {
        val how = context.resources.endedHow(reason, endedBy)
        val notification =
            NotificationCompat.Builder(context, CHANNEL_ACTIVE)
                .setSmallIcon(R.drawable.ic_check_circle)
                .setColor(color(entry.content))
                .setContentTitle(
                    marked(context.getString(R.string.alarm_ended, entry.content.title))
                )
                .setContentText(how)
                .setWhen(endedAt * 1000)
                .setShowWhen(true)
                .setAutoCancel(true)
                .setTimeoutAfter(ENDED_NOTE_MILLIS)
                .setContentIntent(app())
                .build()
        post(id(entry.alarmId), notification)
    }

    /**
     * The ringing alarm as a notification whose channel loops the alarm sound, without the service.
     */
    fun showFallback(entry: AlarmEntry) {
        val notification =
            alarm(
                    if (entry.level == Level.EMERGENCY) CHANNEL_FALLBACK
                    else CHANNEL_ALERT_FALLBACK,
                    entry,
                )
                .setFullScreenIntent(alarmScreen(entry.alarmId), true)
                .build()
                .apply { flags = flags or Notification.FLAG_INSISTENT }
        post(id(entry.alarmId), notification)
    }

    /** An info alarm, or one too old to ring: a normal notification that opens the app. */
    fun showInfo(alarm: AlarmContent, delaySeconds: Long) {
        val text =
            listOfNotNull(
                    alarm.text,
                    delayHint(delaySeconds)?.let { (hint, amount) ->
                        context.getString(hint, amount)
                    },
                )
                .joinToString("\n")
                .ifEmpty { null }
        val notification =
            NotificationCompat.Builder(context, CHANNEL_INFO)
                .setSmallIcon(icon(alarm))
                .setColor(color(alarm))
                .setContentTitle(marked(alarm.title))
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setWhen(alarm.started * 1000)
                .setShowWhen(true)
                .setAutoCancel(true)
                // Home shows it among the active alarms or in the history
                .setContentIntent(app())
                .build()
        post(id(alarm.alarmId), notification)
    }

    /**
     * Posts the ringing alarm as its own, new notification: Android evaluates full-screen intents
     * only for new ones, so with the screen off this opens the alarm screen.
     */
    fun showAlarmScreen(entry: AlarmEntry) = post(id(entry.alarmId), ringing(entry))

    fun cancel(alarmId: String) = manager.cancel(id(alarmId))

    fun id(alarmId: String) = alarmId.hashCode()

    /** The alarm's own icon as a white mask, like a drawable status bar icon; else its level's. */
    private fun icon(alarm: AlarmContent): IconCompat =
        alarmIcon(alarm.icon)?.let {
            IconCompat.createWithBitmap(
                it.toBitmap(context, STATUS_ICON_DP, android.graphics.Color.WHITE)
            )
        } ?: IconCompat.createWithResource(context, levelIcon(alarm.level))

    /** Light mode's mark: notifications are tinted by the system for its own mode. */
    private fun color(alarm: AlarmContent): Int =
        alarmPalette(alarm.color)?.light?.mark?.toArgb()
            ?: ContextCompat.getColor(context, levelColor(alarm.level))

    private fun alarmScreen(
        alarmId: String?,
        review: Boolean = false,
        confirmEnd: Boolean = false,
    ): PendingIntent =
        PendingIntent.getActivity(
            context,
            // One per alarm and purpose, so their extras do not overwrite each other
            4 * (alarmId?.let(::id) ?: SUMMARY_ID) +
                (if (review) 2 else 0) +
                if (confirmEnd) 1 else 0,
            AlarmActivity.intent(context, alarmId, review, confirmEnd),
            INTENT_FLAGS,
        )

    private fun app(): PendingIntent =
        PendingIntent.getActivity(
            context,
            0,
            context.packageManager.getLaunchIntentForPackage(context.packageName)
                ?: android.content.Intent(context, MainActivity::class.java),
            INTENT_FLAGS,
        )

    private fun acknowledge(alarmId: String): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            id(alarmId),
            AlarmActionReceiver.acknowledgeIntent(context, alarmId),
            INTENT_FLAGS,
        )

    private fun dismissed(alarmId: String?): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            alarmId?.let(::id) ?: SUMMARY_ID,
            AlarmActionReceiver.dismissedIntent(context, alarmId),
            INTENT_FLAGS,
        )

    /** Removes every notification of the app. */
    fun cancelAll() = manager.cancelAll()

    /** Shows or removes the notification that new addresses from HA wait for the user's OK. */
    fun addressProposal(pending: Boolean) {
        if (!pending) {
            manager.cancel(ADDRESS_PROPOSAL_ID)
            return
        }
        post(
            ADDRESS_PROPOSAL_ID,
            NotificationCompat.Builder(context, CHANNEL_SELF_TEST)
                .setSmallIcon(R.drawable.ic_error)
                .setContentTitle(marked(context.getString(R.string.address_proposal_title)))
                .setContentText(context.getString(R.string.address_proposal_notification))
                .setStyle(
                    NotificationCompat.BigTextStyle()
                        .bigText(context.getString(R.string.address_proposal_notification))
                )
                .setContentIntent(app())
                .setOnlyAlertOnce(true)
                .build(),
        )
    }

    /**
     * While self-test checks fail: what is wrong, opening the app, whose home screen fixes it.
     * Cleared once all pass; unchanged problems do not alert again.
     */
    fun selfTest(failed: List<String>) {
        if (failed.isEmpty()) {
            manager.cancel(SELF_TEST_ID)
            return
        }
        val problems = failed.joinToString("\n") { context.getString(selfTestProblem(it)) }
        post(
            SELF_TEST_ID,
            NotificationCompat.Builder(context, CHANNEL_SELF_TEST)
                .setSmallIcon(R.drawable.ic_error)
                .setContentTitle(marked(context.getString(R.string.self_test_title)))
                .setContentText(problems.lines().first())
                .setStyle(NotificationCompat.BigTextStyle().bigText(problems))
                .setContentIntent(app())
                .setOnlyAlertOnce(true)
                .build(),
        )
    }

    /** A newer version in HA ([version]), or null once there is none. Opens its release page. */
    fun update(version: String?) {
        if (version == null) {
            manager.cancel(UPDATE_ID)
            return
        }
        val text = context.getString(R.string.update_notification, version)
        post(
            UPDATE_ID,
            NotificationCompat.Builder(context, CHANNEL_UPDATES)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(marked(context.getString(R.string.update_available, version)))
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(web(Releases.page(version)))
                .setAutoCancel(true)
                .build(),
        )
    }

    /**
     * App and integration do not fit together ([state]), or null once they do again. Tells which to
     * update; an app that is too old opens the release page of HA's [version].
     */
    fun incompatible(state: Compatibility?, version: String?) {
        if (state == null || !state.incompatible) {
            manager.cancel(COMPATIBILITY_ID)
            return
        }
        val appTooOld = state == Compatibility.APP_TOO_OLD
        val text =
            context.getString(
                if (appTooOld) R.string.issue_app_too_old_detail
                else R.string.issue_integration_too_old_detail
            )
        post(
            COMPATIBILITY_ID,
            NotificationCompat.Builder(context, CHANNEL_COMPATIBILITY)
                .setSmallIcon(R.drawable.ic_error)
                .setContentTitle(
                    marked(
                        context.getString(
                            if (appTooOld) R.string.issue_app_too_old
                            else R.string.issue_integration_too_old
                        )
                    )
                )
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setContentIntent(
                    if (appTooOld && version != null) web(Releases.page(version)) else app()
                )
                .build(),
        )
    }

    private fun web(url: String): PendingIntent =
        PendingIntent.getActivity(
            context,
            0,
            android.content.Intent(android.content.Intent.ACTION_VIEW, url.toUri()),
            INTENT_FLAGS,
        )

    private fun selfTestProblem(check: String) =
        when (check) {
            SelfTest.NOTIFICATIONS -> R.string.permission_notifications_off
            SelfTest.ALARM_CHANNELS -> R.string.permission_alarm_channels
            SelfTest.ALARM_SOUND -> R.string.permission_alarm_sound_off
            SelfTest.FULL_SCREEN_INTENT -> R.string.permission_full_screen_off
            SelfTest.BATTERY_OPTIMIZATION -> R.string.permission_battery_off
            SelfTest.SOUNDS -> R.string.issue_sounds_missing
            SelfTest.KEYSTORE -> R.string.issue_keystore
            SelfTest.COMPANION_RUNNING -> R.string.issue_companion_stopped
            SelfTest.COMPANION_BATTERY -> R.string.issue_companion_battery
            SelfTest.PLAY_SERVICES -> R.string.issue_push_service
            else -> R.string.issue_companion_missing
        }

    /**
     * The development build marks every title, so its notifications are not taken for the app's.
     */
    private fun marked(title: CharSequence): CharSequence =
        if (BuildConfig.DEV_APP) context.getString(R.string.dev_app_title, title) else title

    private fun post(id: Int, notification: Notification) {
        if (!granted()) return
        try {
            manager.notify(id, notification)
        } catch (_: SecurityException) {
            // Revoked between the check and the call; the next update tries again
        }
    }

    private fun granted() =
        android.os.Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED

    companion object {
        // Android's status bar icon size
        private const val STATUS_ICON_DP = 24
        const val CHANNEL_ALARM = "alarm"
        const val CHANNEL_ALERT = "alert"
        const val CHANNEL_ACTIVE = "active"
        const val CHANNEL_FALLBACK = "alarm_fallback"
        const val CHANNEL_ALERT_FALLBACK = "alert_fallback"
        const val CHANNEL_INFO = "info"
        const val CHANNEL_SELF_TEST = "self_test"
        const val CHANNEL_UPDATES = "updates"
        const val CHANNEL_COMPATIBILITY = "compatibility"
        private const val IMPORTANCE_HIGH = NotificationManager.IMPORTANCE_HIGH
        private const val GROUP = "de.rimuru.avertly.ALARMS"
        private const val SUMMARY_ID = 2
        private const val SELF_TEST_ID = 3
        private const val ADDRESS_PROPOSAL_ID = 4
        private const val UPDATE_ID = 5
        private const val COMPATIBILITY_ID = 6
        private const val ENDED_NOTE_MILLIS = 10 * 60_000L
        private const val INTENT_FLAGS =
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        /**
         * Sounds of channels, which Android fixes when a channel is created: named for the channel,
         * so their content may change but the names never
         * (docs/technical/architecture.md#alarm-sounds).
         */
        const val SOUND_INFO = "channel_info"
        const val SOUND_FALLBACK = "channel_fallback"
        const val SOUND_ALERT_FALLBACK = "channel_alert_fallback"

        /** A raw resource by name, since resource IDs change between builds. */
        fun rawSound(context: Context, name: String): Uri =
            "${ContentResolver.SCHEME_ANDROID_RESOURCE}://${context.packageName}/raw/$name".toUri()
    }
}
