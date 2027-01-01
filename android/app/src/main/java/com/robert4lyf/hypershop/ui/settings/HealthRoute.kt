package com.robert4lyf.hypershop.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.robert4lyf.hypershop.data.HealthAvailability
import com.robert4lyf.hypershop.data.HealthError
import com.robert4lyf.hypershop.data.HealthShare
import com.robert4lyf.hypershop.data.HealthStatus
import com.robert4lyf.hypershop.data.RemoveResult
import com.robert4lyf.hypershop.data.SyncResult
import com.robert4lyf.hypershop.di.AppContainer
import com.robert4lyf.hypershop.ui.common.ScreenHeader
import com.robert4lyf.hypershop.ui.common.SectionCard
import com.robert4lyf.hypershop.ui.common.SectionLabel
import com.robert4lyf.hypershop.ui.common.UiMessage
import com.robert4lyf.hypershop.ui.list.show
import com.robert4lyf.hypershop.ui.util.collectOnMain
import com.robert4lyf.hypershop.ui.util.factoryFor
import com.robert4lyf.hypershop.ui.util.onMain
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Settings › Health Connect, as the page shows it. */
data class HealthUi(
    /** Health Connect has been asked what is there and what is allowed; before that the page shows nothing to tap. */
    val loaded: Boolean = false,
    val availability: HealthAvailability = HealthAvailability.UNSUPPORTED,
    /** The permission to write nutrition is held now. */
    val allowed: Boolean = false,
    val status: HealthStatus = HealthStatus(),
    /** Something asked for on this page is under way. */
    val busy: Boolean = false,
    /** Health Connect's own page can be opened from here. */
    val canOpen: Boolean = false,
    val zone: ZoneId = ZoneId.systemDefault(),
) {
    val available: Boolean get() = availability == HealthAvailability.AVAILABLE
    val on: Boolean get() = status.enabled
}

/** What the page says. Here, and not in the composables, so that every sentence can be read and tested as a sentence. */
object HealthText {
    const val TITLE = "Health Connect"
    const val SWITCH = "Share meals with Health Connect"

    /** Exactly what is shared, and what is not. docs/design/health-connect.md, "What is shared". */
    val SHARED =
        listOf(
            "Each meal you log, as one nutrition entry: energy, protein, carbohydrate, fat and fibre, and when you ate it.",
            "Only figures that are complete. A partial estimate, a trace or “not known” is left out, never sent as 0.",
            "Not the meal's name, not the recipe, not your shopping list, and nothing else.",
            "They are estimates from ingredients, not measurements. Health Connect has no way to say so.",
            "Only meals you log from when you turn this on. HyperShop reads nothing there but what it wrote.",
        )

    const val ON = "Sharing is on. Meals you log from now on are shared."
    const val OFF = "Sharing is off. What was already shared stays in Health Connect."
    const val NOT_ALLOWED = "Not allowed, so nothing is shared."

    /** The one line that says how things stand. */
    fun state(ui: HealthUi): String {
        val s = ui.status
        return when {
            !ui.loaded -> ""
            ui.availability == HealthAvailability.UNSUPPORTED -> "Health Connect isn't on this phone, so meals can't be shared."
            ui.availability == HealthAvailability.NEEDS_UPDATE -> "Health Connect needs an update before meals can be shared."
            !s.enabled && s.stoppedBy == HealthShare.STOPPED_BY_RESTORE ->
                "Off. It was turned off when a backup was restored. Turn it on to share the meals you log from now on."
            !s.enabled -> "Off. Nothing is shared."
            !ui.allowed -> "On, but Health Connect doesn't let HyperShop write nutrition now. Nothing is being shared."
            s.failing > 0 -> "On. ${meals(s.failing)} couldn't be sent. HyperShop tries again when you open it, or tap Sync now."
            s.waiting > 0 -> "On. ${meals(s.waiting)} waiting to be sent."
            else -> "On. Up to date."
        }
    }

