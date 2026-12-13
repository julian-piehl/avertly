package de.rimuru.avertly.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.rimuru.avertly.R
import de.rimuru.avertly.data.server.CompanionApp
import de.rimuru.avertly.ui.common.CheckRow
import de.rimuru.avertly.ui.common.CheckState
import de.rimuru.avertly.ui.common.ConfirmSheet
import de.rimuru.avertly.ui.common.InfoCard
import de.rimuru.avertly.ui.common.OpensElsewhere
import de.rimuru.avertly.ui.common.Page
import de.rimuru.avertly.ui.common.ValueRow
import de.rimuru.avertly.ui.setup.Step

@Composable
internal fun AccountPage(viewModel: HomeViewModel, onBack: () -> Unit, fixStep: (Step) -> Unit) {
    val context = LocalContext.current
    val config by viewModel.config.collectAsStateWithLifecycle()
    val signedIn by viewModel.signedIn.collectAsStateWithLifecycle()
    val remote by viewModel.remote.collectAsStateWithLifecycle()
    val companion = remember { CompanionApp.installedPackage(context) }
    var confirmSignOut by remember { mutableStateOf(false) }
    val signOut by viewModel.signOutState.collectAsStateWithLifecycle()
    val installation = remote.installation
    // Without a login, the phone cannot be removed in HA: only the data here is reset
    val resetOnly = signedIn == false
    Page(stringResource(R.string.section_account), onBack) {
        InfoCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val picture by viewModel.picture.collectAsStateWithLifecycle()
                picture?.let {
                    androidx.compose.foundation.Image(
                        it.asImageBitmap(),
                        null,
                        Modifier.size(56.dp).clip(CircleShape),
                        contentScale = ContentScale.Crop,
                    )
                }
                    ?: Icon(
                        painterResource(R.drawable.ic_account_circle),
                        null,
                        Modifier.size(56.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    // HA's last answer still tells whose account it is after the login was lost
                    Text(
                        installation?.userName
                            ?: stringResource(
                                if (signedIn == true) R.string.check_signed_in
                                else R.string.account_not_signed_in
                            ),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    config.haName?.let {
                        Text(
                            stringResource(R.string.account_on_server, it),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (signedIn == true && companion != null) {
                OutlinedButton(
                    onClick = {
                        context.startActivity(
                            CompanionApp.openIntent(companion, config.serverName, "/profile")
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    OpensElsewhere(stringResource(R.string.account_profile))
                }
            }
        }
        // Like the problem on the status card
        if (signedIn == false) {
            InfoCard(color = MaterialTheme.colorScheme.errorContainer) {
                CheckRow(
                    CheckState.FAILED,
                    stringResource(R.string.error_signed_out),
                    stringResource(R.string.account_signed_out_detail),
                    stringResource(R.string.setup_login_button),
                ) {
                    fixStep(Step.LOGIN)
                }
            }
        }
        if (signedIn == true) {
            InfoCard {
                ValueRow(
                    stringResource(R.string.account_companion_device),
                    installation?.companionDeviceName
                        ?: when {
                            remote.checking -> stringResource(R.string.status_checking)
                            remote.paired == false -> stringResource(R.string.check_paired_no)
                            else -> "-"
                        },
                )
                ValueRow(stringResource(R.string.account_this_phone), installation?.name ?: "-")
            }
        }
        OutlinedButton(onClick = { confirmSignOut = true }, modifier = Modifier.fillMaxWidth()) {
            Icon(
                painterResource(R.drawable.ic_logout),
                null,
                Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.size(8.dp))
            Text(
                stringResource(if (resetOnly) R.string.reset_only else R.string.sign_out),
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
    if (confirmSignOut) {
        // Stays open while HA is asked; the app returns to setup once signed out
        val notRemoved = signOut == SignOutState.NOT_REMOVED
        val title = stringResource(if (resetOnly) R.string.reset_only else R.string.sign_out)
        ConfirmSheet(
            title,
            stringResource(
                when {
                    resetOnly -> R.string.reset_only_text
                    notRemoved -> R.string.sign_out_not_removed
                    else -> R.string.sign_out_text
                }
            ),
            if (notRemoved && !resetOnly) stringResource(R.string.sign_out_anyway) else title,
            {
                viewModel.cancelSignOut()
                confirmSignOut = false
            },
            destructive = true,
            busy = signOut == SignOutState.WORKING,
            closeOnConfirm = false,
            warning = stringResource(R.string.sign_out_deletes),
        ) {
            viewModel.signOut(anyway = notRemoved || resetOnly)
        }
    }
}
