package de.rimuru.avertly.ui.home

import android.app.LocaleManager
import android.os.Build
import android.os.LocaleList
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.rimuru.avertly.BuildConfig
import de.rimuru.avertly.R
import de.rimuru.avertly.data.server.AddressPolicy
import de.rimuru.avertly.ui.common.ChoiceRow
import de.rimuru.avertly.ui.common.InfoCard
import de.rimuru.avertly.ui.common.NavigationRow
import de.rimuru.avertly.ui.common.Page
import de.rimuru.avertly.ui.common.Sheet
import de.rimuru.avertly.ui.common.rememberPermissions
import java.util.Locale

/** Connection, reliability, account and about: only needed for setup or when something is wrong. */
@Composable
internal fun SettingsPage(viewModel: HomeViewModel, onBack: () -> Unit, open: (Screen) -> Unit) {
    val config by viewModel.config.collectAsStateWithLifecycle()
    val choice by viewModel.choice.collectAsStateWithLifecycle()
    val remote by viewModel.remote.collectAsStateWithLifecycle()
    val signedIn by viewModel.signedIn.collectAsStateWithLifecycle()
    val missing = rememberPermissions(AddressPolicy.needsLocalNetwork(config)).missing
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
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) LanguageRow()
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

/**
 * The app's language (Android 13+). The choice goes to Android's per-app language setting, which
 * shows the same choice; older Android has none, so the app follows the device there.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun LanguageRow() {
    val context = LocalContext.current
    val locales = remember { context.getSystemService(LocaleManager::class.java) }
    // Android restarts the screen after a change, with a new configuration
    val chosen = remember(LocalConfiguration.current) { locales.applicationLocales[0]?.language }
    var choosing by remember { mutableStateOf(false) }
    val name = stringResource(R.string.language_name)
    NavigationRow(
        R.drawable.ic_translate,
        stringResource(R.string.section_language),
        if (chosen != null) name else stringResource(R.string.language_like_device, name),
    ) {
        choosing = true
    }
    if (choosing) {
        Sheet(
            stringResource(R.string.section_language),
            null,
            stringResource(R.string.cancel),
            { choosing = false },
        ) { close ->
            fun choose(language: String?) = close {
                choosing = false
                locales.applicationLocales =
                    language?.let { LocaleList.forLanguageTags(it) }
                        ?: LocaleList.getEmptyLocaleList()
            }
            val languages = BuildConfig.LANGUAGES.split(",")
            // The device's language if the app has it, otherwise the default, English
            val device = locales.systemLocales[0]?.language
            ChoiceRow(
                stringResource(R.string.language_device),
                nativeName(
                    Locale.forLanguageTag(device.takeIf { it in languages } ?: languages[0])
                ),
                chosen == null,
            ) {
                choose(null)
            }
            languages.forEach { language ->
                ChoiceRow(nativeName(Locale.forLanguageTag(language)), null, chosen == language) {
                    choose(language)
                }
            }
        }
    }
}

/** A language's name in itself, as Android's own list shows it: "Deutsch", "Polski". */
private fun nativeName(locale: Locale) =
    locale.getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