    /** What else there is to know, a line each; nothing that is nought. */
    fun details(ui: HealthUi): List<String> {
        val s = ui.status
        if (!ui.loaded) return emptyList()
        return listOfNotNull(
            when {
                s.shared == 0 -> null
                s.enabled -> "${entries(s.shared)} in Health Connect."
                else -> "${entries(s.shared)} shared earlier ${if (s.shared == 1) "is" else "are"} still in Health Connect."
            },
            "${entries(
                s.removedOutside,
            )} removed in Health Connect. HyperShop won't write ${if (s.removedOutside == 1) "it" else "them"} again."
                .takeIf { s.removedOutside > 0 },
            "${meals(
                s.notWritten,
            )} not shared: nothing complete is known of ${if (s.notWritten == 1) "it" else "them"}, or a figure is too large."
                .takeIf { s.notWritten > 0 },
            conflicts(s.conflicts).takeIf { s.conflicts > 0 },
            unverified(s.unverified, s.verified).takeIf { s.unverified > 0 },
            "HyperShop can't check what Health Connect holds here, so it can't tell when an entry is removed there."
                .takeIf { s.enabled && s.verified == false },
            s.lastSyncAt?.takeIf { s.enabled }?.let { "Last sent ${WHEN.format(Instant.ofEpochMilli(it).atZone(ui.zone))}." },
        )
    }

    fun synced(r: SyncResult): String =
        when (r) {
            SyncResult.DONE, SyncResult.IDLE -> "Up to date"
            SyncResult.MORE -> "Sending the rest"
            SyncResult.OFF -> "Sharing is off"
            SyncResult.BACKGROUND -> "Open HyperShop to share meals"
            SyncResult.NO_PERMISSION -> "Health Connect doesn't let HyperShop write nutrition now"
            SyncResult.UNAVAILABLE -> "Health Connect isn't available"
            SyncResult.FAILED -> "Couldn't send everything. It will be tried again."
        }

    /** Records that are there and are not this install's last write: said, and what would replace them. */
    fun conflicts(n: Int): String =
        "${entries(n)} in Health Connect ${if (n == 1) "is" else "are"} not what HyperShop last wrote (another install's, or from " +
            "before a backup was restored), so ${if (n == 1) "it was" else "they were"} left as ${if (n == 1) "it is" else "they are"}. " +
            "To replace ${if (n == 1) "it" else "them"}: Remove from Health Connect, then Share earlier meals."

    /** Meals held back because what Health Connect holds cannot be seen: why, and what would let them go. */
    fun unverified(
        n: Int,
        verified: Boolean?,
    ): String =
        if (verified == false) {
            "${meals(n)} from before ${if (n == 1) "is" else "are"} not shared: HyperShop can't check what Health Connect holds here, " +
                "and won't write over what it can't see."
        } else {
            "${meals(n)} from before ${if (n == 1) "waits" else "wait"} until HyperShop has seen one of its own entries in " +
                "Health Connect. Log a meal, and ${if (n == 1) "it follows" else "they follow"}."
        }

    fun removed(r: RemoveResult): String =
        when {
            r.error == HealthError.NO_PERMISSION || r.error == HealthError.UNAVAILABLE ->
                "Sharing is off. HyperShop can't remove its entries now: open Health Connect to remove them."
            r.error != null -> "Sharing is off. Removed ${entries(r.removed)}; the rest couldn't be removed. Try again."
            r.complete -> "Sharing is off. Removed ${entries(r.removed)} from Health Connect."
            r.retained > 0 ->
                "Sharing is off. Removed ${entries(r.removed)}; ${r.retained} may still be there. Open Health Connect to remove " +
                    "what is left."
            // Nothing is known to be left, and nothing shows that nothing is.
            else ->
                "Sharing is off. Removed ${entries(r.removed)}. HyperShop couldn't check that none are left: look in Health Connect."
        }

    /** Said before earlier meals are shared, where they cannot go yet: nothing is written over what cannot be seen. */
    fun earlierNeeds(verified: Boolean?): String? =
        when (verified) {
            true -> null
            false -> "HyperShop can't check what Health Connect holds here, so earlier meals won't be written."
            null -> "They wait until HyperShop has seen one of its own entries in Health Connect: log a meal after this, and they follow."
        }

    fun earlier(n: Int): String = if (n == 0) "No earlier meals to share" else "Sharing ${meals(n)} from earlier"

    fun days(
        days: Int,
        n: Int?,
    ): String = "The last $days days" + (n?.let { " · ${meals(it)}" } ?: "")

    private fun meals(n: Int) = if (n == 1) "1 meal" else "$n meals"

    private fun entries(n: Int) = if (n == 1) "1 entry" else "$n entries"

    private val WHEN = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.UK)
}

