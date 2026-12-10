package de.rimuru.avertly.data.api

import androidx.test.ext.junit.runners.AndroidJUnit4
import de.rimuru.avertly.data.protocol.KeyState
import de.rimuru.avertly.data.server.Address
import de.rimuru.avertly.data.server.AddressReason
import de.rimuru.avertly.data.server.AddressSource
import de.rimuru.avertly.di.NetworkModule
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Retrofit

/** Interceptors fail requests, never the app: OkHttp ends the process for anything else. */
@RunWith(AndroidJUnit4::class)
class InterceptorTest {
    private val server = MockWebServer().apply { start() }

    @After fun stop() = server.close()

    @Test
    fun `an unexpected error while choosing the address only fails the request`() = runTest {
        val broken =
            object : AddressSource {
                override suspend fun candidates(): List<Address> = error("broken")

                override suspend fun httpAllowed(base: String) = true
            }
        val client =
            OkHttpClient.Builder().addInterceptor(CurrentAddressInterceptor(broken)).build()
        val api =
            Retrofit.Builder()
                .baseUrl(server.url("/"))
                .client(client)
                .addConverterFactory(NetworkModule.converter)
                .build()
                .create(AvertlyApi::class.java)
        var uncaught: Throwable? = null
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> uncaught = e }
        try {
            val error = runCatching { api.keyState("installation") }.exceptionOrNull()
            client.dispatcher.executorService.apply {
                shutdown()
                awaitTermination(5, TimeUnit.SECONDS)
            }
            assertTrue(error is IOException)
            assertNull(uncaught)
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(previous)
        }
    }

    /** What the interceptor reported as answered, and what failed before it. */
    private val answered = mutableListOf<Pair<String, List<String>>>()

    private fun api(vararg bases: String): AvertlyApi {
        val addresses =
            object : AddressSource {
                override suspend fun candidates() = bases.map { Address(it, AddressReason.HOME) }

                override suspend fun httpAllowed(base: String) = true

                override fun answered(address: Address, failedBefore: List<Address>) {
                    answered += address.base to failedBefore.map { it.base }
                }
            }
        // Without OkHttp's own retry, so only the interceptor decides
        val client =
            OkHttpClient.Builder()
                .retryOnConnectionFailure(false)
                .addInterceptor(CurrentAddressInterceptor(addresses))
                .build()
        return Retrofit.Builder()
            .baseUrl(server.url("/"))
            .client(client)
            .addConverterFactory(NetworkModule.converter)
            .build()
            .create(AvertlyApi::class.java)
    }

    private val reached = "http://${server.hostName}:${server.port}"

    // Nothing listens on port 1, so the connection is refused before anything is sent
    private val unreachable = "http://127.0.0.1:1"

    @Test
    fun `an address that cannot be reached moves on to the next`() = runTest {
        server.enqueue(MockResponse.Builder().body("""{"kid":null,"renew":true}""").build())
        assertEquals(KeyState(null, true), api(unreachable, reached).keyState("installation"))
        assertEquals(1, server.requestCount)
        // So the app shows the address that works, not the one it tried first
        assertEquals(listOf(reached to listOf(unreachable)), answered)
    }

    @Test
    fun `a request that may have reached HA is not sent to the next address`() = runTest {
        val other = MockWebServer().apply { start() }
        try {
            // HA read the request, then the connection broke: the pairing may have been sent
            server.enqueue(
                MockResponse.Builder().onResponseStart(SocketEffect.CloseSocket()).build()
            )
            val error = runCatching {
                api(reached, "http://${other.hostName}:${other.port}").requestPairing("i")
            }
                .exceptionOrNull()
            assertTrue(error is IOException)
            assertEquals(0, other.requestCount)
        } finally {
            other.close()
        }
    }
}
