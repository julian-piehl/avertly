package de.rimuru.avertly.data.health

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import de.rimuru.avertly.alarm.AlarmNotifications
import de.rimuru.avertly.data.alarms.AlarmCall
import de.rimuru.avertly.data.alarms.AlarmRepository
import de.rimuru.avertly.data.crypto.StorageEncryption
import de.rimuru.avertly.data.installation.InstallationRepository
import de.rimuru.avertly.data.installation.ThisDevice
import de.rimuru.avertly.data.installation.VersionCheck
import de.rimuru.avertly.data.protocol.SelfTestCheck
import de.rimuru.avertly.data.protocol.SelfTestReport
import de.rimuru.avertly.data.report.AppLog
import de.rimuru.avertly.data.server.AddressPolicy
import de.rimuru.avertly.data.server.CompanionApp
import de.rimuru.avertly.data.server.ServerSettings
import de.rimuru.avertly.data.sounds.SoundStore
import de.rimuru.avertly.domain.push.Clock
import de.rimuru.avertly.ui.common.Permissions
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

/**
 * Whether this device can ring: the checks, the notification while one fails, and the report to HA,
 * which shows failed checks as repair issues. See docs/technical/system/reliability.md#self-test.
 */
@Singleton
class SelfTest
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val installation: InstallationRepository,
    private val repository: AlarmRepository,
    private val notifications: AlarmNotifications,
    private val clock: Clock,
    private val sounds: SoundStore,
    private val encryption: StorageEncryption,
    private val versions: VersionCheck,
    private val settings: ServerSettings,
) {
    suspend fun checks(): List<SelfTestCheck> {
        val local = AddressPolicy.needsLocalNetwork(settings.config.first())
        val permissions = Permissions.read(context, local)
        return listOf(
            SelfTestCheck(NOTIFICATIONS, permissions.notifications),
            SelfTestCheck(ALARM_CHANNELS, permissions.alarmChannels),
            SelfTestCheck(ALARM_SOUND, permissions.alarmSound),
            SelfTestCheck(FULL_SCREEN_INTENT, permissions.fullScreen),
            SelfTestCheck(BATTERY_OPTIMIZATION, permissions.batteryExempt),
            SelfTestCheck(LOCAL_NETWORK, permissions.localNetwork),
            SelfTestCheck(COMPANION_APP, CompanionApp.installedPackage(context) != null),
            SelfTestCheck(COMPANION_RUNNING, !CompanionApp.stopped(context)),
            SelfTestCheck(COMPANION_BATTERY, CompanionApp.batteryExempt(context)),
            SelfTestCheck(PLAY_SERVICES, CompanionApp.pushServiceReady(context)),
            SelfTestCheck(SOUNDS, sounds.allLoaded()),
            SelfTestCheck(KEYSTORE, encryption.keystore),
        )
    }

    /** Checks and shows or clears the notification; during setup, the setup screen shows them. */
    suspend fun check(): List<SelfTestCheck> {
        val checks = checks()
        val failed = checks.filterNot { it.ok }.map { it.name }
        notifications.selfTest(if (installation.local.first().setupDone) failed else emptyList())
        return checks
    }

    /**
     * Checks and reports to HA, as the answer to HA's silent test [checkId] if given, received
     * [checkAge] seconds ago; only a paired installation has a device there.
     */
    suspend fun run(checkId: String? = null, checkAge: Long? = null): AlarmCall<Unit> {
        if (!installation.local.first().paired) {
            check()
            return AlarmCall.Done(Unit)
        }
        // Sounds whose push got lost are loaded here at the latest, before checking them
        sounds.sync()
        val checks = check()
        // A key rotation whose push got lost is picked up here at the latest
        if (repository.syncKey() == AlarmCall.Retry) return AlarmCall.Retry
        // Not in the notification above: incompatibility has its own, see VersionCheck
        val compatible = !versions.current().incompatible
        val report =
            SelfTestReport(
                ts = clock.now(),
                appVersion = ThisDevice.appVersion,
                androidVersion = ThisDevice.androidVersion,
                sdkInt = ThisDevice.sdkInt,
                checks = checks + SelfTestCheck(COMPATIBLE, compatible),
                checkId = checkId,
                checkAge = checkAge,
            )
        val failed = report.checks.filterNot { it.ok }.joinToString { it.name }.ifEmpty { "none" }
        AppLog.event("self_test", "failed: $failed")
        return when (val answer = repository.reportSelfTest(report)) {
            is AlarmCall.Done -> {
                versions.learned(answer.value)
                // HA's answer changed it: HA hears it now, not only tomorrow
                val now = !versions.current().incompatible
                if (now != compatible) {
                    repository.reportSelfTest(
                        report.copy(checks = checks + SelfTestCheck(COMPATIBLE, now))
                    )
                }
                AlarmCall.Done(Unit)
            }
            is AlarmCall.Refused -> answer
            AlarmCall.Retry -> AlarmCall.Retry
            AlarmCall.SignedOut -> AlarmCall.SignedOut
        }
    }

    companion object {
        const val NOTIFICATIONS = "notifications"
        const val ALARM_CHANNELS = "alarm_channels"
        const val ALARM_SOUND = "alarm_sound"
        const val FULL_SCREEN_INTENT = "full_screen_intent"
        const val BATTERY_OPTIMIZATION = "battery_optimization"
        /** Android 17+: local network access, while an address is local. */
        const val LOCAL_NETWORK = "local_network"
        const val COMPANION_APP = "companion_app"
        const val COMPANION_RUNNING = "companion_running"
        const val COMPANION_BATTERY = "companion_battery"
        /** The Companion app's push service; only checked for its Play Store version. */
        const val PLAY_SERVICES = "play_services"
        const val SOUNDS = "sounds"
        const val KEYSTORE = "keystore"
        /** App and integration versions work together, see VersionCheck. */
        const val COMPATIBLE = "compatible"
    }
}
