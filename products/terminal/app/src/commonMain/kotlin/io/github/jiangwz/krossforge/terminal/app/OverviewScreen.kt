package io.github.jiangwz.krossforge.terminal.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.jiangwz.krossforge.presentation.appframe.LanguageMode
import io.github.jiangwz.krossforge.presentation.appframe.ThemeMode
import io.github.jiangwz.krossforge.presentation.designsystem.KrossForgeColumnScrollbar
import io.github.jiangwz.krossforge.presentation.designsystem.KrossForgeLazyListScrollbar
import io.github.jiangwz.krossforge.terminal.app.resources.Res
import io.github.jiangwz.krossforge.terminal.app.resources.add_target
import io.github.jiangwz.krossforge.terminal.app.resources.all_targets
import io.github.jiangwz.krossforge.terminal.app.resources.auth_failed
import io.github.jiangwz.krossforge.terminal.app.resources.browser
import io.github.jiangwz.krossforge.terminal.app.resources.cellular
import io.github.jiangwz.krossforge.terminal.app.resources.changed
import io.github.jiangwz.krossforge.terminal.app.resources.check_now
import io.github.jiangwz.krossforge.terminal.app.resources.checking
import io.github.jiangwz.krossforge.terminal.app.resources.connected
import io.github.jiangwz.krossforge.terminal.app.resources.dark
import io.github.jiangwz.krossforge.terminal.app.resources.degraded
import io.github.jiangwz.krossforge.terminal.app.resources.empty_hint
import io.github.jiangwz.krossforge.terminal.app.resources.empty_title
import io.github.jiangwz.krossforge.terminal.app.resources.ethernet
import io.github.jiangwz.krossforge.terminal.app.resources.failures
import io.github.jiangwz.krossforge.terminal.app.resources.host
import io.github.jiangwz.krossforge.terminal.app.resources.language
import io.github.jiangwz.krossforge.terminal.app.resources.last_check
import io.github.jiangwz.krossforge.terminal.app.resources.light
import io.github.jiangwz.krossforge.terminal.app.resources.no_match
import io.github.jiangwz.krossforge.terminal.app.resources.offline
import io.github.jiangwz.krossforge.terminal.app.resources.online
import io.github.jiangwz.krossforge.terminal.app.resources.other_transport
import io.github.jiangwz.krossforge.terminal.app.resources.patrol
import io.github.jiangwz.krossforge.terminal.app.resources.patrol_hint
import io.github.jiangwz.krossforge.terminal.app.resources.server_error
import io.github.jiangwz.krossforge.terminal.app.resources.system
import io.github.jiangwz.krossforge.terminal.app.resources.targets
import io.github.jiangwz.krossforge.terminal.app.resources.theme
import io.github.jiangwz.krossforge.terminal.app.resources.unchecked
import io.github.jiangwz.krossforge.terminal.app.resources.unknown
import io.github.jiangwz.krossforge.terminal.app.resources.unreachable
import io.github.jiangwz.krossforge.terminal.domain.Endpoint
import io.github.jiangwz.krossforge.terminal.domain.EndpointProbeStatus
import io.github.jiangwz.krossforge.terminal.domain.HostNetworkState
import io.github.jiangwz.krossforge.terminal.domain.HostNetworkStatus
import io.github.jiangwz.krossforge.terminal.domain.NetworkTransport
import io.github.jiangwz.krossforge.terminal.domain.ProbeRecord
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

@Composable
internal fun Header(onLanguage: (LanguageMode) -> Unit, onTheme: (ThemeMode) -> Unit) {
    FlowRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier.size(40.dp).background(Color(0xFF143657), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(">_", color = Color(0xFF7BE8CF), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
            }
            Text("KrossForge Terminal", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        FlowRow {
            Picker(label(Res.string.language), LanguageMode.entries, {
                when (it) {
                    LanguageMode.System -> label(Res.string.system)
                    LanguageMode.English -> "English"
                    LanguageMode.Chinese -> "简体中文"
                    LanguageMode.Japanese -> "日本語"
                }
            }, onLanguage)
            Picker(label(Res.string.theme), ThemeMode.entries, {
                label(when (it) {
                    ThemeMode.System -> Res.string.system
                    ThemeMode.Light -> Res.string.light
                    ThemeMode.Dark -> Res.string.dark
                })
            }, onTheme)
        }
    }
}

@Composable
private fun <T> Picker(title: String, choices: List<T>, name: @Composable (T) -> String, onPick: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }) { Text("$title ▾") }
        DropdownMenu(expanded, { expanded = false }) {
            choices.forEach { option ->
                DropdownMenuItem(text = { Text(name(option)) }, onClick = {
                    expanded = false
                    onPick(option)
                })
            }
        }
    }
}

