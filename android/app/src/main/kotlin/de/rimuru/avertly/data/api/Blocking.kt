package de.rimuru.avertly.data.api

import de.rimuru.avertly.data.report.AppLog
import java.io.IOException
import kotlinx.coroutines.runBlocking

/**
 * Runs [block] inside an OkHttp interceptor. OkHttp hands only an IOException to the caller;
 * anything else it rethrows on its own thread, which ends the process and a ringing alarm with it.
 */
fun <T> blockingInInterceptor(block: suspend () -> T): T =
    try {
        runBlocking { block() }
    } catch (e: IOException) {
        throw e
    } catch (e: Exception) {
        // Only the type: messages may quote addresses or answers
        AppLog.w("Http", "Request failed: ${e::class.qualifiedName}")
        throw IOException("request failed: ${e::class.simpleName}")
    }
