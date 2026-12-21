package de.rimuru.avertly.ui.common

import android.content.Context
import android.provider.Settings

/**
 * Whether the system turned animations off, e.g. Remove animations in the accessibility settings.
 */
fun animationsOff(context: Context) =
    Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    ) == 0f
