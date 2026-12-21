package de.rimuru.avertly.devtools

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import dagger.hilt.android.AndroidEntryPoint
import de.rimuru.avertly.R
import de.rimuru.avertly.data.auth.Session
import de.rimuru.avertly.data.health.SelfTestWork
import de.rimuru.avertly.data.sounds.SoundWork
import de.rimuru.avertly.ui.common.ALARM_COLORS
import de.rimuru.avertly.ui.common.NavigationRow
import de.rimuru.avertly.ui.common.Page
import de.rimuru.avertly.ui.common.SectionTitle
import de.rimuru.avertly.ui.theme.AvertlyTheme
import javax.inject.Inject
import kotlinx.coroutines.launch

/** The development build's tools, opened by tapping its band on any screen. */
@AndroidEntryPoint
class DevMenuActivity : ComponentActivity() {
    @Inject lateinit var log: ProtocolLog
    @Inject lateinit var faults: Faults
    @Inject lateinit var selfTest: SelfTestWork
    @Inject lateinit var sounds: SoundWork
    @Inject lateinit var session: Session
    @Inject lateinit var appearance: Appearance
    @Inject lateinit var marks: DevMarks

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { AvertlyTheme(devMenu = true) { DevMenu(::run, ::finish) } }
    }

    /** What the "Run now" buttons start; timed things otherwise. */
    private enum class Action(@param:StringRes val title: Int, @param:StringRes val detail: Int) {
        SELF_TEST(R.string.run_self_test, R.string.run_self_test_detail),
        KEY_CHECK(R.string.run_key_check, R.string.run_key_check_detail),
        SOUND_SYNC(R.string.run_sound_sync, R.string.run_sound_sync_detail),
        EXPIRE_TOKEN(R.string.run_expire_token, R.string.run_expire_token_detail),
        REVOKE_LOGIN(R.string.run_revoke_login, R.string.run_revoke_login_detail),
        CRASH(R.string.run_crash, R.string.run_crash_detail),
    }

    private fun run(action: Action) {
        when (action) {
            Action.CRASH -> throw DevCrash()
            Action.SELF_TEST -> selfTest.now()
            Action.KEY_CHECK -> selfTest.checkKey()
            Action.SOUND_SYNC -> sounds.sync()
            Action.EXPIRE_TOKEN,
            Action.REVOKE_LOGIN -> {
                if (action == Action.REVOKE_LOGIN) faults.revokeLoginOnce()
                lifecycleScope.launch {
                    session.invalidateAccessToken()
                    selfTest.now()
                }
            }
        }
        Toast.makeText(
                this,
                getString(R.string.dev_started, getString(action.title)),
                Toast.LENGTH_SHORT,
            )
            .show()
    }

    private enum class Tool {
        PROTOCOL,
        ALARM_PREVIEW,
    }

    /** Back to the screen the band was tapped on, which then shows without the marks. */
    private fun hideMarks() {
        marks.hide()
        Toast.makeText(this, R.string.marks_hidden_toast, Toast.LENGTH_LONG).show()
        finish()
    }

    @Composable
    private fun DevMenu(run: (Action) -> Unit, onClose: () -> Unit) {
        var tool by rememberSaveable { mutableStateOf<Tool?>(null) }
        BackHandler(tool != null) { tool = null }
        when (tool) {
            Tool.PROTOCOL -> ProtocolScreen(log) { tool = null }
            Tool.ALARM_PREVIEW -> AlarmPreviewPage { tool = null }
            null ->
                Page(stringResource(R.string.dev_menu_title), onClose) {
                    SectionTitle(stringResource(R.string.dev_section_tools))
                    NavigationRow(
                        R.drawable.ic_code,
                        stringResource(R.string.protocol_title),
                        stringResource(R.string.protocol_subtitle),
                    ) {
                        tool = Tool.PROTOCOL
                    }
                    NavigationRow(
                        R.drawable.ic_alarm,
                        stringResource(R.string.preview_title),
                        stringResource(R.string.preview_subtitle),
                    ) {
                        tool = Tool.ALARM_PREVIEW
                    }
                    ToolRow(R.string.marks_hide, R.string.marks_hide_detail) {
                        TextButton(onClick = ::hideMarks) {
                            Text(stringResource(R.string.marks_hide_button))
                        }
                    }
                    ThemeRow()
                    FaultRows()
                    SectionTitle(stringResource(R.string.dev_section_run))
                    Action.entries.forEach { action ->
                        ToolRow(action.title, action.detail) {
                            TextButton(onClick = { run(action) }) {
                                Text(stringResource(R.string.dev_run))
                            }
                        }
                    }
                }
        }
    }

    /** Switching recreates this screen too, which then shows the new choice. */
    @Composable
    private fun ThemeRow() {
        SectionTitle(stringResource(R.string.dev_section_theme))
        if (!appearance.supported) {
            Text(
                stringResource(R.string.theme_unsupported),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return
        }
        val current by appearance.theme.collectAsStateWithLifecycle()
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            ThemeChoice.entries.forEachIndexed { index, theme ->
                SegmentedButton(
                    selected = theme == current,
                    onClick = { appearance.set(theme) },
                    shape = SegmentedButtonDefaults.itemShape(index, ThemeChoice.entries.size),
                ) {
                    Text(stringResource(theme.title), maxLines = 1)
                }
            }
        }
    }

    /** The band counts the faults on; turning all off sits by the title, so no row moves. */
    @Composable
    private fun FaultRows() {
        val on by faults.on.collectAsStateWithLifecycle()
        // As high as the button, which comes and goes
        Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { SectionTitle(stringResource(R.string.dev_section_faults)) }
            if (on.isNotEmpty()) {
                TextButton(onClick = faults::allOff) { Text(stringResource(R.string.dev_all_off)) }
            }
        }
        Fault.entries.forEach { fault ->
            val checked = fault in on
            ToolRow(
                fault.title,
                fault.detail,
                Modifier.clickable { faults.set(fault, !checked) },
            ) {
                Switch(checked = checked, onCheckedChange = null)
            }
        }
    }

    /** A color to choose, then a preset to show in it. */
    @Composable
    private fun AlarmPreviewPage(onClose: () -> Unit) {
        var color by rememberSaveable { mutableStateOf<String?>(null) }
        Page(stringResource(R.string.preview_title), onClose) {
            SectionTitle(stringResource(R.string.preview_color))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = color == null,
                    onClick = { color = null },
                    label = { Text(stringResource(R.string.preview_level_color)) },
                )
                ALARM_COLORS.keys.forEach { name ->
                    FilterChip(
                        selected = color == name,
                        onClick = { color = name },
                        label = { Text(name) },
                    )
                }
            }
            SectionTitle(stringResource(R.string.preview_alarms))
            AlarmPreset.entries.forEach { preset ->
                ToolRow(preset.title, preset.detail) {
                    TextButton(
                        onClick = {
                            AlarmPreviewActivity.start(this@DevMenuActivity, preset, color)
                        }
                    ) {
                        Text(stringResource(R.string.preview_show))
                    }
                }
            }
        }
    }

    @Composable
    private fun ToolRow(
        @StringRes title: Int,
        @StringRes detail: Int,
        modifier: Modifier = Modifier,
        end: @Composable () -> Unit,
    ) {
        Row(
            modifier.fillMaxWidth().padding(vertical = 8.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(detail),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            end()
        }
    }
}

/** Thrown on purpose, to test the crash report. */
private class DevCrash : IllegalStateException("dev crash")
