package de.rimuru.avertly.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import de.rimuru.avertly.R
import de.rimuru.avertly.data.server.HaAddresses
import de.rimuru.avertly.ui.common.Sheet

/**
 * Addresses HA reported after setup, which the app uses only once the user agrees
 * (docs/technical/security.md#transport). Closing it decides nothing. A change of server stands
 * out, since that is what a forged answer would do.
 */
@Composable
internal fun AddressProposalSheet(
    current: HaAddresses,
    proposed: HaAddresses,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
    onClose: () -> Unit,
) {
    Sheet(
        stringResource(R.string.address_proposal_title),
        stringResource(R.string.address_proposal_text),
        stringResource(R.string.later),
        onClose,
    ) { close ->
        listOf(
                Triple(R.string.address_internal, current.internal, proposed.internal),
                Triple(R.string.address_external, current.external, proposed.external),
                Triple(R.string.address_from_link, current.link, proposed.link),
            )
            .filter { (_, now, new) -> now != new }
            .forEach { (label, now, new) -> Change(stringResource(label), now, new) }
        Button(onClick = { close(onAccept) }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.address_proposal_apply))
        }
        OutlinedButton(onClick = { close(onDecline) }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.address_proposal_keep))
        }
    }
}

@Composable
private fun Change(label: String, now: String?, new: String?) {
    val none = stringResource(R.string.address_proposal_none)
    val otherServer = now != null && new != null && host(now) != host(new)
    Column {
        Text(label, style = MaterialTheme.typography.titleSmall)
        Text(
            stringResource(R.string.address_proposal_current, now ?: none),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            stringResource(R.string.address_proposal_new, new ?: none),
            style = MaterialTheme.typography.bodyMedium,
            color =
                if (otherServer) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurface,
        )
        if (otherServer) {
            Text(
                stringResource(R.string.address_proposal_other_server),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

private fun host(url: String) = url.substringAfter("://").substringBefore(':')
