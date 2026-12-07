package de.rimuru.avertly.ui.home

import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.mikepenz.aboutlibraries.ui.compose.android.produceLibraries
import com.mikepenz.aboutlibraries.ui.compose.m3.LibrariesContainer
import de.rimuru.avertly.R
import de.rimuru.avertly.ui.common.PageScaffold

/** Every bundled library and the icons with their license texts, generated at build time. */
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val libraries by produceLibraries(R.raw.aboutlibraries)
    PageScaffold(stringResource(R.string.about_libraries), onBack) { padding ->
        LibrariesContainer(
            libraries,
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
        )
    }
}