/**
 * Settings › Health Connect. Nothing here asks Health Connect for a permission except a tap on the switch or on "Allow
 * again" ([asks]); nothing is turned on without the permission; and every write is the app's, so leaving the page stops
 * none of it.
 */
class HealthViewModel(
    private val c: AppContainer,
) : ViewModel() {
    private data class Live(
        val loaded: Boolean = false,
        val availability: HealthAvailability = HealthAvailability.UNSUPPORTED,
        val allowed: Boolean = false,
        val busy: Boolean = false,
    )

    private val live = MutableStateFlow(Live())
    private val messages = Channel<UiMessage>(Channel.BUFFERED)
    val events: Flow<UiMessage> = messages.receiveAsFlow()

    /** The page is to ask Health Connect for the permission now: only ever the answer to a tap. */
    private val asking = Channel<Unit>(Channel.CONFLATED)
    val asks: Flow<Unit> = asking.receiveAsFlow()

    val ui: StateFlow<HealthUi> =
        combine(c.health.status, live) { status, l ->
            HealthUi(l.loaded, l.availability, l.allowed, status, l.busy, canOpen = c.healthLink.manage(c.context) != null)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HealthUi())

    /** Asks Health Connect how things stand. Each time the page is shown: the permission can be taken away elsewhere. */
    fun refresh() =
        viewModelScope.launch {
            c.awaitReady()
            look()
        }

    private suspend fun look() {
        val availability = c.health.availability()
        val allowed = availability == HealthAvailability.AVAILABLE && c.health.canWrite()
        live.update { it.copy(loaded = true, availability = availability, allowed = allowed) }
    }

    /** The switch. On asks for the permission if it is not held; off stops sharing and removes nothing. */
    fun setOn(on: Boolean) =
        work {
            look()
            when {
                !on -> {
                    c.health.disable()
                    messages.send(UiMessage(HealthText.OFF))
                }
                live.value.availability != HealthAvailability.AVAILABLE -> Unit
                live.value.allowed -> turnOn()
                else -> asking.send(Unit)
            }
        }

    /** "Allow again", with sharing on and the permission gone. */
    fun allow() = viewModelScope.launch { asking.send(Unit) }

    /** Health Connect's answer to [asks]. */
    fun answered(granted: Boolean) =
        work {
            look()
            when {
                !granted || !live.value.allowed -> messages.send(UiMessage(HealthText.NOT_ALLOWED))
                c.health.enabled() -> messages.send(UiMessage(HealthText.synced(c.health.sync(manual = true))))
                else -> turnOn()
            }
        }

    private suspend fun turnOn() {
        if (c.health.enable()) {
            messages.send(UiMessage(HealthText.ON))
            c.health.sync()
        } else {
            messages.send(UiMessage(HealthText.NOT_ALLOWED))
        }
    }

    fun syncNow() =
        work {
            val result = c.health.sync(manual = true)
            look()
            messages.send(UiMessage(HealthText.synced(result)))
        }

    /** How many meals "Share earlier meals" would share for each range it offers. */
    suspend fun earlier(): Map<Int, Int> {
        c.awaitReady()
        val today = c.today().toEpochDay()
        return HealthShare.BACKFILL_DAYS.associateWith { c.health.backfillCount(today, it) }
    }

    fun shareEarlier(days: Int) =
        work {
            val n = c.health.backfill(c.today().toEpochDay(), days)
            messages.send(UiMessage(HealthText.earlier(n)))
            if (n > 0) c.health.sync(manual = true)
        }

    fun remove() =
        work {
            val result = c.health.removeAll()
            look()
            messages.send(UiMessage(HealthText.removed(result), seconds = 6))
        }

    /** The app's own work, one thing at a time from this page: a screen left behind stops none of it. */
    private fun work(block: suspend () -> Unit) =
        c.applicationScope.launch {
            c.awaitReady()
            if (live.value.busy) return@launch
            live.update { it.copy(busy = true) }
            try {
                block()
            } finally {
                live.update { it.copy(busy = false) }
            }
        }
}

