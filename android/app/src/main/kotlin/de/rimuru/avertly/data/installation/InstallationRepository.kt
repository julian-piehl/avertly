package de.rimuru.avertly.data.installation

import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import dagger.hilt.android.qualifiers.ApplicationContext
import de.rimuru.avertly.data.api.AvertlyApi
import de.rimuru.avertly.data.api.apiError
import de.rimuru.avertly.data.api.isHaPath
import de.rimuru.avertly.data.api.readWithin
import de.rimuru.avertly.data.auth.InvalidGrantException
import de.rimuru.avertly.data.auth.Session
import de.rimuru.avertly.data.keys.KeyStorage
import de.rimuru.avertly.data.protocol.Installation
import de.rimuru.avertly.data.protocol.InstallationRegistration
import de.rimuru.avertly.data.protocol.KeyConfirmation
import de.rimuru.avertly.data.protocol.PairingConfirmation
import de.rimuru.avertly.data.protocol.ProtocolJson
import de.rimuru.avertly.data.protocol.Versions
import de.rimuru.avertly.data.server.AddressPolicy
import de.rimuru.avertly.data.server.NoAddress
import de.rimuru.avertly.data.server.ServerSettings
import de.rimuru.avertly.data.sounds.SoundWork
import de.rimuru.avertly.di.InstallationStore
import de.rimuru.avertly.domain.push.Clock
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import retrofit2.HttpException

data class LocalInstallation(val id: String?, val paired: Boolean, val setupDone: Boolean)

/** Why an API step failed, in terms the UI can explain. */
sealed class SetupError(message: String) : Exception(message) {
    /** Server not reachable; [cause] tells why. */
    class Network(cause: IOException) : SetupError("network") {
        init {
            initCause(cause)
        }
    }

    data object NoAddress : SetupError("no usable address")

    /** The login is gone (revoked, user deleted): sign in again. */
    data object SignedOut : SetupError("signed out")

    data class Api(val code: String, val retryAfter: Long?) : SetupError(code)
}

/**
 * The app's installation in HA: registration, key and pairing (docs/technical/system/login.md).
 * Every call throws [SetupError] only.
 */
