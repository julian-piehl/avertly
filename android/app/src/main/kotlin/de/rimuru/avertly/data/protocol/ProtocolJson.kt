package de.rimuru.avertly.data.protocol

import kotlinx.serialization.json.Json

/** Tolerates unknown fields, so optional protocol additions stay backward compatible. */
val ProtocolJson = Json { ignoreUnknownKeys = true }
