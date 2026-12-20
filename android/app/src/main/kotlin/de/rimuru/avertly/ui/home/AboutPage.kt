package de.rimuru.avertly.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.rimuru.avertly.BuildConfig
import de.rimuru.avertly.R
import de.rimuru.avertly.ui.common.InfoCard
import de.rimuru.avertly.ui.common.NavigationRow
import de.rimuru.avertly.ui.common.Page
import de.rimuru.avertly.ui.common.ValueRow
import de.rimuru.avertly.ui.common.openUrl

@Composable
internal fun AboutPage(viewModel: HomeViewModel, onBack: () -> Unit, open: (Screen) -> Unit) {
    val context = LocalContext.current
    CatPeek { onVersionTap, cat ->
        Page(stringResource(R.string.section_about), onBack) {
            InfoCard {
                ValueRow(
                    stringResource(R.string.about_version),
                    "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    cat,
                    onClick = onVersionTap,
                )
                HorizontalDivider()
                NavigationRow(
                    R.drawable.ic_bug_report,
                    stringResource(R.string.report_title),
                    stringResource(R.string.report_row),
                ) {
                    open(Screen.REPORT)
                }
            }
            InfoCard {
                NavigationRow(
                    R.drawable.ic_code,
                    stringResource(R.string.about_source),
                    BuildConfig.SOURCE_URL.substringAfter("://"),
                ) {
                    openUrl(context, BuildConfig.SOURCE_URL)
                }
                HorizontalDivider()
                NavigationRow(
                    R.drawable.ic_license,
                    stringResource(R.string.about_license),
                    GPL_NAME,
                ) {
                    openUrl(context, "${BuildConfig.SOURCE_URL}/blob/HEAD/LICENSE")
                }
                HorizontalDivider()
                NavigationRow(
                    R.drawable.ic_info,
                    stringResource(R.string.about_libraries),
                    stringResource(R.string.about_libraries_text),
                ) {
                    open(Screen.LICENSES)
                }
            }
            // The GPL's "Appropriate Legal Notices": copyright, no warranty, the license
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(R.string.about_copyright),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    stringResource(R.string.about_license_text),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private const val GPL_NAME = "GNU GPL v3"
