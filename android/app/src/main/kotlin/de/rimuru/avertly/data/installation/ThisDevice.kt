package de.rimuru.avertly.data.installation

import android.os.Build
import de.rimuru.avertly.BuildConfig

/**
 * What the app reports about this device, shortened to the limits of spec/openapi.yaml: HA refuses
 * longer values, which would break setup and the self-test.
 */
internal object ThisDevice {
    const val MAX_NAME = 64
    private const val MAX_DEVICE_MODEL = 64
    private const val MAX_ANDROID_VERSION = 16

    // The app or its development build, which installs next to it
    val appPackage: String = BuildConfig.APPLICATION_ID
    val appVersion: String = BuildConfig.VERSION_NAME
    val deviceModel: String = "${Build.MANUFACTURER} ${Build.MODEL}".take(MAX_DEVICE_MODEL)
    val androidVersion: String = Build.VERSION.RELEASE.take(MAX_ANDROID_VERSION)
    val sdkInt: Int = Build.VERSION.SDK_INT
}