@Composable
internal fun OverviewScreen(
    model: TerminalScopeViewModel,
    targets: List<Target>,
    host: HostNetworkState?,
    platform: String,
    web: Boolean,
    header: @Composable () -> Unit,
    add: () -> Unit,
    open: (String) -> Unit,
) {
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedStatus = filter?.let { raw -> EndpointProbeStatus.entries.firstOrNull { it.name == raw } }
    val shown = targets.filter { selectedStatus == null || it.status == selectedStatus }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 840.dp
        val inset = if (wide) 32.dp else 16.dp
        val compactHeader = !wide || maxHeight < 480.dp
        Column(Modifier.fillMaxSize()) {
            if (!compactHeader) Box(Modifier.padding(horizontal = inset, vertical = 20.dp)) { header() }
            Row(
                Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(26.dp),
            ) {
                if (wide) {
                    val hostScrollState = rememberScrollState()
                    Box(Modifier.padding(start = inset).width(310.dp).fillMaxHeight()) {
                        Column(
                            Modifier
                                .matchParentSize()
                                .verticalScroll(hostScrollState)
                                .padding(end = 12.dp),
                        ) {
                            if (compactHeader) header()
                            HostPanel(host, platform, web, model)
                        }
                        KrossForgeColumnScrollbar(
                            scrollState = hostScrollState,
                            modifier = Modifier.matchParentSize(),
                        )
                    }
                }
                val listState = rememberLazyListState()
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.matchParentSize().testTag("terminal-overview-list"),
                        contentPadding = PaddingValues(start = if (wide) 0.dp else inset, end = inset),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        if (!wide) {
                            item { Box(Modifier.padding(top = 12.dp)) { header() } }
                            item { HostPanel(host, platform, web, model) }
                        }
                        item {
                            FlowRow(
                                Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                                itemVerticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "${label(Res.string.targets)}  ${shown.size}",
                                    style = MaterialTheme.typography.titleLarge,
                                )
                                FlowRow {
                                    Picker(
                                        statusLabel(selectedStatus),
                                        listOf(null) + EndpointProbeStatus.entries,
                                        { statusLabel(it) },
                                    ) { filter = it?.name }
                                    Button(add, Modifier.testTag("add-target")) {
                                        Text("+  " + label(Res.string.add_target))
                                    }
                                }
                            }
                        }
                        if (shown.isEmpty()) item { EmptyPanel(targets.isEmpty()) }
                        items(shown, key = { it.endpoint.id }) { target ->
                            TargetCard(model, target) { open(target.endpoint.id) }
                        }
                        item { Spacer(Modifier.height(20.dp)) }
                    }
                    KrossForgeLazyListScrollbar(
                        listState = listState,
                        modifier = Modifier.matchParentSize(),
                    )
                }
            }
        }
    }
}

