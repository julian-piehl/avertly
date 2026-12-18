package de.rimuru.avertly.data.sounds

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import de.rimuru.avertly.data.alarms.ActiveAlarms
import de.rimuru.avertly.data.alarms.AlarmCall
import de.rimuru.avertly.data.alarms.AlarmRepository
import de.rimuru.avertly.data.protocol.ProtocolJson
import de.rimuru.avertly.data.protocol.Sound
import de.rimuru.avertly.data.report.AppLog
import de.rimuru.avertly.domain.alarm.AlarmSound
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.ListSerializer

/**
 * Own sounds, loaded in advance so an alarm plays them without the network; see
 * docs/technical/architecture.md#alarm-sounds. Every file is checked before it is kept.
 */
@Singleton
class SoundStore
@Inject
constructor(
    @param:ApplicationContext context: Context,
    private val repository: AlarmRepository,
    private val alarms: ActiveAlarms,
) {
    private val dir = File(context.filesDir, "sounds")
    private val listFile = File(dir, "sounds.json")
    private val mutex = Mutex()
    private val state = MutableStateFlow(readList())
    private val loadedState = MutableStateFlow(loadedIds())

    /** The own sounds as HA listed them at the last sync. */
    val sounds: StateFlow<List<Sound>> = state

    /**
     * IDs of the own sounds whose file is here, updated by every sync: a download may finish while
     * the list stays the same, e.g. after a retry.
     */
    val loaded: StateFlow<Set<String>> = loadedState

    /** The loaded file of an own sound, also one HA removed while an alarm still names it. */
    fun file(id: String): File? =
        File(dir, "$id.ogg").takeIf { AlarmSound.OWN_ID.matches(id) && it.isFile }

    fun loaded(id: String): Boolean = file(id) != null

    /** Whether every own sound HA listed is loaded. */
    fun allLoaded(): Boolean = sounds.value.all { loaded(it.id) }

    /** Deletes every own sound file and the list. */
    suspend fun clear() = mutex.withLock {
        dir.deleteRecursively()
        state.value = emptyList()
        loadedState.value = emptySet()
    }

    /** Loads what is missing and deletes what HA removed, unless an active alarm still names it. */
    suspend fun sync(): AlarmCall<Unit> = mutex.withLock {
        val listed =
            when (val call = repository.sounds()) {
                is AlarmCall.Done -> call.value.filter { AlarmSound.OWN_ID.matches(it.id) }
                is AlarmCall.Refused -> return call
                AlarmCall.Retry -> return AlarmCall.Retry
                AlarmCall.SignedOut -> return AlarmCall.SignedOut
            }
        dir.mkdirs()
        var retry = false
        for (sound in listed.filterNot { loaded(it.id) }) {
            when (val call = repository.soundFile(sound.id, minOf(sound.size, MAX_SIZE))) {
                is AlarmCall.Done -> keep(sound, call.value)
                AlarmCall.Retry -> retry = true
                // Removed meanwhile, or no login: the next sync sees it
                else -> Unit
            }
        }
        val inUse = alarms.load().mapNotNull { (AlarmSound.of(it.content) as? AlarmSound.Own)?.id }
        val keep = listed.map { it.id }.toSet() + inUse
        // Also unfinished downloads (.part) left by a killed process
        val files = keep.map { "$it.ogg" }.toSet() + listFile.name
        dir.listFiles()?.forEach { if (it.name !in files) it.delete() }
        writeList(listed)
        loadedState.value = loadedIds()
        if (retry) AlarmCall.Retry else AlarmCall.Done(Unit)
    }

    /** Keeps [bytes] as [sound]'s file if they are exactly what HA announced and a usable sound. */
    private fun keep(sound: Sound, bytes: ByteArray?) {
        val problem =
            when {
                bytes == null -> "larger than announced"
                sha256(bytes) != sound.sha256 -> "hash"
                (OggOpus.seconds(bytes) ?: Double.MAX_VALUE) > MAX_SECONDS -> "not a short Ogg Opus"
                else -> null
            }
        if (problem != null) {
            // The ID only: names are the user's
            AppLog.w(TAG, "Sound ${sound.id} refused: $problem")
            return
        }
        val part = File(dir, "${sound.id}.part")
        try {
            part.writeBytes(bytes!!)
            if (!part.renameTo(File(dir, "${sound.id}.ogg"))) part.delete()
        } catch (e: IOException) {
            AppLog.w(TAG, "Sound ${sound.id} not saved: ${e.javaClass.simpleName}")
            part.delete()
        }
    }

    private fun loadedIds(): Set<String> =
        dir.listFiles()
            ?.filter { it.extension == "ogg" && loaded(it.nameWithoutExtension) }
            ?.map { it.nameWithoutExtension }
            ?.toSet() ?: emptySet()

    private fun readList(): List<Sound> =
        try {
            ProtocolJson.decodeFromString(LIST, listFile.readText())
        } catch (_: Exception) {
            // Missing or unreadable: the next sync writes it again
            emptyList()
        }

    private fun writeList(sounds: List<Sound>) {
        listFile.writeText(ProtocolJson.encodeToString(LIST, sounds))
        state.value = sounds
    }

    private companion object {
        const val TAG = "SoundStore"
        // spec/openapi.yaml: Sound.size and the integration's limits
        const val MAX_SIZE = 2L * 1024 * 1024
        const val MAX_SECONDS = 60.5
        val LIST = ListSerializer(Sound.serializer())

        fun sha256(bytes: ByteArray) =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
                "%02x".format(it)
            }
    }
}