@Composable
fun HealthRoute(
    container: AppContainer,
    onBack: () -> Unit,
    /** The app's snackbar host; without one the screen shows its own. */
    snackbar: SnackbarHostState? = null,
) {
    val vm: HealthViewModel = viewModel(factory = factoryFor { HealthViewModel(container) })
    val ui by vm.ui.collectOnMain()
    val own = remember { SnackbarHostState() }
    val host = snackbar ?: own
    val context = LocalContext.current
    LaunchedEffect(vm, host) { onMain { vm.events.collect { show(container, host, it) } } }
    // Health Connect's own permission screen: launched by nothing but the view model's answer to a tap.
    val ask = rememberLauncherForActivityResult(remember(container) { container.healthLink.askToWrite() }) { vm.answered(it) }
    LaunchedEffect(vm) { onMain { vm.asks.collect { runCatching { ask.launch(Unit) }.onFailure { vm.answered(false) } } } }
    // Back from Health Connect, or from anywhere: what is allowed may have changed there.
    LifecycleResumeEffect(vm) {
        vm.refresh()
        onPauseOrDispose { }
    }
    HealthScreen(
        ui,
        onSwitch = { vm.setOn(it) },
        onAllow = { vm.allow() },
        onSync = { vm.syncNow() },
        earlier = { vm.earlier() },
        onEarlier = { vm.shareEarlier(it) },
        onRemove = { vm.remove() },
        onOpen = { container.healthLink.manage(context)?.let { runCatching { context.startActivity(it) } } },
        onBack = onBack,
        snackbar = own.takeIf { snackbar == null },
    )
}