@Composable
private fun HostPanel(host: HostNetworkState?, platform: String, web: Boolean, model: TerminalScopeViewModel) {
    val accent = when (host?.status) {
        HostNetworkStatus.Online -> Color(0xFF74EDC9)
        HostNetworkStatus.Offline -> Color(0xFFFFB49F)
        else -> Color(0xFFCCDCF1)
    }
    Column(
        Modifier.fillMaxWidth().background(
            Brush.linearGradient(listOf(Color(0xFF10253E), Color(0xFF174969))),
            RoundedCornerShape(22.dp),
        ).padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(label(Res.string.host), color = Color.White, style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Canvas(Modifier.size(32.dp)) {
                drawCircle(accent.copy(alpha = 0.25f))
                drawCircle(accent, radius = size.width * 0.31f, style = Stroke(width = 1.5.dp.toPx()))
                drawCircle(accent, radius = size.width * 0.14f)
            }
            val status = when (host?.status) {
                HostNetworkStatus.Online -> Res.string.online
                HostNetworkStatus.Offline -> Res.string.offline
                else -> Res.string.unknown
            }
            Text(label(status), color = accent, style = MaterialTheme.typography.headlineMedium)
        }
        Text(if (web) label(Res.string.browser) else transport(host?.transport), color = Color.White)
        Text(platform, color = Color(0xFFCCE2F8), style = MaterialTheme.typography.bodyMedium)
        HorizontalDivider(color = Color.White.copy(alpha = 0.2f))
        Text(label(Res.string.changed) + "  " + timestamp(host?.changedAtMillis), color = Color.White,
            style = MaterialTheme.typography.bodySmall)
    }
    Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label(Res.string.patrol), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Switch(model.patrol, { model.patrol = it })
    }
    Text(label(Res.string.patrol_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    Spacer(Modifier.height(12.dp))
}

@Composable
private fun EmptyPanel(first: Boolean) {
    Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(
            Modifier.fillMaxWidth().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val ink = MaterialTheme.colorScheme.primary
            Canvas(Modifier.size(132.dp, 72.dp)) {
                val left = Offset(0.13f * size.width, center.y)
                val right = Offset(size.width - left.x, center.y)
                drawLine(ink.copy(alpha = 0.45f), left, right, 2.dp.toPx())
                listOf(left, right, center).forEach {
                    drawCircle(ink, 5.dp.toPx(), it)
                    drawCircle(ink, 11.dp.toPx(), it, style = Stroke(2.dp.toPx()))
                }
                drawCircle(ink.copy(alpha = 0.22f), 21.dp.toPx(), style = Stroke(2.dp.toPx()))
                drawCircle(ink.copy(alpha = 0.12f), 31.dp.toPx(), style = Stroke(2.dp.toPx()))
            }
            Text(label(if (first) Res.string.empty_title else Res.string.no_match),
                style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            if (first) Text(label(Res.string.empty_hint), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun TargetCard(model: TerminalScopeViewModel, target: Target, open: () -> Unit) {
    Card(onClick = open, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(target.endpoint.name, style = MaterialTheme.typography.titleLarge)
            Text(target.endpoint.url.substringBefore('?'), style = MaterialTheme.typography.bodyMedium)
            Text("${label(Res.string.last_check)}  ${timestamp(target.latest?.checkedAtMillis)}")
            Text("${label(Res.string.failures)}  ${target.summary.consecutiveFailures}")
            FlowRow(
                Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                val record = target.latest
                Text(if (record == null) label(Res.string.unchecked) else record.description(), fontWeight = FontWeight.Bold)
                ProbeButton(model, target.endpoint)
            }
        }
    }
}

@Composable
internal fun ProbeButton(model: TerminalScopeViewModel, endpoint: Endpoint) {
    val access = LocalNetworkAccess.current
    val scope = rememberCoroutineScope()
    val busy = endpoint.id in model.probing
    FilledTonalButton({
        scope.launch {
            if (!endpoint.requiresLanAccess || access()) model.probe(endpoint.id) else model.notices.post(Notice.Denied)
        }
    }, enabled = !busy, modifier = Modifier.testTag("probe")) {
        Text(label(if (busy) Res.string.checking else Res.string.check_now))
    }
}

internal fun timestamp(millis: Long?): String {
    if (millis == null) return "—"
    val time = Instant.fromEpochMilliseconds(millis).toLocalDateTime(TimeZone.currentSystemDefault())
    val hh = time.hour.toString().padStart(2, '0')
    val mm = time.minute.toString().padStart(2, '0')
    val ss = time.second.toString().padStart(2, '0')
    return "${time.date} $hh:$mm:$ss"
}

@Composable
internal fun ProbeRecord.description(): String =
    "${statusLabel(status)} · $latencyMillis ms" + (httpStatus?.let { " · HTTP $it" } ?: "")

@Composable
private fun statusLabel(status: EndpointProbeStatus?) = label(
    when (status) {
        null -> Res.string.all_targets
        EndpointProbeStatus.Connected -> Res.string.connected
        EndpointProbeStatus.Degraded -> Res.string.degraded
        EndpointProbeStatus.Unreachable -> Res.string.unreachable
        EndpointProbeStatus.ServerError -> Res.string.server_error
        EndpointProbeStatus.AuthFailed -> Res.string.auth_failed
        EndpointProbeStatus.Unknown -> Res.string.unknown
    },
)

@Composable
private fun transport(value: NetworkTransport?) = when (value) {
    NetworkTransport.Wifi -> "Wi-Fi"
    NetworkTransport.Cellular -> label(Res.string.cellular)
    NetworkTransport.Ethernet -> label(Res.string.ethernet)
    NetworkTransport.Other -> label(Res.string.other_transport)
    else -> label(Res.string.unknown)
}
