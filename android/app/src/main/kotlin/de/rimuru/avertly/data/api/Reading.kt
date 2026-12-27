package de.rimuru.avertly.data.api

import java.io.ByteArrayOutputStream
import java.io.InputStream

/**
 * At most [limit] bytes, so an answer from a server cannot fill the memory; InputStream.readNBytes
 * needs API 33.
 */
fun InputStream.readAtMost(limit: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (out.size() < limit) {
        val read = read(buffer, 0, minOf(buffer.size, limit - out.size()))
        if (read < 0) break
        out.write(buffer, 0, read)
    }
    return out.toByteArray()
}

/** All of it, or null if it is longer than [limit]; reads no more than one byte past it. */
fun InputStream.readWithin(limit: Int): ByteArray? =
    readAtMost(limit + 1).takeIf { it.size <= limit }
