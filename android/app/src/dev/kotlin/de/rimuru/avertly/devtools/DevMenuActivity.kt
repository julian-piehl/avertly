package de.rimuru.avertly.devtools

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import dagger.hilt.android.AndroidEntryPoint
import de.rimuru.avertly.R
import de.rimuru.avertly.ui.common.NavigationRow
import de.rimuru.avertly.ui.common.Page
import de.rimuru.avertly.ui.theme.AvertlyTheme
import javax.inject.Inject

/** The development build's tools, opened by tapping its band on any screen. */
@AndroidEntryPoint
class DevMenuActivity : ComponentActivity() {
    @Inject lateinit var log: ProtocolLog

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { AvertlyTheme(devMenu = true) { DevMenu(log, ::finish) } }
    }
}

private enum class Tool {
    PROTOCOL
}

@Composable
private fun DevMenu(log: ProtocolLog, onClose: () -> Unit) {
    var tool by rememberSaveable { mutableStateOf<Tool?>(null) }
    BackHandler(tool != null) { tool = null }
    when (tool) {
        Tool.PROTOCOL -> ProtocolScreen(log) { tool = null }
        null ->
            Page(stringResource(R.string.dev_menu_title), onClose) {
                NavigationRow(
                    R.drawable.ic_code,
                    stringResource(R.string.protocol_title),
                    stringResource(R.string.protocol_subtitle),
                ) {
                    tool = Tool.PROTOCOL
                }
            }
    }
}
