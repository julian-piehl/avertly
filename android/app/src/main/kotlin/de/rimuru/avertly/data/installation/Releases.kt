package de.rimuru.avertly.data.installation

import de.rimuru.avertly.BuildConfig

/** Release pages on the public GitHub mirror, tagged `v` and the version. */
object Releases {
    fun page(version: String) = "${BuildConfig.SOURCE_URL}/releases/tag/v$version"
}
