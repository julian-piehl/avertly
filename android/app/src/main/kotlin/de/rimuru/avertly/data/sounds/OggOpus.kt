package de.rimuru.avertly.data.sounds

/**
 * Checks that a file is what the integration makes of every upload: one mono Ogg Opus stream (RFC
 * 3533, RFC 7845). Walks every page, so nothing else can hide before, between or after them.
 */
object OggOpus {
    private const val RATE = 48_000.0
    private const val HEADER = 27

    /** Its length in seconds, or null if it is not a single mono Ogg Opus stream. */
    fun seconds(bytes: ByteArray): Double? {
        var offset = 0
        var serial: Int? = null
        var granule = 0L
        while (offset < bytes.size) {
            if (bytes.size < offset + HEADER) return null
            if (
                String(bytes, offset, 4, Charsets.US_ASCII) != "OggS" ||
                    bytes[offset + 4] != 0.toByte()
            )
                return null
            val pageSerial = int32(bytes, offset + 14)
            // One logical stream only, so a second one cannot ride along
            if (serial != null && pageSerial != serial) return null
            serial = pageSerial
            granule = int64(bytes, offset + 6)
            val segments = bytes[offset + 26].toInt() and 0xFF
            val body = offset + HEADER + segments
            if (bytes.size < body) return null
            offset =
                body + (0 until segments).sumOf { bytes[offset + HEADER + it].toInt() and 0xFF }
        }
        if (offset != bytes.size || serial == null) return null
        // The first packet is the identification header: magic, version, channels, pre-skip
        val first = HEADER + (bytes[26].toInt() and 0xFF)
        if (bytes.size < first + 12 || String(bytes, first, 8, Charsets.US_ASCII) != "OpusHead")
            return null
        if (bytes[first + 9] != 1.toByte()) return null
        val preSkip =
            (bytes[first + 10].toInt() and 0xFF) or ((bytes[first + 11].toInt() and 0xFF) shl 8)
        // A negative position, e.g. -1 for "none" on the last page, is no length
        if (granule <= preSkip) return null
        return (granule - preSkip) / RATE
    }

    private fun int32(bytes: ByteArray, at: Int) =
        (0 until 4).fold(0) { value, i -> value or ((bytes[at + i].toInt() and 0xFF) shl (8 * i)) }

    private fun int64(bytes: ByteArray, at: Int) =
        (0 until 8).fold(0L) { value, i ->
            value or ((bytes[at + i].toLong() and 0xFF) shl (8 * i))
        }
}