@Singleton
class InstallationRepository
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    @param:InstallationStore private val store: DataStore<Preferences>,
    private val api: AvertlyApi,
    private val keys: KeyStorage,
    private val session: Session,
    private val clock: Clock,
    private val settings: ServerSettings,
    private val soundWork: SoundWork,
    private val versions: VersionCheck,
) {
    val local: Flow<LocalInstallation> =
        store.data.map { LocalInstallation(it[ID], it[PAIRED] ?: false, it[SETUP_DONE] ?: false) }

    suspend fun setSetupDone(done: Boolean) = store.edit { it[SETUP_DONE] = done }

    /** Forgets the installation locally; HA keeps its device until removed there. */
    suspend fun clear() = store.edit { it.clear() }

    /**
     * Removes this device in HA, so HA stops sending it alarms. True once HA no longer has it, also
     * if it was gone already.
     */
    suspend fun removeInHa(): Boolean {
        val id = store.data.first()[ID] ?: return true
        return try {
            api.deleteInstallation(id)
            true
        } catch (e: HttpException) {
            e.code() == 404
        } catch (_: IOException) {
            // Also no usable address or a login HA no longer accepts
            false
        }
    }

    /**
     * Registers unless an installation known to HA exists; HA forgets unpaired ones after a day.
     */
    suspend fun ensureRegistered(): String = call {
        store.data.first()[ID]?.let { id ->
            try {
                val installation = api.installation(id)
                setPaired(installation.paired)
                followLink(installation)
                return@call id
            } catch (e: HttpException) {
                if (e.code() != 404) throw e
            }
        }
        val installation =
            api.register(
                InstallationRegistration(
                    name = deviceName(),
                    appPackage = ThisDevice.appPackage,
                    appVersion = ThisDevice.appVersion,
                    deviceModel = ThisDevice.deviceModel,
                    androidVersion = ThisDevice.androidVersion,
                    sdkInt = ThisDevice.sdkInt,
                )
            )
        store.edit {
            it[ID] = installation.installationId
            it[PAIRED] = installation.paired
        }
        followLink(installation)
        installation.installationId
    }

    /** A new key, stored and then confirmed: HA hands each key out only once. */
    suspend fun fetchKey(id: String) = call {
        val key = api.newKey(id).decoded
        keys.save(key)
        api.confirmKey(id, KeyConfirmation(key.kid))
    }

    suspend fun requestPairing(id: String) = call { api.requestPairing(id) }

    suspend fun confirmPairing(id: String, code: String) = call {
        val paired = api.confirmPairing(id, PairingConfirmation(code)).paired
        setPaired(paired)
        // Own sounds load in the background while setup goes on, before an alarm needs one
        if (paired) soundWork.sync()
    }

    /** Current state from HA; forgets an installation HA removed. */
    suspend fun refresh(): Installation? = call {
        val id = store.data.first()[ID] ?: return@call null
        try {
            api.installation(id).also { installation ->
                store.edit {
                    it[PAIRED] = installation.paired
                    it[LAST_KNOWN] = ProtocolJson.encodeToString(installation)
                }
                followLink(installation)
                val integration = installation.integrationVersion
                val minApp = installation.minAppVersion
                if (integration != null && minApp != null) {
                    versions.learned(Versions(integration, minApp, installation.haVersion))
                }
            }
        } catch (e: HttpException) {
            if (e.code() != 404) throw e
            store.edit {
                it.remove(ID)
                it.remove(LAST_KNOWN)
                it[PAIRED] = false
            }
            null
        }
    }

    /**
     * HA's last answer about this installation, shown while HA cannot be reached. Names only, no
     * secrets (docs/technical/security.md).
     */
    suspend fun lastKnown(): Installation? =
        store.data.first()[LAST_KNOWN]?.let {
            runCatching { ProtocolJson.decodeFromString<Installation>(it) }.getOrNull()
        }

    /** When HA last answered any call, in Unix seconds; null before the first answer. */
    val lastContact: Flow<Long?> = store.data.map { it[LAST_CONTACT] }

    suspend fun haConfig() = call { api.haConfig() }

    /** The user's profile picture, decoded in memory; null if unset, too large or not loadable. */
    suspend fun picture(path: String): android.graphics.Bitmap? {
        if (!isHaPath(path)) return null
        return runCatching {
            api.download(path).use { body ->
                if (body.contentLength() > MAX_PICTURE_BYTES) return null
                val bytes = body.byteStream().readWithin(MAX_PICTURE_BYTES) ?: return null
                decodePicture(bytes)
            }
        }
            .getOrNull()
    }

    /** Scaled down on decoding to about the size it is shown at, not kept at full size. */
    private fun decodePicture(bytes: ByteArray): android.graphics.Bitmap? {
        val options = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        var sample = 1
        while (
            minOf(options.outWidth, options.outHeight) / (sample * 2) >= PICTURE_PIXELS
        ) sample *= 2
        options.inJustDecodeBounds = false
        options.inSampleSize = sample
        return android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    /**
     * Home Assistant Link comes and goes with the subscription; HA says on every answer. After
     * setup a change waits for the user's OK, like the other addresses.
     */
    private suspend fun followLink(installation: Installation) {
        val trusted = store.data.first()[SETUP_DONE] != true
        settings.update { AddressPolicy.withLink(it, installation.remoteUiUrl, trusted) }
    }

    private suspend fun setPaired(paired: Boolean) = store.edit { it[PAIRED] = paired }

    /** The name from the Android settings, which the Companion app uses as default too. */
    private fun deviceName(): String =
        (Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)?.takeIf {
                it.isNotBlank()
            } ?: Build.MODEL)
            .take(ThisDevice.MAX_NAME)

    private suspend fun <T> call(block: suspend () -> T): T =
        try {
            block().also { store.edit { it[LAST_CONTACT] = clock.now() } }
        } catch (e: HttpException) {
            val retryAfter = e.response()?.headers()?.get("Retry-After")?.toLongOrNull()
            throw SetupError.Api(e.apiError()?.error ?: "http_${e.code()}", retryAfter)
        } catch (_: InvalidGrantException) {
            throw SetupError.SignedOut
        } catch (_: NoAddress) {
            throw SetupError.NoAddress
        } catch (e: IOException) {
            throw SetupError.Network(e)
        }

    private companion object {
        val ID = stringPreferencesKey("installation_id")
        val PAIRED = booleanPreferencesKey("paired")
        val SETUP_DONE = booleanPreferencesKey("setup_done")
        val LAST_KNOWN = stringPreferencesKey("last_known")
        val LAST_CONTACT = longPreferencesKey("last_contact")
        const val MAX_PICTURE_BYTES = 2 * 1024 * 1024
        // Shown at 56 dp, at most 224 pixels
        private const val PICTURE_PIXELS = 224
    }
}
