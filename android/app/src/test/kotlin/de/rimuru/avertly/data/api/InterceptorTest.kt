package de.rimuru.avertly.data.api

import androidx.test.ext.junit.runners.AndroidJUnit4
import de.rimuru.avertly.data.server.Address
import de.rimuru.avertly.data.server.AddressSource
import de.rimuru.avertly.di.NetworkModule
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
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
                override suspend fun current(): Address = error("broken")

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
}
