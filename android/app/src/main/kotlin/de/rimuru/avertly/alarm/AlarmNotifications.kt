package de.rimuru.avertly.alarm

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import de.rimuru.avertly.R
import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.Level
import de.rimuru.avertly.domain.alarm.AlarmEntry
import de.rimuru.avertly.domain.alarm.AlarmPolicy
import de.rimuru.avertly.ui.alarm.AlarmActivity
import javax.inject.Inject
import javax.inject.Singleton

/** Notification channels and the notification of every active alarm. */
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
                        setSound(alarmSound(context), alarmAudio)
                        enableVibration(true)
                        setBypassDnd(true)
                    },
                NotificationChannel(
                    CHANNEL_INFO,
                    context.getString(R.string.channel_info),
                    NotificationManager.IMPORTANCE_DEFAULT,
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

    /** The ringing alarm, shown by the alarm service; its full-screen intent opens the screen. */
    fun ringing(entry: AlarmEntry): Notification =
        base(if (entry.level == Level.EMERGENCY) CHANNEL_ALARM else CHANNEL_ALERT, entry)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setFullScreenIntent(alarmScreen(entry.alarmId), true)
            .addAction(0, context.getString(R.string.alarm_acknowledge), acknowledge(entry))
            .build()

    /**
     * Brings every alarm's own notification in line with its state. The one the service rings is
     * left to the service's notification, see [ringing].
     */
    fun render(entries: List<AlarmEntry>, now: Long) {
        val sounding = AlarmPolicy.ringing(entries, now)?.alarmId
        for (entry in entries) {
            if (entry.alarmId == sounding) continue
            post(entry.alarmId, forState(entry, now))
        }
    }

    private fun forState(entry: AlarmEntry, now: Long): Notification =
        when {
            entry.rings(now) -> ringing(entry)
            !entry.acknowledged ->
                base(CHANNEL_ACTIVE, entry)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .addAction(
                        0,
                        context.getString(R.string.alarm_acknowledge),
                        acknowledge(entry),
                    )
                    .build()
            else ->
                base(CHANNEL_ACTIVE, entry)
                    .setOngoing(true)
                    .setOnlyAlertOnce(true)
                    .setSubText(context.getString(R.string.alarm_acknowledged_by_you))
                    .build()
        }

    /** Looping alarm sound on a notification channel, used when the service cannot start. */
    fun showFallback(entry: AlarmEntry) {
        val notification =
            base(CHANNEL_FALLBACK, entry)
                .setOngoing(true)
                .setFullScreenIntent(alarmScreen(entry.alarmId), true)
                .addAction(0, context.getString(R.string.alarm_acknowledge), acknowledge(entry))
                .build()
                .apply { flags = flags or Notification.FLAG_INSISTENT }
        post(entry.alarmId, notification)
    }

    /** An info alarm, or one too old to ring: a normal notification that opens nothing. */
    fun showInfo(alarm: AlarmContent, delaySeconds: Long) {
        val notification =
            NotificationCompat.Builder(context, CHANNEL_INFO)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(alarm.title)
                .setContentText(text(alarm.text, delaySeconds))
                .setStyle(NotificationCompat.BigTextStyle().bigText(text(alarm.text, delaySeconds)))
                .setAutoCancel(true)
                .build()
        post(alarm.alarmId, notification)
    }

    /**
     * Posts the ringing alarm as its own, new notification: Android evaluates full-screen intents
     * only for new ones, so with the screen off this opens the alarm screen.
     */
    fun showAlarmScreen(entry: AlarmEntry) = post(entry.alarmId, ringing(entry))

    fun cancel(alarmId: String) = manager.cancel(id(alarmId))

    fun id(alarmId: String) = alarmId.hashCode()

    private fun base(channel: String, entry: AlarmEntry): NotificationCompat.Builder {
        val text = text(entry.content.text, entry.delaySeconds, entry.details?.acknowledgedBy)
        return NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(entry.content.title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setWhen(entry.receivedAt * 1000)
            .setShowWhen(true)
            .setContentIntent(alarmScreen(entry.alarmId, review = entry.acknowledged))
    }

    private fun text(
        text: String?,
        delaySeconds: Long,
        acknowledgedBy: List<String>? = null,
    ): String? {
        val parts = mutableListOf<String>()
        text?.let(parts::add)
        delayHint(delaySeconds)?.let { (hint, amount) -> parts += context.getString(hint, amount) }
        if (!acknowledgedBy.isNullOrEmpty()) {
            parts +=
                context.getString(R.string.alarm_acknowledged_by, acknowledgedBy.joinToString())
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }

    private fun alarmScreen(alarmId: String, review: Boolean = false): PendingIntent =
        PendingIntent.getActivity(
            context,
            id(alarmId),
            AlarmActivity.intent(context, alarmId, review),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun acknowledge(entry: AlarmEntry): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            id(entry.alarmId),
            AlarmActionReceiver.acknowledgeIntent(context, entry.alarmId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun post(alarmId: String, notification: Notification) {
        if (granted()) manager.notify(id(alarmId), notification)
    }

    private fun granted() =
        android.os.Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED

    companion object {
        const val CHANNEL_ALARM = "alarm"
        const val CHANNEL_ALERT = "alert"
        const val CHANNEL_ACTIVE = "active"
        const val CHANNEL_FALLBACK = "alarm_fallback"
        const val CHANNEL_INFO = "info"
        private const val IMPORTANCE_HIGH = NotificationManager.IMPORTANCE_HIGH

        fun alarmSound(context: Context) =
            RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM)
                ?: android.provider.Settings.System.DEFAULT_ALARM_ALERT_URI
    }
}
