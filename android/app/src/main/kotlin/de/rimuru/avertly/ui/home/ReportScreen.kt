package de.rimuru.avertly.ui.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import de.rimuru.avertly.BuildConfig
import de.rimuru.avertly.R
import de.rimuru.avertly.data.alarms.AlarmCall
import de.rimuru.avertly.data.alarms.AlarmRepository
import de.rimuru.avertly.data.health.SelfTest
import de.rimuru.avertly.data.installation.VersionCheck
import de.rimuru.avertly.data.report.Crash
import de.rimuru.avertly.data.report.Crashes
import de.rimuru.avertly.data.report.ExitReasons
import de.rimuru.avertly.data.report.HaHistory
import de.rimuru.avertly.data.report.LogEntry
import de.rimuru.avertly.data.report.Placeholders
import de.rimuru.avertly.data.report.Report
import de.rimuru.avertly.data.report.ReportLog
import de.rimuru.avertly.data.report.SystemInfo
import de.rimuru.avertly.data.report.issueUrl
import de.rimuru.avertly.data.server.AddressPolicy
import de.rimuru.avertly.data.server.HomeNetworks
import de.rimuru.avertly.ui.common.InfoCard
import de.rimuru.avertly.ui.common.OpensElsewhere
import de.rimuru.avertly.ui.common.Page
import de.rimuru.avertly.ui.common.SectionTitle
import de.rimuru.avertly.ui.common.openInBrowser
import de.rimuru.avertly.ui.common.rememberLocationRequest
import de.rimuru.avertly.ui.common.rememberPermissions
import java.io.File
import java.time.Instant
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** What the device itself knows for the report, ready at once; HA's history comes on its own. */
data class ReportParts(
    val app: List<LogEntry>,
    val crashes: List<Crash>,
    val exits: List<String>,
    val kills: Int,
    val system: List<Pair<String, String>>,
    val failedChecks: List<String>,
    val integrationVersion: String?,
    val haVersion: String?,
)

