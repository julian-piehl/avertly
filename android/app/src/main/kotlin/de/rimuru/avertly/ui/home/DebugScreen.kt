package de.rimuru.avertly.ui.home

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.rimuru.avertly.BuildConfig
import de.rimuru.avertly.R
import de.rimuru.avertly.ui.common.InfoCard
import de.rimuru.avertly.ui.common.Page
import de.rimuru.avertly.ui.common.rememberLocationRequest
import de.rimuru.avertly.ui.common.rememberPermissions
import java.time.Instant

/**
 * Identifiers and state only, never secrets (docs/technical/security.md#logging-and-debug-mode).
 * The copy button exports exactly what is shown.
 */
@Composable
fun DebugScreen(viewModel: HomeViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val config by viewModel.config.collectAsStateWithLifecycle()
    val local by viewModel.local.collectAsStateWithLifecycle()
    val signedIn by viewModel.signedIn.collectAsStateWithLifecycle()
    val choice by viewModel.choice.collectAsStateWithLifecycle()
    val key by viewModel.key.collectAsStateWithLifecycle()
    val wifi by viewModel.wifi.collectAsStateWithLifecycle()
    val network by viewModel.currentNetwork.collectAsStateWithLifecycle()
    val ha by viewModel.haAddresses.collectAsStateWithLifecycle()
    val pushes by viewModel.pushLog.recent.collectAsStateWithLifecycle()
    val tokenExpires by viewModel.accessTokenExpiresAt.collectAsStateWithLifecycle()
    // Both read again whenever the screen comes back, e.g. from Android's settings
    val permissions = rememberPermissions().current
    val location = rememberLocationRequest()

    val lines = buildList {
        add("app" to "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        add(
            "device" to
                "${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})"
        )
        add("installation_id" to (local?.id ?: "-"))
        add("paired" to "${local?.paired}")
        add("key_id" to (key?.kid ?: "-"))
        add("key_since" to (key?.since?.let { Instant.ofEpochSecond(it).toString() } ?: "-"))
        add("signed_in" to "$signedIn")
        add(
            "access_token_expires" to
                (tokenExpires?.let { Instant.ofEpochSecond(it).toString() } ?: "-")
        )
        add("internal_url" to (config.internalUrl ?: "-"))
        add("external_url" to (config.externalUrl ?: "-"))
        add("internal_origin" to "${config.internalOrigin} manual=${config.internal.manual}")
        add("external_origin" to "${config.externalOrigin} manual=${config.external.manual}")
        add("link_url" to (config.linkUrl ?: "-"))
        add("ha_internal_url" to (ha?.internalUrl ?: "-"))
        add("ha_external_url" to (ha?.externalUrl ?: "-"))
        add(
            "address_in_use" to
                when (val c = choice) {
                    is AddressChoice.Using ->
                        "${c.address.base} (${c.address.reason.name.lowercase()})"
                    is AddressChoice.None -> "none: ${c.reason.message}"
                    null -> "-"
                }
        )
        add("home_networks" to config.homeSsids.joinToString().ifEmpty { "-" })
        add("home_ethernet" to "${config.homeEthernet}")
        add("home_vpn" to "${config.homeVpn}")
        add("wifi" to (wifi?.ssid ?: "-"))
        add(
            "network" to
                (network?.let { n ->
                    listOfNotNull(
                            "wifi".takeIf { n.wifi },
                            "ethernet".takeIf { n.ethernet },
                            "vpn".takeIf { n.vpn },
                        )
                        .joinToString()
                        .ifEmpty { "other" }
                } ?: "-")
        )
        add("location_access" to location.access.name.lowercase())
        add("location_on" to "${location.locationOn}")
        add("http_always" to "${config.allowHttpAlways}")
        add("notifications" to "${permissions.notifications}")
        add("alarm_channels" to "${permissions.alarmChannels}")
        add("alarm_sound" to "${permissions.alarmSound}")
        add("full_screen" to "${permissions.fullScreen}")
        add("battery_exempt" to "${permissions.batteryExempt}")
        pushes.forEachIndexed { i, push ->
            add("push_$i" to "${Instant.ofEpochSecond(push.time)} ${push.decision}")
        }
    }
    val text = lines.joinToString("\n") { (k, v) -> "$k: $v" }

    Page(stringResource(R.string.debug_title), onBack) {
        Text(stringResource(R.string.debug_text), style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { copy(context, text) }) {
                Text(stringResource(R.string.debug_copy))
            }
            OutlinedButton(onClick = viewModel::refresh) { Text(stringResource(R.string.retry)) }
        }
        InfoCard {
            SelectionContainer {
                Text(
                    text,
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        TextButton(
            onClick = {
                viewModel.setDebugMode(false)
                onBack()
            }
        ) {
            Text(stringResource(R.string.debug_disable))
        }
    }
}

private fun copy(context: Context, text: String) {
    context
        .getSystemService(ClipboardManager::class.java)
        .setPrimaryClip(ClipData.newPlainText("Avertly debug", text))
}
