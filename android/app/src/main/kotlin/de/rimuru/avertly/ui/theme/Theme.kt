package de.rimuru.avertly.ui.theme

import android.content.Intent
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.rimuru.avertly.BuildConfig
import de.rimuru.avertly.R
import de.rimuru.avertly.devtools.DevTools

/**
 * Follows the system's dark mode; uses the system's dynamic colors where available (Android 12+).
 * `alarm` frames the alarm screen in the development build.
 */
@Composable
fun AvertlyTheme(
    dark: Boolean = isSystemInDarkTheme(),
    alarm: Boolean = false,
    /** The development build's menu, which its band opens everywhere else. */
    devMenu: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors =
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                val context = LocalContext.current
                if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            }
            dark -> darkColorScheme()
            else -> lightColorScheme()
        }
    MaterialTheme(colorScheme = colors) {
        if (BuildConfig.DEV_APP) DevBand(alarm, devMenu, content) else content()
    }
}

/**
 * The development build's band across the top of every screen, so it is never taken for the app; it
 * takes the status bar's place, so the screen below leaves none for it. The alarm screen gets a
 * frame in the band's color too, which tells a test alarm at a glance, whatever the alarm's color.
 */
@Composable
private fun DevBand(alarm: Boolean, devMenu: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val color = colorResource(R.color.dev_app)
    Column(Modifier.fillMaxSize()) {
        Text(
            stringResource(R.string.dev_app_band),
            Modifier.fillMaxWidth()
                .background(color)
                .clickable(enabled = !devMenu) {
                    context.startActivity(
                        Intent().setClassName(context.packageName, DevTools.MENU_ACTIVITY)
                    )
                }
                .windowInsetsPadding(WindowInsets.statusBars.only(WindowInsetsSides.Top))
                .padding(vertical = 2.dp),
            color = Color.White,
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.labelMedium,
        )
        Box(
            Modifier.weight(1f)
                .consumeWindowInsets(WindowInsets.statusBars)
                // Drawn over the screen's edge below the band, which it continues
                .then(if (alarm) Modifier.border(ALARM_FRAME, color) else Modifier)
        ) {
            content()
        }
    }
}

private val ALARM_FRAME = 10.dp
