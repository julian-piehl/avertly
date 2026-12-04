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
import de.rimuru.avertly.domain.push.PushHandler
import de.rimuru.avertly.ui.alarm.AlarmActivity
import javax.inject.Inject
import javax.inject.Singleton

/** Notification channels and notifications for alarms. */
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
                NotificationChannel(
                        CHANNEL_ALARM,
                        context.getString(R.string.channel_alarm),
                        IMPORTANCE_HIGH,
                    )
                    .apply {
                        setSound(null, null)
                        enableVibration(false)
                        setBypassDnd(true)
                    },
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

    /** Notification of the alarm service; its full-screen intent opens the alarm screen. */
    fun alarm(alarm: AlarmContent, delaySeconds: Long): Notification =
        base(CHANNEL_ALARM, alarm, delaySeconds)
            .setOngoing(true)
            .setFullScreenIntent(alarmScreen(alarm, delaySeconds), true)
            .addAction(0, context.getString(R.string.alarm_acknowledge), stopAction(alarm))
            .build()

    /** Looping alarm sound on a notification channel, used when the service cannot start. */
    fun showFallback(alarm: AlarmContent, delaySeconds: Long) {
        val notification =
            base(CHANNEL_FALLBACK, alarm, delaySeconds)
                .setOngoing(true)
                .setFullScreenIntent(alarmScreen(alarm, delaySeconds), true)
                .build()
                .apply { flags = flags or Notification.FLAG_INSISTENT }
        post(alarm.alarmId, notification)
    }

    fun showInfo(alarm: AlarmContent, delaySeconds: Long) {
        post(alarm.alarmId, base(CHANNEL_INFO, alarm, delaySeconds).setAutoCancel(true).build())
    }

    fun cancel(alarmId: String) = manager.cancel(id(alarmId))

    fun id(alarmId: String) = alarmId.hashCode()

    private fun base(channel: String, alarm: AlarmContent, delaySeconds: Long) =
        NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(alarm.title)
            .setContentText(text(alarm, delaySeconds))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentIntent(alarmScreen(alarm, delaySeconds, ringing = channel != CHANNEL_INFO))

    private fun text(alarm: AlarmContent, delaySeconds: Long): String? {
        if (delaySeconds < PushHandler.DELAYED_AFTER) return alarm.text
        val delayed = context.getString(R.string.alarm_delayed, delaySeconds / 60)
        return listOfNotNull(alarm.text, delayed).joinToString(" · ")
    }

    private fun alarmScreen(
        alarm: AlarmContent,
        delaySeconds: Long,
        ringing: Boolean = true,
    ): PendingIntent =
        PendingIntent.getActivity(
            context,
            id(alarm.alarmId),
            AlarmActivity.intent(context, alarm, delaySeconds, ringing),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun stopAction(alarm: AlarmContent): PendingIntent =
        PendingIntent.getService(
            context,
            id(alarm.alarmId),
            AlarmService.stopIntent(context, alarm.alarmId),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /**
     * Posts the ringing alarm as a new notification: Android evaluates full-screen intents only for
     * new ones, so with the screen off this opens the alarm screen. [cancel] removes it.
     */
    fun showAlarmScreen(alarm: AlarmContent, delaySeconds: Long) =
        post(alarm.alarmId, alarm(alarm, delaySeconds))

    private fun post(alarmId: String, notification: Notification) {
        if (granted()) manager.notify(id(alarmId), notification)
    }

    private fun granted() =
        android.os.Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED

    companion object {
        const val CHANNEL_ALARM = "alarm"
        const val CHANNEL_FALLBACK = "alarm_fallback"
        const val CHANNEL_INFO = "info"
        private const val IMPORTANCE_HIGH = NotificationManager.IMPORTANCE_HIGH

        fun alarmSound(context: Context) =
            RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM)
                ?: android.provider.Settings.System.DEFAULT_ALARM_ALERT_URI
    }
}
