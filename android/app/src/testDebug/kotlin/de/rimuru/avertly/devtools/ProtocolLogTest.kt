package de.rimuru.avertly.devtools

import androidx.test.ext.junit.runners.AndroidJUnit4
import de.rimuru.avertly.data.api.AvertlyApi
import de.rimuru.avertly.data.protocol.AlarmStatus
import de.rimuru.avertly.data.protocol.PairingConfirmation
import de.rimuru.avertly.data.protocol.StatusReport
import de.rimuru.avertly.di.NetworkModule
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Retrofit

/** The development build's protocol: docs/technical/development/dev-app.md. */
@RunWith(AndroidJUnit4::class)
class ProtocolLogTest {
    private val log = ProtocolLog()
    private val server = MockWebServer().apply { start() }

    @After fun stop() = server.close()

    private val api =
        Retrofit.Builder()
            .baseUrl(server.url("/api/avertly/"))
            .client(OkHttpClient.Builder().addInterceptor(ProtocolInterceptor(log)).build())
            .addConverterFactory(NetworkModule.converter)
            .build()
            .create(AvertlyApi::class.java)

    @Test
    fun `keys and pairing codes are hidden wherever they are, the rest stays`() {
        val shown =
            ProtocolLog.redacted(
                """{"kid":"k1","key":"secret-key","data":{"code":"123456","list":[{"key":"x"}]}}"""
            )
        assertFalse("secret-key" in shown || "123456" in shown || "\"x\"" in shown)
        assertTrue("\"k1\"" in shown)
        assertEquals(3, Regex(ProtocolLog.HIDDEN).findAll(shown).count())
    }

    @Test
    fun `a body that is not JSON, like one cut off, is not shown`() {
        val shown = ProtocolLog.redacted("""{"kid":"k1","key":"secret-ke""")

        assertFalse("secret" in shown)
    }

    @Test
    fun `steps of one alarm join its trace, others start their own`() {
        log.add(TraceKind.ALARM, "a1", "push received", at = 1_000)
        log.add(TraceKind.PUSH, null, "key rotation", at = 1_100)
        log.add(TraceKind.ALARM, "a1", "ringing", at = 1_250)
        log.step("a2", "ringing")

        val (rotation, alarm) = log.traces.value
        assertEquals(listOf(0L, 250L), alarm.steps.map { it.offsetMillis })
        assertEquals(TraceKind.PUSH, rotation.kind)
        assertEquals(2, log.traces.value.size)
    }

    @Test
    fun `a long alarm keeps its first and latest steps, the protocol its latest traces`() {
        repeat(ProtocolLog.MAX_STEPS + 5) { log.add(TraceKind.ALARM, "a1", "step $it") }
        val steps = log.traces.value.single().steps
        assertEquals(ProtocolLog.MAX_STEPS, steps.size)
        assertEquals("step 0", steps.first().label)
        assertEquals("step ${ProtocolLog.MAX_STEPS + 4}", steps.last().label)

        repeat(ProtocolLog.MAX_TRACES) { log.add(TraceKind.CALL, null, "call $it") }
        assertEquals(ProtocolLog.MAX_TRACES, log.traces.value.size)
        assertFalse(log.traces.value.any { it.key == "a1" })
    }

    @Test
    fun `a call records status and bodies, with the new key hidden`() = runTest {
        server.enqueue(
            MockResponse.Builder()
                .addHeader("Content-Type", "application/json")
                .body("""{"kid":"k2","key":"secret-key"}""")
                .build()
        )
        // Recorded as received, whether the app can use it or not
        try {
            api.newKey("i1")
        } catch (_: Exception) {}
        val step = log.traces.value.single().steps.single()
        assertTrue(step.label.startsWith("POST installations/i1/key → 200"))
        assertTrue("\"k2\"" in step.body!!)
        assertFalse("secret-key" in step.body)
    }

    @Test
    fun `a call on an alarm joins its trace, and the pairing code it sends is hidden`() = runTest {
        log.add(TraceKind.ALARM, "a1", "push received")
        server.enqueue(MockResponse.Builder().code(204).build())
        api.reportStatus("a1", StatusReport("i1", AlarmStatus.DISPLAYED, 0))
        server.enqueue(MockResponse.Builder().code(400).build())
        // Refused, which is recorded too
        try {
            api.confirmPairing("i1", PairingConfirmation("123456"))
        } catch (_: Exception) {}

        val (pairing, alarm) = log.traces.value
        assertEquals(2, alarm.steps.size)
        assertFalse("123456" in pairing.steps.single().body!!)
    }
}
