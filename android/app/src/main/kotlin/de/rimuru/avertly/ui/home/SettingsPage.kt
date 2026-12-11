package de.rimuru.avertly.ui.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.rimuru.avertly.BuildConfig
import de.rimuru.avertly.R
import de.rimuru.avertly.ui.common.InfoCard
import de.rimuru.avertly.ui.common.NavigationRow
import de.rimuru.avertly.ui.common.Page
import de.rimuru.avertly.ui.common.rememberPermissions

/** Connection, reliability, account and about: only needed for setup or when something is wrong. */
@Composable
internal fun SettingsPage(viewModel: HomeViewModel, onBack: () -> Unit, open: (Screen) -> Unit) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    val choice by viewModel.choice.collectAsStateWithLifecycle()
    val remote by viewModel.remote.collectAsStateWithLifecycle()
    val signedIn by viewModel.signedIn.collectAsStateWithLifecycle()
    val missing = rememberPermissions().missing
    Page(stringResource(R.string.settings), onBack) {
        InfoCard {
            NavigationRow(
                R.drawable.ic_language,
                stringResource(R.string.section_connection),
                addressText(choice),
            ) {
                open(Screen.CONNECTION)
            }
            NavigationRow(
                R.drawable.ic_shield_with_heart,
                stringResource(R.string.section_reliability),
                if (missing == 0) stringResource(R.string.reliability_ok)
                else pluralStringResource(R.plurals.reliability_missing, missing, missing),
            ) {
                open(Screen.RELIABILITY)
            }
            NavigationRow(
                R.drawable.ic_music_note,
                stringResource(R.string.section_sounds),
                stringResource(R.string.sounds_summary),
            ) {
                open(Screen.SOUNDS)
            }
            NavigationRow(
                R.drawable.ic_account_circle,
                stringResource(R.string.section_account),
                if (signedIn == true)
                    remote.installation?.userName
                        ?: config.haName
                        ?: stringResource(R.string.check_signed_in)
                else stringResource(R.string.account_not_signed_in),
            ) {
                open(Screen.ACCOUNT)
            }
            NavigationRow(
                R.drawable.ic_info,
                stringResource(R.string.section_about),
                stringResource(R.string.version, BuildConfig.VERSION_NAME),
            ) {
                open(Screen.ABOUT)
            }
        }
    }
}
