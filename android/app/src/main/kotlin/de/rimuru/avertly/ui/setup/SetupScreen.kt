package de.rimuru.avertly.ui.setup

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.rimuru.avertly.R

@Composable
fun SetupScreen(viewModel: SetupViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val hasKey by viewModel.hasKey.collectAsStateWithLifecycle()
    var permissions by remember { mutableStateOf(Permissions.read(context)) }
    LifecycleResumeEffect(Unit) {
        permissions = Permissions.read(context)
        onPauseOrDispose {}
    }
    val requestNotifications =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            permissions = Permissions.read(context)
            if (!granted) context.startActivity(SettingsIntents.notifications(context))
        }
    val open: (Intent) -> Unit = { context.startActivity(it) }
    val testTitle = stringResource(R.string.test_alarm_title)
    val testText = stringResource(R.string.test_alarm_text)

    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize()
                .padding(padding)
                .padding(24.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)

            Text(
                stringResource(R.string.setup_key_title),
                style = MaterialTheme.typography.titleMedium,
            )
            when (hasKey) {
                true -> Text(stringResource(R.string.setup_key_saved))
                false -> KeyImportField(viewModel::importKey)
                null -> Unit
            }
            if (hasKey == true) {
                var replacing by remember { mutableStateOf(false) }
                if (replacing)
                    KeyImportField {
                        viewModel.importKey(it).also { ok -> if (ok) replacing = false }
                    }
                else
                    OutlinedButton(onClick = { replacing = true }) {
                        Text(stringResource(R.string.setup_key_replace))
                    }
            }

            Text(
                stringResource(R.string.setup_permissions_title),
                style = MaterialTheme.typography.titleMedium,
            )
            PermissionRow(R.string.permission_notifications, permissions.notifications) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    requestNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    open(SettingsIntents.notifications(context))
                }
            }
            PermissionRow(R.string.permission_full_screen, permissions.fullScreen) {
                open(SettingsIntents.fullScreen(context))
            }
            PermissionRow(R.string.permission_battery, permissions.batteryExempt) {
                open(SettingsIntents.batteryExemption(context))
            }
            manufacturerHint()?.let { hint ->
                Text(stringResource(hint))
                OutlinedButton(onClick = { open(SettingsIntents.appDetails(context)) }) {
                    Text(stringResource(R.string.setup_open_app_settings))
                }
            }

            Button(
                onClick = { viewModel.testAlarm(testTitle, testText) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.setup_test_alarm))
            }
        }
    }
}

@Composable
private fun KeyImportField(onImport: (String) -> Boolean) {
    var text by remember { mutableStateOf("") }
    var invalid by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = text,
        onValueChange = {
            text = it
            invalid = false
        },
        label = { Text(stringResource(R.string.setup_key_label)) },
        isError = invalid,
        supportingText = { if (invalid) Text(stringResource(R.string.setup_key_invalid)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Button(onClick = { invalid = !onImport(text) }, enabled = text.isNotBlank()) {
        Text(stringResource(R.string.setup_key_save))
    }
}

@Composable
private fun PermissionRow(label: Int, granted: Boolean, onFix: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            (if (granted) "✓ " else "✗ ") + stringResource(label),
            color =
                if (granted) MaterialTheme.colorScheme.onSurface
                else MaterialTheme.colorScheme.error,
            modifier = Modifier.weight(1f),
        )
        if (!granted) OutlinedButton(onClick = onFix) { Text(stringResource(R.string.setup_fix)) }
    }
}

private fun manufacturerHint(): Int? =
    when (Build.MANUFACTURER.lowercase()) {
        "xiaomi",
        "redmi",
        "poco" -> R.string.hint_xiaomi
        "samsung" -> R.string.hint_samsung
        else -> null
    }
