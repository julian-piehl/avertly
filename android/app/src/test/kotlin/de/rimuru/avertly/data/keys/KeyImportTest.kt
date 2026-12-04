package de.rimuru.avertly.data.keys

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeyImportTest {
    // Same key and kid as spec/fixtures/examples.json
    private val kid = "AAECAwQFBgc"
    private val key = "AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8"

    @Test
    fun `valid export with surrounding whitespace`() {
        val imported = KeyImport.parse("  avk1.$kid.$key\n")!!
        assertEquals(kid, imported.kid)
        assertArrayEquals(ByteArray(32) { it.toByte() }, imported.secret)
    }

    @Test
    fun `invalid exports`() {
        listOf(
                "avk2.$kid.$key",
                "avk1.$kid",
                "avk1.$kid.$key.extra",
                "avk1.${kid.dropLast(1)}.$key",
                "avk1.$kid.${key.dropLast(1)}",
                "avk1.$kid.${key.replace('A', '+')}",
                "",
            )
            .forEach { assertNull(it, KeyImport.parse(it)) }
    }

    @Test
    fun `secret is not printed`() {
        assertEquals(false, KeyImport.parse("avk1.$kid.$key").toString().contains(key))
    }
}
