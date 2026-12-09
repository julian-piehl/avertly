package de.rimuru.avertly.data.keys

import org.junit.Assert.assertFalse
import org.junit.Test

class InstallationKeyTest {
    @Test
    fun `the secret is never printed`() {
        val key = InstallationKey("kidkidkidki", ByteArray(32) { 42 })
        assertFalse(key.secret.contentToString() in key.toString())
        assertFalse("42" in key.toString())
    }
}
