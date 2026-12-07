package de.rimuru.avertly.data.api

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The token only goes to paths on HA itself (docs/technical/security.md#tokens-app). */
class HaPathTest {
    @Test
    fun `only plain paths below api are accepted`() {
        assertTrue(isHaPath("/api/image/serve/4ec7b0ffa1f84b6c95cd5c1e1e5e7f5a/512x512"))
        listOf(
                "https://evil.example/api/x",
                "//evil.example/api/x",
                "/api//evil.example",
                "/api/../auth/token",
                "/local/picture.png",
                "/api/x?y=1",
                "api/image",
            )
            .forEach { assertFalse(it, isHaPath(it)) }
    }
}