/** The page, stateless: what is shared, the switch, how things stand, and the few things that can be asked for. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HealthScreen(
    ui: HealthUi,
    onSwitch: (Boolean) -> Unit = {},
    onAllow: () -> Unit = {},
    onSync: () -> Unit = {},
    earlier: suspend () -> Map<Int, Int> = { emptyMap() },
    onEarlier: (Int) -> Unit = {},
    onRemove: () -> Unit = {},
    onOpen: () -> Unit = {},
    onBack: () -> Unit = {},
    snackbar: SnackbarHostState? = null,
) {
    var confirmRemove by rememberSaveable { mutableStateOf(false) }
    var pickEarlier by rememberSaveable { mutableStateOf(false) }
    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Remove from Health Connect?") },
            text = {
                Text(
                    "Deletes the entries HyperShop wrote, and turns sharing off. Nothing else in Health Connect is touched, " +
                        "and your meal log here stays as it is.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    onRemove()
                }, modifier = Modifier.heightIn(min = 48.dp).testTag("health-remove-confirm")) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Keep") } },
        )
    }
    if (pickEarlier) {
        EarlierDialog(earlier, ui.status.verified, onShare = {
            pickEarlier = false
            onEarlier(it)
        }) { pickEarlier = false }
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().testTag("health")) {
                ScreenHeader(title = HealthText.TITLE, subtitle = "Share the meals you log", onBack = onBack, backTag = "health-back")
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    SectionCard {
                        SectionLabel("What is shared")
                        for (line in HealthText.SHARED) Text(line, style = MaterialTheme.typography.bodyMedium)
                    }
                    SectionCard(Modifier.testTag("health-sharing")) {
                        val can = ui.loaded && ui.available && !ui.busy
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .toggleable(value = ui.on, enabled = can, role = Role.Switch, onValueChange = onSwitch)
                                .testTag("health-switch"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                HealthText.SWITCH,
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyLarge,
                                color = if (can) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Switch(checked = ui.on, onCheckedChange = null, enabled = can)
                        }
                        Text(
                            HealthText.state(ui),
                            Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("health-state"),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        for (line in HealthText.details(ui)) {
                            Text(line, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (ui.loaded && ui.available) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (ui.on && !ui.allowed) {
                                    FilledTonalButton(
                                        onClick = onAllow,
                                        enabled = !ui.busy,
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("health-allow"),
                                    ) {
                                        Text("Allow again")
                                    }
                                }
                                if (ui.on && ui.allowed) {
                                    FilledTonalButton(
                                        onClick = onSync,
                                        enabled = !ui.busy,
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("health-sync"),
                                    ) {
                                        Text("Sync now")
                                    }
                                    OutlinedButton(
                                        onClick = { pickEarlier = true },
                                        enabled = !ui.busy,
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("health-earlier"),
                                    ) { Text("Share earlier meals") }
                                }
                            }
                        }
                    }
                    if (ui.loaded && (ui.available || ui.canOpen)) {
                        SectionCard {
                            SectionLabel("What is already there")
                            Text(
                                "Turning sharing off removes nothing. To take HyperShop's entries out of Health Connect, remove them " +
                                    "here or in Health Connect itself.",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (ui.available) {
                                    OutlinedButton(
                                        onClick = { confirmRemove = true },
                                        enabled = !ui.busy,
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("health-remove"),
                                    ) { Text("Remove from Health Connect") }
                                }
                                if (ui.canOpen) {
                                    TextButton(
                                        onClick = onOpen,
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("health-open"),
                                    ) { Text("Open Health Connect") }
                                }
                            }
                        }
                    }
                }
            }
            snackbar?.let { SnackbarHost(it, Modifier.align(Alignment.BottomCenter)) }
        }
    }
}

/** "Share earlier meals": how far back, with how many meals that is, and nothing sent until "Share". */
@Composable
private fun EarlierDialog(
    earlier: suspend () -> Map<Int, Int>,
    verified: Boolean?,
    onShare: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var counts by remember { mutableStateOf<Map<Int, Int>?>(null) }
    var days by rememberSaveable { mutableStateOf(HealthShare.BACKFILL_DAYS.first()) }
    LaunchedEffect(Unit) { counts = earlier() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Share earlier meals") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Meals you logged before sharing was on. Only complete figures are shared, and an entry already in " +
                        "Health Connect is left as it is.",
                )
                HealthText.earlierNeeds(verified)?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("health-earlier-needs"))
                }
                Column(Modifier.selectableGroup()) {
                    for (d in HealthShare.BACKFILL_DAYS) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .selectable(selected = days == d, role = Role.RadioButton, onClick = { days = d })
                                .testTag("health-earlier-$d"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            RadioButton(selected = days == d, onClick = null)
                            Text(HealthText.days(d, counts?.get(d)))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onShare(days) },
                enabled = (counts?.get(days) ?: 0) > 0,
                modifier = Modifier.heightIn(min = 48.dp).testTag("health-earlier-confirm"),
            ) { Text("Share") }
        },
        dismissButton = { TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) { Text("Not now") } },
    )
}
