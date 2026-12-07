package de.rimuru.avertly.data.keys

import org.junit.Assert.assertFalse
import org.junit.Test

class InstallationKeyTest {
    @Test
    fun `the secret is never printed`() {
        val key = InstallationKey("kid", "secret".encodeToByteArray())
        assertFalse(key.secret.contentToString() in key.toString())
        assertFalse("secret" in key.toString().substringAfter("secret="))
    }
}
