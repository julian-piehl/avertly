package de.rimuru.avertly.ui.alarms

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.rimuru.avertly.R
import de.rimuru.avertly.data.alarms.TestPhase
import de.rimuru.avertly.data.alarms.TestState

/**
 * The test alarm through Home Assistant with its progress; if it fails, the reason and the local
 * test, which still checks sound and screen.
 */
@Composable
fun TestAlarmControl(
    state: TestState,
    onTest: () -> Unit,
    onTestLocked: () -> Unit,
    onTestLocally: () -> Unit,
    modifier: Modifier = Modifier,
    alignment: Alignment.Horizontal = Alignment.End,
) {
    val phase = state.phase
    val running = phase.running
    Column(modifier, horizontalAlignment = alignment) {
        // One split button: the usual test, and the locked-phone variant behind the arrow
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            FilledTonalButton(
                onClick = onTest,
                enabled = !running,
                shape = RoundedCornerShape(50, INNER_CORNER, INNER_CORNER, 50),
            ) {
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
            Box {
                var menu by remember { mutableStateOf(false) }
                FilledTonalButton(
                    onClick = { menu = true },
                    enabled = !running,
                    shape = RoundedCornerShape(INNER_CORNER, 50, 50, INNER_CORNER),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                ) {
                    Icon(
                        painterResource(R.drawable.ic_chevron_right),
                        stringResource(R.string.test_alarm_more),
                        Modifier.size(18.dp).rotate(90f),
                    )
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.test_alarm_locked)) },
                        onClick = {
                            menu = false
                            onTestLocked()
                        },
                    )
                }
            }
        }
        val status =
            when (phase) {
                TestPhase.SENDING -> stringResource(R.string.test_alarm_sending)
                TestPhase.COUNTDOWN ->
                    stringResource(R.string.test_alarm_countdown, state.secondsLeft)
                TestPhase.WAITING -> stringResource(R.string.test_alarm_waiting)
                TestPhase.UNREACHABLE -> stringResource(R.string.test_alarm_unreachable)
                TestPhase.NOT_ARRIVED -> stringResource(R.string.test_alarm_not_arrived)
                TestPhase.IDLE -> null
            }
        status?.let {
            Text(
                it,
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

// Percent; the two halves of the split button nearly touch
private const val INNER_CORNER = 15
