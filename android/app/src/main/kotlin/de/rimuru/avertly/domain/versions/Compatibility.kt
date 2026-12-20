package de.rimuru.avertly.domain.versions

/** How this app and HA's integration fit together; see docs/technical/development/releases.md. */
enum class Compatibility {
    COMPATIBLE,
    /** HA has a newer version: this app can be updated. */
    UPDATE_AVAILABLE,
    /** Older than the oldest app HA works with. */
    APP_TOO_OLD,
    /** HA's integration is older than the oldest this app works with. */
    INTEGRATION_TOO_OLD;

    val incompatible: Boolean
        get() = this == APP_TOO_OLD || this == INTEGRATION_TOO_OLD

    companion object {
        /**
         * The oldest integration version this app works with; raised only by a change that cannot
         * stay compatible.
         */
        const val MIN_INTEGRATION_VERSION = "0.0.0"

        /** Unknown versions, from HA that has not answered yet, count as compatible. */
        fun of(
            app: String,
            integration: String?,
            minApp: String?,
            minIntegration: String = MIN_INTEGRATION_VERSION,
        ): Compatibility =
            when {
                minApp != null && compare(app, minApp) < 0 -> APP_TOO_OLD
                integration != null && compare(integration, minIntegration) < 0 ->
                    INTEGRATION_TOO_OLD
                integration != null && compare(integration, app) > 0 -> UPDATE_AVAILABLE
                else -> COMPATIBLE
            }

        /** Compares like 1.10.0 > 1.9.2, number by number; a suffix after `-` or `+` is ignored. */
        fun compare(a: String, b: String): Int {
            val x = numbers(a)
            val y = numbers(b)
            return (0 until maxOf(x.size, y.size))
                .map { x.getOrElse(it) { 0 }.compareTo(y.getOrElse(it) { 0 }) }
                .firstOrNull { it != 0 } ?: 0
        }

        private fun numbers(version: String) =
            version.substringBefore('-').substringBefore('+').split('.').map {
                it.trim().toIntOrNull() ?: 0
            }
    }
}
