package de.rimuru.avertly.ui.home

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mikepenz.aboutlibraries.Libs
import de.rimuru.avertly.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The build runs AboutLibraries offline, so a license without a text in android/app/config/licenses
 * would ship empty: docs/technical/development.md#licenses-of-bundled-libraries.
 */
@RunWith(AndroidJUnit4::class)
class LicenseTextsTest {
    @Test
    fun `every bundled library has a license, and every license its full text`() {
        val json =
            ApplicationProvider.getApplicationContext<android.content.Context>()
                .resources
                .openRawResource(R.raw.aboutlibraries)
                .bufferedReader()
                .use { it.readText() }
        val libraries = Libs.Builder().withJson(json).build().libraries
        val missing = libraries.flatMap { library ->
            if (library.licenses.isEmpty()) listOf("${library.uniqueId}: no license")
            else
                library.licenses
                    .filter { it.licenseContent.isNullOrBlank() }
                    .map { "${library.uniqueId}: no text for ${it.hash}" }
        }
        assertEquals(emptyList<String>(), missing)
    }
}
