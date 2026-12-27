package de.rimuru.avertly

import kotlin.coroutines.cancellation.CancellationException

/**
 * Like [runCatching] for coroutines: a failure becomes the result, but a cancelled coroutine stays
 * cancelled instead of carrying on with a failure.
 */
inline fun <T> attempt(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