@HiltViewModel
class ReportViewModel
@Inject
constructor(
    @param:ApplicationContext private val context: Context,
    private val log: ReportLog,
    private val crashes: Crashes,
    private val repository: AlarmRepository,
    private val versions: VersionCheck,
    private val selfTest: SelfTest,
) : ViewModel() {
    private val _parts = MutableStateFlow<ReportParts?>(null)
    val parts: StateFlow<ReportParts?> = _parts
    private val _ha = MutableStateFlow<HaHistory?>(null)
    val ha: StateFlow<HaHistory?> = _ha

    /** Collects anew on every visit, so the page never shows an earlier report. */
    fun load() {
        _parts.value = null
        _ha.value = null
        viewModelScope.launch {
            crashes.markSeen()
            val since = System.currentTimeMillis() - WEEK_MILLIS
            _parts.value =
                withContext(Dispatchers.IO) {
                    ReportParts(
                        app = log.entries(),
                        crashes = crashes.all(),
                        exits = ExitReasons.read(context),
                        kills = ExitReasons.killsBySystem(context, since),
                        system = SystemInfo.lines(context),
                        failedChecks = selfTest.checks().filterNot { it.ok }.map { it.name },
                        integrationVersion = versions.integrationVersion(),
                        haVersion = versions.haVersion(),
                    )
                }
        }
        viewModelScope.launch {
            val start = SystemClock.elapsedRealtime()
            val call = withTimeoutOrNull(HA_TIMEOUT_MILLIS) { repository.report() }
            // A call cut off by the timeout may end as a network error instead
            val late = SystemClock.elapsedRealtime() - start >= HA_TIMEOUT_MILLIS
            _ha.value =
                when (call) {
                    is AlarmCall.Done -> HaHistory.Entries(call.value)
                    is AlarmCall.Refused -> HaHistory.Missing("HA refused it (HTTP ${call.code})")
                    AlarmCall.Retry ->
                        HaHistory.Missing(
                            if (late) "HA did not answer in time" else "HA not reachable"
                        )
                    AlarmCall.SignedOut -> HaHistory.Missing("signed out")
                    null -> HaHistory.Missing("HA did not answer in time")
                }
        }
    }

    /** The bug form's summary: versions, device, crashes and failed checks. */
    fun summary(parts: ReportParts): List<Pair<String, String>> {
        val since = System.currentTimeMillis() - WEEK_MILLIS
        return buildList {
            add("app" to "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            add("integration" to (parts.integrationVersion ?: "unknown"))
            add("home_assistant" to (parts.haVersion ?: "unknown"))
            add("device" to "${Build.MANUFACTURER} ${Build.MODEL}")
            add("android" to "${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
            add("crashes_7_days" to "${parts.crashes.count { it.time >= since }}")
            add("ended_by_android_7_days" to "${parts.kills}")
            add("failed_checks" to parts.failedChecks.joinToString().ifEmpty { "none" })
        }
    }

    fun report(parts: ReportParts, ha: HaHistory, state: List<Pair<String, String>>) =
        Report(
            created = System.currentTimeMillis(),
            summary = summary(parts),
            state = state,
            system = parts.system,
            crashes = parts.crashes,
            exits = parts.exits,
            app = parts.app,
            ha = ha,
        )

    /** Writes the report where the user chose to save it. */
    fun save(report: Report, uri: Uri) {
        viewModelScope.launch {
            val saved =
                withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use {
                            it.write(report.text().toByteArray())
                        }
                    }
                        .isSuccess
                }
            Toast.makeText(
                    context,
                    if (saved) R.string.report_saved else R.string.report_not_saved,
                    Toast.LENGTH_SHORT,
                )
                .show()
        }
    }

    /** The report as a file in the cache, for Android's share menu. */
    suspend fun shareable(report: Report): Uri =
        withContext(Dispatchers.IO) {
            val folder = File(context.cacheDir, SHARED_FOLDER).apply { mkdirs() }
            folder.listFiles()?.forEach { it.delete() }
            val file = File(folder, report.fileName()).apply { writeText(report.text()) }
            FileProvider.getUriForFile(context, "${context.packageName}.reports", file)
        }

    private companion object {
        const val HA_TIMEOUT_MILLIS = 15_000L
        const val WEEK_MILLIS = 7 * 24 * 60 * 60 * 1000L
        // As in res/xml/report_paths.xml
        const val SHARED_FOLDER = "reports"
    }
}

/**
 * The bug report (docs/technical/system/bug-reports.md#in-the-app): what it holds, then saving or
 * sharing it and opening the bug form on GitHub. It is fit for a public issue: hosts and Wi-Fi
 * names are replaced, alarm contents and keys never go in (docs/technical/security.md#bug-reports).
 */
