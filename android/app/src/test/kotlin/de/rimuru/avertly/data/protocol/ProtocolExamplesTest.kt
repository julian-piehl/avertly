package de.rimuru.avertly.data.protocol

import java.io.File
import kotlin.reflect.KClass
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized

/**
 * Models against spec/fixtures/examples.json, which the Python tests validate against the spec.
 * Strict parsing plus re-encoding catches missing, extra and renamed fields. The examples of older
 * versions in spec/fixtures/compat/ must still be read as the app reads
 * (docs/technical/development/releases.md).
 */
@RunWith(Parameterized::class)
class ProtocolExamplesTest(
    private val name: String,
    private val schema: String,
    private val value: JsonElement,
    private val old: Boolean,
) {

    @Test
    fun roundTrip() {
        val serializer = checkNotNull(serializers[schema]) { "No model for schema $schema ($name)" }
        if (old) {
            assertNotNull(ProtocolJson.decodeFromJsonElement(serializer, value))
            return
        }
        val decoded = strict.decodeFromJsonElement(serializer, value)
        pushTypes[schema]?.let { assertTrue("$name decodes to $it", it.isInstance(decoded)) }
        assertEquals(value, strict.encodeToJsonElement(serializer, decoded))
    }

    companion object {
        private val strict = Json

        @Suppress("UNCHECKED_CAST")
        private val serializers: Map<String, KSerializer<Any>> =
            mapOf(
                    "InstallationRegistration" to InstallationRegistration.serializer(),
                    "Installation" to Installation.serializer(),
                    "Versions" to Versions.serializer(),
                    "PairingConfirmation" to PairingConfirmation.serializer(),
                    "Key" to InstallationKey.serializer(),
                    "KeyState" to KeyState.serializer(),
                    "KeyConfirmation" to KeyConfirmation.serializer(),
                    "SelfTestReport" to SelfTestReport.serializer(),
                    "Report" to Report.serializer(),
                    "CrashReport" to CrashReport.serializer(),
                    "Alarm" to Alarm.serializer(),
                    "AlarmList" to AlarmList.serializer(),
                    "StatusReport" to StatusReport.serializer(),
                    "EndRequest" to EndRequest.serializer(),
                    "TestAlarmRequest" to TestAlarmRequest.serializer(),
                    "Error" to ApiError.serializer(),
                    "PushEnvelope" to PushEnvelope.serializer(),
                    "PushPayload" to PushMessage.serializer(),
                    "AlarmMessage" to PushMessage.serializer(),
                    "EndedMessage" to PushMessage.serializer(),
                    "KeyRotationMessage" to PushMessage.serializer(),
                    "PairingMessage" to PushMessage.serializer(),
                    "AcknowledgedMessage" to PushMessage.serializer(),
                    "SoundsChangedMessage" to PushMessage.serializer(),
                    "CheckMessage" to PushMessage.serializer(),
                    "SoundList" to SoundList.serializer(),
                )
                .mapValues { it.value as KSerializer<Any> }

        private val pushTypes: Map<String, KClass<*>> =
            mapOf(
                "AlarmMessage" to PushMessage.Alarm::class,
                "EndedMessage" to PushMessage.Ended::class,
                "KeyRotationMessage" to PushMessage.KeyRotation::class,
                "PairingMessage" to PushMessage.Pairing::class,
                "AcknowledgedMessage" to PushMessage.Acknowledged::class,
                "SoundsChangedMessage" to PushMessage.SoundsChanged::class,
                "CheckMessage" to PushMessage.Check::class,
            )

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun examples(): List<Array<Any>> {
            val examples = examples("examples.json", "", old = false)
            val oldExamples =
                ProtocolExamplesTest::class
                    .java
                    .classLoader
                    ?.getResource("compat")
                    ?.let { File(it.toURI()).listFiles() }
                    .orEmpty()
                    .sortedBy { it.name }
                    .flatMap {
                        examples("compat/${it.name}/examples.json", "${it.name}_", old = true)
                    }
            val payloads =
                fixture("envelope.json")
                    .getValue("vectors")
                    .jsonArray
                    .map { it.jsonObject }
                    .filter { it.string("expect") == "ok" }
                    .map {
                        arrayOf<Any>(
                            "vector_${it.string("name")}",
                            "PushPayload",
                            Json.parseToJsonElement(it.string("plaintext")),
                            false,
                        )
                    }
            return examples + payloads + oldExamples
        }

        private fun examples(file: String, prefix: String, old: Boolean) =
            fixture(file).getValue("examples").jsonArray.map {
                val example = it.jsonObject
                arrayOf<Any>(
                    prefix + example.string("name"),
                    example.string("schema"),
                    example.getValue("value"),
                    old,
                )
            }

        private fun fixture(file: String): JsonObject {
            val text =
                checkNotNull(ProtocolExamplesTest::class.java.classLoader?.getResource(file))
                    .readText()
            return Json.parseToJsonElement(text).jsonObject
        }

        private fun JsonObject.string(key: String) = getValue(key).jsonPrimitive.content
    }
}
