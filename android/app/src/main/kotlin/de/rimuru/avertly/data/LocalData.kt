package de.rimuru.avertly.data

import android.content.Context
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import de.rimuru.avertly.alarm.AlarmController
import de.rimuru.avertly.data.auth.Session
import de.rimuru.avertly.data.health.SelfTestWork
import de.rimuru.avertly.data.installation.InstallationRepository
import de.rimuru.avertly.data.keys.KeyStorage
import de.rimuru.avertly.data.report.AppLog
import de.rimuru.avertly.data.report.Crashes
import de.rimuru.avertly.data.report.ReportLog
import de.rimuru.avertly.data.server.ServerSettings
import de.rimuru.avertly.data.sounds.SoundStore
import de.rimuru.avertly.data.state.PushStateStore
import javax.inject.Inject
import kotlin.coroutines.cancellation.CancellationException

/** Everything Avertly keeps on the device (docs/technical/security.md#android). */
class LocalData
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val session: Session,
    private val keys: KeyStorage,
    private val settings: ServerSettings,
    private val installation: InstallationRepository,
    private val controller: AlarmController,
    private val sounds: SoundStore,
    private val pushState: PushStateStore,
    private val reportLog: ReportLog,
    private val crashes: Crashes,
    private val selfTest: SelfTestWork,
) {
    /**
     * Deletes all of it, so the app is as freshly installed; the login is revoked first if HA can
     * be reached.
     */
    suspend fun forget() {
        step("login") { session.signOut() }
        // Reports and syncs for the old installation; the daily self-test stays scheduled
        step("work") {
            WorkManager.getInstance(context).cancelAllWork()
            selfTest.schedule()
        }
        step("keys") { keys.clear() }
        step("alarms") { controller.forgetAll() }
        step("sounds") { sounds.clear() }
        step("push state") { pushState.clear() }
        step("report log") { reportLog.clear() }
        step("crashes") { crashes.clear() }
        // A shared bug report among it
        step("cache") { context.cacheDir.listFiles()?.forEach { it.deleteRecursively() } }
        step("settings") { settings.clear() }
        step("installation") { installation.clear() }
    }

    /** One step that fails leaves the others to do their part. */
    private suspend fun step(what: String, block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.w(TAG, "Not deleted: $what, ${e::class.simpleName}")
        }
    }

    private companion object {
        const val TAG = "LocalData"
    }
}
