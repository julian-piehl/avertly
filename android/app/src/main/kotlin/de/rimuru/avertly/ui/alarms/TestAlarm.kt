package de.rimuru.avertly.ui.alarms

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.rimuru.avertly.R
import de.rimuru.avertly.data.alarms.TestPhase

/**
 * The test alarm through Home Assistant with its progress; if it fails, the reason and the local
 * test, which still checks sound and screen.
 */
@Composable
fun TestAlarmControl(
    phase: TestPhase,
    onTest: () -> Unit,
    onTestLocally: () -> Unit,
    modifier: Modifier = Modifier,
    alignment: Alignment.Horizontal = Alignment.End,
) {
    val running = phase == TestPhase.SENDING || phase == TestPhase.WAITING
    Column(modifier, horizontalAlignment = alignment) {
        FilledTonalButton(onClick = onTest, enabled = !running) {
            if (running) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else
                Icon(
                    painterResource(R.drawable.ic_notifications_active),
                    null,
                    Modifier.size(18.dp),
                )
            Spacer(Modifier.size(8.dp))
            Text(stringResource(R.string.test_alarm_title))
        }
        val status =
            when (phase) {
                TestPhase.SENDING -> R.string.test_alarm_sending
                TestPhase.WAITING -> R.string.test_alarm_waiting
                TestPhase.UNREACHABLE -> R.string.test_alarm_unreachable
                TestPhase.NOT_ARRIVED -> R.string.test_alarm_not_arrived
                TestPhase.IDLE -> null
            }
        status?.let {
            Text(
                stringResource(it),
                style = MaterialTheme.typography.bodyMedium,
                color =
                    if (running) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.error,
            )
        }
        if (phase == TestPhase.UNREACHABLE || phase == TestPhase.NOT_ARRIVED) {
            TextButton(onClick = onTestLocally) { Text(stringResource(R.string.test_alarm_local)) }
        }
    }
}
