package de.rimuru.avertly.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.rimuru.avertly.R
import de.rimuru.avertly.data.server.HomeNetworks
import de.rimuru.avertly.data.server.WifiName

/**
 * A value that turns into a text field in place when tapped, with confirm and cancel; no dialog.
 * [validate] returns an error text or null; [onSave] gets the trimmed text.
 */
@Composable
fun InlineEditRow(
    label: String,
    value: String?,
    placeholder: String,
    onSave: (String) -> Unit,
    keyboardType: KeyboardType = KeyboardType.Text,
    validate: (String) -> String? = { null },
    // A second action next to the pencil, e.g. undoing a change
    action: (@Composable () -> Unit)? = null,
) {
    var editing by rememberSaveable { mutableStateOf(false) }
    if (!editing) {
        Row(
            Modifier.fillMaxWidth().clickable { editing = true }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    value ?: placeholder,
                    style = MaterialTheme.typography.bodyLarge,
                    color =
                        if (value == null) MaterialTheme.colorScheme.outline
                        else MaterialTheme.colorScheme.onSurface,
                )
            }
            action?.invoke()
            Icon(
                painterResource(R.drawable.ic_edit),
                stringResource(R.string.change),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    var text by rememberSaveable { mutableStateOf(value.orEmpty()) }
    val error = validate(text.trim())
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    fun save() {
        if (error != null) return
        onSave(text.trim())
        editing = false
    }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        label = { Text(label) },
        singleLine = true,
        isError = error != null,
        supportingText = { error?.let { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { save() }),
        trailingIcon = {
            Row {
                IconButton(onClick = { editing = false }) {
                    Icon(painterResource(R.drawable.ic_close), stringResource(R.string.cancel))
                }
                IconButton(onClick = ::save, enabled = error == null) {
                    Icon(painterResource(R.drawable.ic_check), stringResource(R.string.save))
                }
            }
        },
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
    )
}

/**
 * The home Wi-Fi networks: each removable, and a field pre-filled with the current Wi-Fi to add
 * another. Typing a name works without location access.
 */
@Composable
fun HomeNetworkEditor(
    networks: Set<String>,
    current: WifiName?,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit,
    // Android names the current Wi-Fi only with location access; says so instead of an empty field
    canSuggest: Boolean = true,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        networks.forEach { network ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    painterResource(R.drawable.ic_wifi),
                    null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    Text(network, style = MaterialTheme.typography.bodyLarge)
                    if (HomeNetworks.matches(network, current)) {
                        Text(
                            stringResource(R.string.home_network_connected),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                IconButton(onClick = { onRemove(network) }) {
                    Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.remove))
                }
            }
        }
        val suggestion = current?.ssid?.takeUnless { it in networks }.orEmpty()
        var text by rememberSaveable(suggestion) { mutableStateOf(suggestion) }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(stringResource(R.string.setup_home_ssid)) },
                supportingText = {
                    when {
                        suggestion.isNotEmpty() && text == suggestion ->
                            Text(stringResource(R.string.home_network_current))
                        !canSuggest && text.isEmpty() ->
                            Text(stringResource(R.string.home_network_no_suggestion))
                    }
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions =
                    KeyboardActions(
                        onDone = {
                            if (text.isNotBlank() && text.trim() !in networks) {
                                onAdd(text.trim())
                                text = ""
                            }
                        }
                    ),
                modifier = Modifier.weight(1f),
            )
            FilledTonalButton(
                onClick = {
                    onAdd(text.trim())
                    text = ""
                },
                enabled = text.isNotBlank() && text.trim() !in networks,
            ) {
                Icon(painterResource(R.drawable.ic_add), null)
                Text(stringResource(R.string.add))
            }
        }
    }
}

/** Precise location, location on and "all the time", in the order Android needs them. */
@Composable
fun LocationRows(location: LocationRequest) {
    val fixLabel = stringResource(if (location.blocked) R.string.open_settings else R.string.allow)
    val precise = location.access >= LocationAccess.WHILE_IN_USE
    CheckRow(
        check(precise),
        stringResource(R.string.location_precise),
        stringResource(
            if (location.access == LocationAccess.APPROXIMATE) R.string.location_precise_approximate
            else R.string.location_precise_detail
        ),
        fixLabel.takeUnless { precise },
        onFix = location.next,
    )
    CheckRow(
        if (location.locationOn) CheckState.OK
        else if (precise) CheckState.FAILED else CheckState.PENDING,
        stringResource(R.string.location_on),
        null,
        stringResource(R.string.turn_on).takeIf { precise && !location.locationOn },
        onFix = location.next,
    )
    val always = location.access == LocationAccess.ALWAYS
    CheckRow(
        when {
            always -> CheckState.OK
            precise -> CheckState.FAILED
            else -> CheckState.PENDING
        },
        stringResource(R.string.location_always),
        stringResource(R.string.location_always_detail),
        fixLabel.takeIf { precise && location.locationOn && !always },
        onFix = location.next,
    )
}
