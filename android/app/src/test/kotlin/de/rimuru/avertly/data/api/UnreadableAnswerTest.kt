package de.rimuru.avertly.data.api

import de.rimuru.avertly.data.crypto.Base64Url
import de.rimuru.avertly.di.NetworkModule
import java.io.IOException
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Retrofit

/**
 * Answers that are not the API's count as failed requests: docs/technical/security.md#transport.
 */
class UnreadableAnswerTest {
    private val server = MockWebServer().apply { start() }
    private val api =
        Retrofit.Builder()
            .baseUrl(server.url("/"))
            .addConverterFactory(NetworkModule.converter)
            .build()
            .create(AvertlyApi::class.java)

    @After fun stop() = server.close()

    private fun answer(body: String) = server.enqueue(MockResponse.Builder().body(body).build())

    private fun key(bytes: Int) =
        """{"kid":"${Base64Url.encode(ByteArray(8))}","key":"${Base64Url.encode(ByteArray(bytes) { 7 })}"}"""

    private suspend fun failure() = runCatching { api.newKey("installation") }.exceptionOrNull()

    @Test
    fun `a page that is not the API's is a failed request`() = runTest {
        answer("<html>Sign in to the Wi-Fi</html>")
        assertTrue(failure() is IOException)
    }

    @Test
    fun `a key of the wrong size is never taken and its bytes never reported`() = runTest {
        answer(key(16))
        val error = failure()
        assertTrue(error is IOException)
        assertFalse(Base64Url.encode(ByteArray(16) { 7 }) in error!!.stackTraceToString())
    }

    @Test
    fun `a key of the protocol's size is taken`() = runTest {
        answer(key(32))
        assertEquals(32, api.newKey("installation").decoded.secret.size)
    }
}
