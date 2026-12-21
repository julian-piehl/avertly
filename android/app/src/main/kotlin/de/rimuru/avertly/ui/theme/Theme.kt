package de.rimuru.avertly.ui.theme

import android.content.Intent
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dagger.hilt.android.EntryPointAccessors
import de.rimuru.avertly.BuildConfig
import de.rimuru.avertly.R
import de.rimuru.avertly.devtools.DevTools
import de.rimuru.avertly.devtools.DevToolsEntryPoint

/**
 * Follows the system's dark mode, with Avertly's own palette ([LightColors], [DarkColors]) rather
 * than the wallpaper's: screens look like the docs on every device, and no wallpaper turns a state
 * red. `alarm` frames the alarm screen in the development build.
 */
@Composable
fun AvertlyTheme(
    dark: Boolean = isSystemInDarkTheme(),
    alarm: Boolean = false,
    /** The development build's menu, which its band opens everywhere else. */
    devMenu: Boolean = false,
    content: @Composable () -> Unit,
) {
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors) {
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
    val tools =
        remember(context) {
            EntryPointAccessors.fromApplication(
                    context.applicationContext,
                    DevToolsEntryPoint::class.java,
                )
                .devTools()
        }
    val active by tools.activeCount.collectAsStateWithLifecycle()
    val hidden by tools.marksHidden.collectAsStateWithLifecycle()
    val color = colorResource(R.color.dev_app)
    Column(Modifier.fillMaxSize()) {
        // Hidden for a short time by the dev menu, to see the screens as in the app; the screen
        // stays where it is, so it keeps its state when they come back
        if (!hidden)
            Box(
                Modifier.fillMaxWidth()
                    .background(color)
                    .clickable(enabled = !devMenu) {
                        context.startActivity(
                            Intent().setClassName(context.packageName, DevTools.MENU_ACTIVITY)
                        )
                    }
                    .windowInsetsPadding(WindowInsets.statusBars.only(WindowInsetsSides.Top))
                    .padding(vertical = 2.dp)
            ) {
                Text(
                    stringResource(R.string.dev_app_band),
                    Modifier.align(Alignment.Center),
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                )
                // A dev tool changes how the app behaves, e.g. a fault: counted, so none is
                // forgotten
                if (active > 0) {
                    Text(
                        stringResource(R.string.dev_app_band_active, active),
                        Modifier.align(Alignment.CenterEnd)
                            .padding(end = 8.dp)
                            .background(
                                colorResource(R.color.dev_app_active),
                                RoundedCornerShape(50),
                            )
                            .padding(horizontal = 8.dp),
                        color = Color.Black,
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        Box(
            Modifier.weight(1f)
                .then(
                    if (hidden) Modifier else Modifier.consumeWindowInsets(WindowInsets.statusBars)
                )
                // Stripes, as no alarm color looks like them; drawn over the screen's edge below
                // the band, which it continues
                .then(
                    if (alarm && !hidden)
                        Modifier.border(ALARM_FRAME, stripes(color), RectangleShape)
                    else Modifier
                )
        ) {
            content()
        }
    }
}

/** Diagonal stripes of [color] and white, like barrier tape. */
private fun stripes(color: Color) =
    Brush.linearGradient(
        0f to color,
        0.5f to color,
        0.5f to Color.White,
        1f to Color.White,
        start = Offset.Zero,
        end = Offset(STRIPE, STRIPE),
        tileMode = TileMode.Repeated,
    )

private const val STRIPE = 40f
private val ALARM_FRAME = 10.dp
