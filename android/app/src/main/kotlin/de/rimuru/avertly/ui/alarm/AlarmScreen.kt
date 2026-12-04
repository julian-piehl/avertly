package de.rimuru.avertly.ui.alarm

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import de.rimuru.avertly.R
import de.rimuru.avertly.data.protocol.AlarmContent
import de.rimuru.avertly.data.protocol.Level
import de.rimuru.avertly.domain.push.PushHandler
import de.rimuru.avertly.ui.theme.AvertlyTheme

@Composable
fun AlarmScreen(
    alarm: AlarmContent,
    delaySeconds: Long,
    ringing: Boolean,
    onAcknowledge: () -> Unit,
    onEnd: () -> Unit,
) {
    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                alarm.title,
                style = MaterialTheme.typography.displaySmall,
                textAlign = TextAlign.Center,
            )
            alarm.text?.let {
                Spacer(Modifier.height(16.dp))
                Text(it, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            }
            if (delaySeconds >= PushHandler.DELAYED_AFTER) {
                Spacer(Modifier.height(16.dp))
                Text(
                    stringResource(R.string.alarm_delayed, delaySeconds / 60),
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Spacer(Modifier.height(48.dp))
            Button(onClick = onAcknowledge, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                Text(
                    stringResource(
                        if (ringing) R.string.alarm_acknowledge else R.string.alarm_close
                    )
                )
            }
            if (ringing) {
                Spacer(Modifier.height(16.dp))
                OutlinedButton(onClick = onEnd, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                    Text(stringResource(R.string.alarm_end))
                }
            }
        }
    }
}

@Preview
@Preview(uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AlarmScreenPreview() {
    AvertlyTheme {
        AlarmScreen(
            AlarmContent(
                "id",
                "type",
                Level.EMERGENCY,
                "Fire alarm",
                "Smoke detected in the kitchen",
                0,
            ),
            delaySeconds = 300,
            ringing = true,
            onAcknowledge = {},
            onEnd = {},
        )
    }
}
