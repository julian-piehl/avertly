package de.rimuru.avertly.domain.push

import de.rimuru.avertly.data.crypto.EnvelopeCrypto
import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.EndedData
import de.rimuru.avertly.data.protocol.KeyRotationData
import de.rimuru.avertly.data.protocol.Level
import de.rimuru.avertly.data.protocol.PairingData
import de.rimuru.avertly.data.protocol.ProtocolJson
import de.rimuru.avertly.data.protocol.PushMessage
import de.rimuru.avertly.data.state.PushStateStore
import de.rimuru.avertly.di.preferencesStore
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Payload checks and stale-alarm rules from docs/technical/system/protocol.md. */
class PushHandlerTest {
    private val kid = "AAECAwQFBgc"
    private val secret = ByteArray(EnvelopeCrypto.KEY_SIZE) { it.toByte() }
    private var now = 1_765_000_000L
    private val state = MemoryPushState()
    private val handler = PushHandler({ mapOf(kid to secret) }, state, { now })

    private var counter = 0

    private fun tempDir(): File = Files.createTempDirectory("push").toFile()

    private fun id() = "message${counter++}".padEnd(22, 'A')

    private fun alarm(alarmId: String = "alarm1".padEnd(22, 'A'), ts: Long = now) =
        PushMessage.Alarm(
            id(),
            ts,
            AlarmContent(alarmId, "type", Level.EMERGENCY, "Fire alarm", started = ts),
        )

    private fun ended(alarmId: String = "alarm1".padEnd(22, 'A'), ts: Long = now) =
        PushMessage.Ended(id(), ts, EndedData(alarmId))

    private fun envelope(message: PushMessage, key: ByteArray = secret): Map<String, String?> {
        val plaintext =
            ProtocolJson.encodeToString(PushMessage.serializer(), message).encodeToByteArray()
        return mapOf("v" to "1", "kid" to kid, "p" to EnvelopeCrypto.encrypt(kid, key, plaintext))
    }

    private suspend fun handle(message: PushMessage) = handler.handle(envelope(message))

    @Test
    fun `delayed alarm rings with its delay`() = runTest {
        val message = alarm(ts = now - 600)
        assertEquals(PushDecision.Ring(message.data, 600), handle(message))
    }

    @Test
    fun `alarm older than the maximum age only notifies`() = runTest {
        val message = alarm(ts = now - PushHandler.MAX_AGE - 1)
        assertEquals(PushDecision.Notify(message.data, PushHandler.MAX_AGE + 1), handle(message))
    }

    @Test
    fun `small clock skew is accepted, large is rejected`() = runTest {
        assertEquals(
            PushDecision.Ring::class,
            handle(alarm(ts = now + PushHandler.MAX_CLOCK_SKEW))::class,
        )
        assertEquals(
            PushDecision.Ignore("expired"),
            handle(alarm(ts = now + PushHandler.MAX_CLOCK_SKEW + 1)),
        )
    }

    @Test
    fun `messages older than a day are dropped`() = runTest {
        assertEquals(
            PushDecision.Ignore("expired"),
            handle(alarm(ts = now - PushHandler.MAX_MESSAGE_AGE - 1)),
        )
        assertEquals(
            PushDecision.Notify::class,
            handle(alarm(ts = now - PushHandler.MAX_MESSAGE_AGE))::class,
        )
    }

    @Test
    fun `a message replayed any time later is never taken again`() = runTest {
        val stored =
            PushHandler(
                { mapOf(kid to secret) },
                PushStateStore(preferencesStore { File(tempDir(), "push.preferences_pb") }),
                { now },
            )
        // Sent with the clock skew HA may have, so it stays acceptable longest
        val extras = envelope(alarm(ts = now + PushHandler.MAX_CLOCK_SKEW))
        assertEquals(PushDecision.Ring::class, stored.handle(extras)::class)
        val sent = now
        for (later in 0L..PushHandler.MAX_MESSAGE_AGE + 2 * PushHandler.MAX_CLOCK_SKEW step 60) {
            now = sent + later
            assertTrue(stored.handle(extras) is PushDecision.Ignore)
        }
    }

    @Test
    fun `replayed message is ignored`() = runTest {
        val extras = envelope(alarm())
        handler.handle(extras)
        assertEquals(PushDecision.Ignore("replayed"), handler.handle(extras))
    }

    @Test
    fun `ended ends and is accepted when old`() = runTest {
        assertEquals(
            PushDecision.End("x".padEnd(22, 'A')),
            handle(ended("x".padEnd(22, 'A'), ts = now - 3 * 3600)),
        )
    }

    @Test
    fun `alarm arriving after its ended stays silent`() = runTest {
        handle(ended())
        assertEquals(PushDecision.Ignore("already_ended"), handle(alarm()))
    }

    @Test
    fun `envelope errors are ignored with their code`() = runTest {
        val wrongKey = ByteArray(EnvelopeCrypto.KEY_SIZE)
        assertEquals(
            PushDecision.Ignore("auth_failed"),
            handler.handle(envelope(alarm(), wrongKey)),
        )
        assertEquals(
            PushDecision.Ignore("unsupported_version"),
            handler.handle(envelope(alarm()) + ("v" to "2")),
        )
    }

    @Test
    fun `pairing code is passed on and never printed`() = runTest {
        val decision = handle(PushMessage.Pairing(id(), now, PairingData("secret-code")))
        assertEquals("secret-code", (decision as PushDecision.PairingCode).code)
        assertFalse("secret-code" in decision.toString())
        assertFalse("secret-code" in decision.logLine())
        assertFalse("secret-code" in PairingData("secret-code").toString())
    }

    @Test
    fun `unknown payloads are ignored, key rotation is not`() = runTest {
        val unknown = """{"type":"update","id":"${id()}","ts":$now,"data":{}}""".encodeToByteArray()
        val extras =
            mapOf("v" to "1", "kid" to kid, "p" to EnvelopeCrypto.encrypt(kid, secret, unknown))
        assertEquals(PushDecision.Ignore("unsupported_payload"), handler.handle(extras))
        val rotation = PushMessage.KeyRotation(id(), now, KeyRotationData)
        assertEquals(PushDecision.KeyRotation, handle(rotation))
    }
}

private class MemoryPushState : PushState {
    private val seen = mutableSetOf<String>()
    private val ended = mutableSetOf<String>()

    override suspend fun markSeen(id: String, now: Long) = seen.add(id)

    override suspend fun isEnded(alarmId: String, now: Long) = alarmId in ended

    override suspend fun markEnded(alarmId: String, now: Long) {
        ended += alarmId
    }

    override suspend fun markShown(alarmId: String) = error("not used by PushHandler")

    override suspend fun keepShown(active: Set<String>) = error("not used by PushHandler")
}
