package de.rimuru.avertly.data.server

import de.rimuru.avertly.BuildConfig
import okhttp3.HttpUrl.Companion.toHttpUrl

/**
 * Links into the user's own Home Assistant through its built-in redirects (`/_my_redirect/…`, the
 * "my" integration), so no detour over my.home-assistant.io is needed.
 */
object IntegrationLinks {
    /** The integration's domain in Home Assistant. */
    const val DOMAIN = "avertly"

    /** The repository in the Marketplace; installing it opens the integration's setup. */
    fun marketplace(base: String, source: String = BuildConfig.SOURCE_URL): String {
        val (owner, repository) = repository(source)
        return redirect(base, "marketplace_repository")
            .addQueryParameter("owner", owner)
            .addQueryParameter("repository", repository)
            .addQueryParameter("category", "integration")
            .toString()
    }

    /** Adds the integration once installed: HA's "Add integration" for this domain. */
    fun addIntegration(base: String): String =
        redirect(base, "config_flow_start").addQueryParameter("domain", DOMAIN).toString()

    /** HA's network settings, where its Internet address is set. */
    fun networkSettings(base: String): String = redirect(base, "network").toString()

    /** The installation guide in the README. */
    fun guide(source: String = BuildConfig.SOURCE_URL) = "$source#installation"

    private fun redirect(base: String, key: String) =
        base.toHttpUrl().newBuilder().addPathSegment("_my_redirect").addPathSegment(key)

    private fun repository(source: String): Pair<String, String> {
        val segments = source.toHttpUrl().pathSegments
        return segments[0] to segments[1]
    }
}