@Composable
fun ReportScreen(viewModel: HomeViewModel, report: ReportViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val config by viewModel.config.collectAsStateWithLifecycle()
    val local by viewModel.local.collectAsStateWithLifecycle()
    val signedIn by viewModel.signedIn.collectAsStateWithLifecycle()
    val choice by viewModel.choice.collectAsStateWithLifecycle()
    val key by viewModel.key.collectAsStateWithLifecycle()
    val wifi by viewModel.wifi.collectAsStateWithLifecycle()
    val network by viewModel.currentNetwork.collectAsStateWithLifecycle()
    val ha by viewModel.haAddresses.collectAsStateWithLifecycle()
    val tokenExpires by viewModel.accessTokenExpiresAt.collectAsStateWithLifecycle()
    val parts by report.parts.collectAsStateWithLifecycle()
    val haHistory by report.ha.collectAsStateWithLifecycle()
    // Both read again whenever the screen comes back, e.g. from Android's settings
    val permissions = rememberPermissions(AddressPolicy.needsLocalNetwork(config)).current
    val location = rememberLocationRequest()
    LaunchedEffect(Unit) { report.load() }

    val names = remember { Placeholders() }
    val state = buildList {
        add("installation_id" to (local?.id ?: "-"))
        add("paired" to "${local?.paired}")
        add("key_id" to (key?.kid ?: "-"))
        add("key_since" to (key?.since?.let { Instant.ofEpochSecond(it).toString() } ?: "-"))
        add("signed_in" to "$signedIn")
        add(
            "access_token_expires" to
                (tokenExpires?.let { Instant.ofEpochSecond(it).toString() } ?: "-")
        )
        add("internal_url" to names.url(config.internalUrl))
        add("external_url" to names.url(config.externalUrl))
        add("internal_origin" to "${config.internalOrigin} manual=${config.internal.manual}")
        add("external_origin" to "${config.externalOrigin} manual=${config.external.manual}")
        add("link_url" to names.url(config.linkUrl))
        add("ha_internal_url" to names.url(ha?.internalUrl))
        add("ha_external_url" to names.url(ha?.externalUrl))
        add(
            "address_in_use" to
                when (val c = choice) {
                    is AddressChoice.Using ->
                        "${names.url(c.address.base)} (${c.address.reason.name.lowercase()})"
                    is AddressChoice.None -> "none: ${c.reason.message}"
                    null -> "-"
                }
        )
        add("home_networks" to config.homeSsids.joinToString { names.network(it) }.ifEmpty { "-" })
        add("home_ethernet" to "${config.homeEthernet}")
        add("home_vpn" to "${config.homeVpn}")
        add(
            "wifi" to
                (wifi?.ssid?.let {
                    val home = config.homeSsids.any { entry -> HomeNetworks.matches(entry, wifi) }
                    "${names.network(it)} (home: $home)"
                } ?: "-")
        )
        add(
            "network" to
                (network?.let { n ->
                    listOfNotNull(
                            "wifi".takeIf { n.wifi },
                            "ethernet".takeIf { n.ethernet },
                            "vpn".takeIf { n.vpn },
                        )
                        .joinToString()
                        .ifEmpty { "other" }
                } ?: "-")
        )
        add("location_access" to location.access.name.lowercase())
        add("location_on" to "${location.locationOn}")
        add("http_always" to "${config.allowHttpAlways}")
        add("notifications" to "${permissions.notifications}")
        add("alarm_channels" to "${permissions.alarmChannels}")
        add("alarm_sound" to "${permissions.alarmSound}")
        add("full_screen" to "${permissions.fullScreen}")
        add("battery_exempt" to "${permissions.batteryExempt}")
        add("local_network" to "${permissions.localNetwork}")
    }
    val built =
        remember(parts, haHistory, state) {
            val p = parts
            val h = haHistory
            if (p != null && h != null) report.report(p, h, state) else null
        }
    val scope = rememberCoroutineScope()
    val save =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) {
            uri ->
            if (uri != null && built != null) report.save(built, uri)
        }

    Page(stringResource(R.string.report_title), onBack) {
        SectionTitle(stringResource(R.string.report_form_title))
        Text(stringResource(R.string.report_form_text), style = MaterialTheme.typography.bodyMedium)
        Button(
            onClick = {
                val summary = parts?.let { report.summary(it) }.orEmpty()
                openInBrowser(context, issueUrl(BuildConfig.SOURCE_URL, summary))
            },
            Modifier.fillMaxWidth(),
        ) {
            OpensElsewhere(stringResource(R.string.report_open_github))
        }

        SectionTitle(stringResource(R.string.report_file_title))
        Text(stringResource(R.string.report_file_text), style = MaterialTheme.typography.bodyMedium)
        val ready = built != null
        FilledTonalButton(
            onClick = { built?.let { save.launch(it.fileName()) } },
            Modifier.fillMaxWidth(),
            enabled = ready,
        ) {
            Text(stringResource(R.string.report_save))
        }
        OutlinedButton(
            onClick = { built?.let { scope.launch { share(context, report.shareable(it)) } } },
            Modifier.fillMaxWidth(),
            enabled = ready,
        ) {
            OpensElsewhere(stringResource(R.string.report_share))
        }
        Text(
            stringResource(R.string.report_contents),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        InfoCard {
            if (built == null) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement =
                        Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
                    Text(stringResource(R.string.report_collecting))
                }
            } else {
                SelectionContainer {
                    Text(
                        built.text(),
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
}

private fun share(context: Context, uri: Uri) {
    val send =
        Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, null))
}
