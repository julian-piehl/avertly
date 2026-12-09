package de.rimuru.avertly.ui.home

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import de.rimuru.avertly.R
import de.rimuru.avertly.ui.common.InfoCard
import de.rimuru.avertly.ui.common.Page
import de.rimuru.avertly.ui.common.PermissionChecklist

@Composable
internal fun ReliabilityPage(viewModel: HomeViewModel, onBack: () -> Unit) {
    val testTitle = stringResource(R.string.test_alarm_title)
    val testText = stringResource(R.string.test_alarm_text)
    Page(stringResource(R.string.section_reliability), onBack) {
        Text(
            stringResource(R.string.setup_permissions_text),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        InfoCard { PermissionChecklist() }
        OutlinedButton(
            onClick = { viewModel.testLocally(testTitle, testText) },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.test_alarm_local))
        }
        Text(
            stringResource(R.string.test_alarm_local_text),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
