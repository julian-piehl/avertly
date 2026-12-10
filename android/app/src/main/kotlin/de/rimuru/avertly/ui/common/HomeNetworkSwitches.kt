package de.rimuru.avertly.ui.common

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import de.rimuru.avertly.R
import de.rimuru.avertly.data.server.ServerConfig

/**
 * Ethernet and VPN as home network, like the Companion app. Android does not tell which VPN is
 * active, so with an http address the VPN switch needs a confirmed warning, shown in place: the
 * login would go unencrypted into any VPN (docs/technical/security.md#transport).
 */
@Composable
fun HomeNetworkSwitches(
    config: ServerConfig,
    onEthernet: (Boolean) -> Unit,
    onVpn: (Boolean) -> Unit,
) {
    var vpnWarning by rememberSaveable { mutableStateOf(false) }
    Column {
        // Order and names as in the Companion app
        SwitchRow(
            R.drawable.ic_vpn_key,
            stringResource(R.string.home_vpn),
            stringResource(R.string.home_vpn_detail),
            config.homeVpn || vpnWarning,
        ) { on ->
            when {
                on && config.usesHttp -> vpnWarning = true
                else -> {
                    vpnWarning = false
                    onVpn(on)
                }
            }
        }
        AnimatedVisibility(vpnWarning) {
            InlineWarning(
                stringResource(R.string.home_vpn_warning),
                stringResource(R.string.turn_on),
                { vpnWarning = false },
            ) {
                vpnWarning = false
                onVpn(true)
            }
        }
        SwitchRow(
            R.drawable.ic_ethernet,
            stringResource(R.string.home_ethernet),
            stringResource(R.string.home_ethernet_detail),
            config.homeEthernet,
            onEthernet,
        )
    }
}

@Composable
private fun SwitchRow(
    @DrawableRes icon: Int,
    title: String,
    detail: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    // The whole row switches, for touch and for TalkBack
    Row(
        Modifier.toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            Text(title)
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}
