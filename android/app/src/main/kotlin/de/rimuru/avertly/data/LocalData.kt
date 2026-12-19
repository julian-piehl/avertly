package de.rimuru.avertly.data

import de.rimuru.avertly.alarm.AlarmController
import de.rimuru.avertly.data.auth.Session
import de.rimuru.avertly.data.installation.InstallationRepository
import de.rimuru.avertly.data.keys.KeyStorage
import de.rimuru.avertly.data.report.Crashes
import de.rimuru.avertly.data.report.ReportLog
import de.rimuru.avertly.data.server.ServerSettings
import de.rimuru.avertly.data.sounds.SoundStore
import de.rimuru.avertly.data.state.PushStateStore
import javax.inject.Inject

/** Everything Avertly keeps on the device (docs/technical/security.md#android). */
class LocalData
@Inject
constructor(
    private val session: Session,
    private val keys: KeyStorage,
    private val settings: ServerSettings,
    private val installation: InstallationRepository,
    private val controller: AlarmController,
    private val sounds: SoundStore,
    private val pushState: PushStateStore,
    private val reportLog: ReportLog,
    private val crashes: Crashes,
) {
    /**
     * Deletes all of it, so the app is as freshly installed; the login is revoked first if HA can
     * be reached.
     */
    suspend fun forget() {
        session.signOut()
        keys.clear()
        controller.forgetAll()
        sounds.clear()
        pushState.clear()
        reportLog.clear()
        crashes.clear()
        settings.clear()
        installation.clear()
    }
}
