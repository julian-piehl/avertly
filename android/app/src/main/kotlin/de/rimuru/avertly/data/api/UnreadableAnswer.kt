package de.rimuru.avertly.data.api

import java.io.IOException
import java.lang.reflect.Type
import okhttp3.ResponseBody
import retrofit2.Converter
import retrofit2.Retrofit

/**
 * An answer that is not what the spec describes, e.g. a captive portal's page or a key of the wrong
 * size: the request failed as if HA was not reached, and is retried like one. Carries no cause,
 * since decoding errors quote the answer and with it tokens or keys.
 */
class UnreadableAnswer : IOException("answer not readable")

/**
 * Turns decoding failures of [inner], including failed checks of the models, into
 * [UnreadableAnswer].
 */
class ReadableAnswers(private val inner: Converter.Factory) : Converter.Factory() {
    override fun responseBodyConverter(
        type: Type,
        annotations: Array<out Annotation>,
        retrofit: Retrofit,
    ): Converter<ResponseBody, *>? {
        val converter = inner.responseBodyConverter(type, annotations, retrofit) ?: return null
        return Converter<ResponseBody, Any?> { body ->
            // SerializationException is an IllegalArgumentException, as are failed require checks
            try {
                converter.convert(body)
            } catch (_: IllegalArgumentException) {
                throw UnreadableAnswer()
            }
        }
    }

    override fun requestBodyConverter(
        type: Type,
        parameterAnnotations: Array<out Annotation>,
        methodAnnotations: Array<out Annotation>,
        retrofit: Retrofit,
    ) = inner.requestBodyConverter(type, parameterAnnotations, methodAnnotations, retrofit)
}
