package de.rimuru.avertly.data.protocol

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

// A newer HA may send values this app does not know yet. They must not fail the whole message, or
// an alarm could get lost; see docs/technical/development/releases.md.

/** An enum value as the protocol writes it. */
interface WireValue {
    val wire: String
}

/**
 * Reads a [Level]; an unknown one is [Level.EMERGENCY], so an alarm from a newer HA still rings.
 */
object LevelSerializer : KSerializer<Level> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("de.rimuru.avertly.Level", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: Level) = encoder.encodeString(value.wire)

    override fun deserialize(decoder: Decoder): Level =
        decoder.decodeString().let { wire -> Level.entries.find { it.wire == wire } }
            ?: Level.EMERGENCY
}

/** Reads an [EndReason]; an unknown one is null, as if HA had not said. */
object EndReasonSerializer : KSerializer<EndReason?> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("de.rimuru.avertly.EndReason", PrimitiveKind.STRING)

    // encodeNull is experimental, but the only way to write null from a nullable serializer
    @OptIn(ExperimentalSerializationApi::class)
    override fun serialize(encoder: Encoder, value: EndReason?) =
        if (value == null) encoder.encodeNull() else encoder.encodeString(value.wire)

    override fun deserialize(decoder: Decoder): EndReason? =
        decoder.decodeString().let { wire -> EndReason.entries.find { it.wire == wire } }
}
