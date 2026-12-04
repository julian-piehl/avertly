package de.rimuru.avertly.data.crypto

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/** Envelope crypto against the shared vectors in spec/fixtures/. */
@RunWith(Parameterized::class)
class EnvelopeCryptoTest(
    @Suppress("unused") private val name: String,
    private val vector: JsonObject,
) {
    private val expect = vector.string("expect")
    private val envelope =
        vector.getValue("envelope").jsonObject.mapValues { it.value.jsonPrimitive.content }
    private val keys =
        vector.getValue("keys").jsonArray.associate {
            it.jsonObject.string("kid") to Base64Url.decode(it.jsonObject.string("key"))
        }

    @Test
    fun decrypt() {
        if (expect == "ok") {
            assertArrayEquals(
                vector.string("plaintext").toByteArray(),
                EnvelopeCrypto.decrypt(envelope, keys),
            )
        } else {
            val error =
                assertThrows(EnvelopeException::class.java) {
                    EnvelopeCrypto.decrypt(envelope, keys)
                }
            assertEquals(expect, error.error.code)
        }
    }

    @Test
    fun encrypt() {
        if (expect != "ok") return
        val kid = envelope.getValue("kid")
        val p =
            EnvelopeCrypto.encrypt(
                kid,
                keys.getValue(kid),
                vector.string("plaintext").toByteArray(),
                Base64Url.decode(vector.string("nonce")),
            )
        assertEquals(envelope["p"], p)
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun vectors(): List<Array<Any>> {
            val text = checkNotNull(javaClass.classLoader?.getResource("envelope.json")).readText()
            return Json.parseToJsonElement(text).jsonObject.getValue("vectors").jsonArray.map {
                arrayOf(it.jsonObject.string("name"), it.jsonObject)
            }
        }

        private fun JsonObject.string(key: String) = getValue(key).jsonPrimitive.content
    }
}
