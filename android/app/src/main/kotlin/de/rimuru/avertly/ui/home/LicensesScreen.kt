package de.rimuru.avertly.ui.home

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import com.mikepenz.aboutlibraries.ui.compose.LibraryDefaults
import com.mikepenz.aboutlibraries.ui.compose.android.produceLibraries
import com.mikepenz.aboutlibraries.ui.compose.m3.LibrariesContainer
import com.mikepenz.aboutlibraries.ui.compose.m3.style.m3VariantTextStyles
import com.mikepenz.aboutlibraries.ui.compose.variant.LibraryActionMode
import com.mikepenz.aboutlibraries.ui.compose.variant.LibraryDetailMode
import de.rimuru.avertly.R
import de.rimuru.avertly.ui.common.PageScaffold

/**
 * Every bundled library and the icons, generated at build time; a tap opens the full license text
 * in a sheet. Colors come from the app's theme.
 */
@Composable
fun LicensesScreen(onBack: () -> Unit) {
    val libraries by produceLibraries(R.raw.aboutlibraries)
    PageScaffold(stringResource(R.string.about_libraries), onBack) { padding ->
        LibrariesContainer(
            libraries,
            Modifier.fillMaxSize()
                .padding(top = padding.calculateTopPadding())
                .consumeWindowInsets(padding),
            // The list scrolls under the gesture bar instead of stopping above it
            contentPadding = PaddingValues(bottom = padding.calculateBottomPadding()),
            detailMode = LibraryDetailMode.Sheet,
            actionMode = LibraryActionMode.Chips,
            variantTextStyles = sheetTextStyles(),
        )
    }
}

/** The sheet's sizes as in the Companion app: a large, centered title, readable centered text. */
@Composable
private fun sheetTextStyles() =
    MaterialTheme.typography.let {
        LibraryDefaults.m3VariantTextStyles(
            sheetTitleTextStyle = it.headlineLarge.copy(textAlign = TextAlign.Center),
            sheetMetaTextStyle = it.bodyLarge,
            sheetBodyTextStyle = it.bodyLarge.copy(textAlign = TextAlign.Center),
        )
    }
