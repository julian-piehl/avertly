package de.rimuru.avertly.devtools

import android.app.UiModeManager
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import de.rimuru.avertly.R
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Light or dark for this app only, whatever the device is set to. */
enum class ThemeChoice(@param:StringRes val title: Int, val nightMode: Int) {
    DEVICE(R.string.theme_device, UiModeManager.MODE_NIGHT_AUTO),
    LIGHT(R.string.theme_light, UiModeManager.MODE_NIGHT_NO),
    DARK(R.string.theme_dark, UiModeManager.MODE_NIGHT_YES),
}

/**
 * Android keeps the app's own night mode (Android 12+) and applies it at once, also to system bars
 * and resources; it has no getter, so the choice is kept here as well.
 */
@Singleton
class Appearance @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    private val _theme =
        MutableStateFlow(
            ThemeChoice.entries.find { it.name == prefs.getString(THEME, null) }
                ?: ThemeChoice.DEVICE
        )

    /**
     * Observed, not read once: a choice that changes nothing on screen, e.g. dark on a dark device,
     * doesn't recreate the screen, which still has to show it.
     */
    val theme: StateFlow<ThemeChoice> = _theme.asStateFlow()

    @RequiresApi(Build.VERSION_CODES.S)
    fun set(theme: ThemeChoice) {
        prefs.edit { putString(THEME, theme.name) }
        _theme.value = theme
        context.getSystemService(UiModeManager::class.java).setApplicationNightMode(theme.nightMode)
    }

    private companion object {
        const val PREFS = "dev_tools"
        const val THEME = "theme"
    }
}
