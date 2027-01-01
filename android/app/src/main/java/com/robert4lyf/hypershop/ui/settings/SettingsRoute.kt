package com.robert4lyf.hypershop.ui.settings

import android.app.Activity
import android.content.ClipboardManager
import android.net.Uri
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.LocalDining
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Watch
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.robert4lyf.hypershop.backup.BackupManager
import com.robert4lyf.hypershop.claude.ClaudeModel
import com.robert4lyf.hypershop.core.merge.UnitsSetting
import com.robert4lyf.hypershop.core.model.AisleCode
import com.robert4lyf.hypershop.di.AppContainer
import com.robert4lyf.hypershop.settings.ThemeMode
import com.robert4lyf.hypershop.ui.common.AisleBadge
import com.robert4lyf.hypershop.ui.common.DragHandle
import com.robert4lyf.hypershop.ui.common.EdgeDivider
import com.robert4lyf.hypershop.ui.common.InfoBanner
import com.robert4lyf.hypershop.ui.common.PillShape
import com.robert4lyf.hypershop.ui.common.ReorderColumn
import com.robert4lyf.hypershop.ui.common.ReorderScroll
import com.robert4lyf.hypershop.ui.common.ScreenHeader
import com.robert4lyf.hypershop.ui.common.SectionCard
import com.robert4lyf.hypershop.ui.common.SectionLabel
import com.robert4lyf.hypershop.ui.common.Tone
import com.robert4lyf.hypershop.ui.common.basilSegmentedColors
import com.robert4lyf.hypershop.ui.common.moveActions
import com.robert4lyf.hypershop.ui.common.rememberReorderState
import com.robert4lyf.hypershop.ui.common.reorderActions
import com.robert4lyf.hypershop.ui.common.shareNote
import com.robert4lyf.hypershop.ui.list.show
import com.robert4lyf.hypershop.ui.theme.Brand
import com.robert4lyf.hypershop.ui.theme.LocalDarkTheme
import com.robert4lyf.hypershop.ui.theme.cardEdge
import com.robert4lyf.hypershop.ui.util.collectOnMain
import com.robert4lyf.hypershop.ui.util.factoryFor
import com.robert4lyf.hypershop.ui.util.onMain
import com.robert4lyf.hypershop.ui.util.rememberMainScope
import kotlinx.coroutines.launch
import java.util.Locale

data class SettingsActions(
    val onUnits: (UnitsSetting) -> Unit = {},
    val onTheme: (ThemeMode) -> Unit = {},
    val onRemoveStaple: (String) -> Unit = {},
    /** "Ran out" on a staple: on the list once, still always at home (missing 5 of the review). */
    val onRanOut: (String) -> Unit = {},
    /** Aisles: which store's order is being edited (missing 4 of the review). */
    val onEditStore: (Long) -> Unit = {},
    val onRenameStore: (Long, String) -> Unit = { _, _ -> },
    val onMoveAisle: (AisleCode, Int) -> Unit = { _, _ -> },
    /** "Move to top" (0) / "Move to bottom" (last). */
    val onMoveAisleTo: (AisleCode, Int) -> Unit = { _, _ -> },
    /** Step AC: a group within an aisle, by places, and to a place (the same controls as the aisles'). */
    val onMoveGroup: (AisleCode, String?, Int) -> Unit = { _, _, _ -> },
    val onMoveGroupTo: (AisleCode, String?, Int) -> Unit = { _, _, _ -> },
    val onResetAisles: () -> Unit = {},
    /** "Try again" under the watch status, offered while the link is down. */
    val onWatchRetry: () -> Unit = {},
    val onSaveKey: (String) -> Unit = {},
    val onTestKey: () -> Unit = {},
    val onRemoveKey: () -> Unit = {},
    val onDismissKeyLost: () -> Unit = {},
    val onModel: (ClaudeModel) -> Unit = {},
    val onClaudeAlways: (Boolean) -> Unit = {},
    val onMonthlyCap: (String) -> Boolean = { true },
    val onDailyCalls: (String) -> Boolean = { true },
    val onDebugLog: (Boolean) -> Unit = {},
    val onRefreshLog: () -> Unit = {},
    val onLibrary: () -> Unit = {},
    /** Nutrition › Your usual foods: what was asked to be remembered for every recipe. */
    val onUsual: () -> Unit = {},
    /** Health Connect: sharing the meals you log, on a page of its own (Stage 4C). */
    val onHealth: () -> Unit = {},
    /** Aisles › Walking order: its own screen (UX review 22). */
    val onAisles: () -> Unit = {},
    /** Advanced › Voice test: a developer harness, offered in debug builds only (null hides it). */
    val onVoiceTest: (() -> Unit)? = null,
    /** Debug builds only. */
    val onDebug: (() -> Unit)? = null,
    /** Data: the file pickers (Storage Access Framework) are the route's; the view model gets the Uri. */
    val onBackup: () -> Unit = {},
    val onRestore: () -> Unit = {},
    val onConfirmRestore: () -> Unit = {},
    val onCancelRestore: () -> Unit = {},
    /** Data › Clear shopping history: past trips behind Buy again. */
    val onClearHistory: () -> Unit = {},
    /** Data › the "This is wrong" notes: share them all, or delete them. */
    val onShareWrongNotes: () -> Unit = {},
    val onDeleteWrongNotes: () -> Unit = {},
)

@Composable
fun SettingsRoute(
    container: AppContainer,
    onDebug: (() -> Unit)?,
    onLibrary: () -> Unit = {},
    onAisles: () -> Unit = {},
    onUsual: () -> Unit = {},
    onHealth: () -> Unit = {},
    onVoiceTest: (() -> Unit)? = null,
    /** The app's snackbar host; without one the screen shows its own. */
    snackbar: SnackbarHostState? = null,
    /** Step Q: Settings is reached from the gear on a main screen; this goes back there. */
    onBack: (() -> Unit)? = null,
) {
    val vm: SettingsViewModel = viewModel(factory = factoryFor { SettingsViewModel(container) })
    val ui by vm.ui.collectOnMain()
    val own = remember { SnackbarHostState() }
    val host = snackbar ?: own
    LaunchedEffect(vm, host) { onMain { vm.events.collect { show(container, host, it) } } }
    // The user picks where the backup goes and which file to restore; the app never sees any other file.
    val createBackup =
        rememberLauncherForActivityResult(
            ActivityResultContracts.CreateDocument("application/zip"),
        ) { uri: Uri? -> uri?.let(vm::backupTo) }
    val scope = rememberMainScope()
    val context = LocalContext.current
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? -> uri?.let(vm::inspectRestore) }
    SettingsScreen(
        ui,
        SettingsActions(
            onUnits = { vm.setUnits(it) },
            onTheme = { vm.setTheme(it) },
            onRemoveStaple = { vm.removeStaple(it) },
            onRanOut = { vm.ranOut(it) },
            onMoveAisle = { a, d -> vm.moveAisle(a, d) },
            onMoveAisleTo = { a, i -> vm.moveAisleTo(a, i) },
            onMoveGroup = { a, g, by -> vm.moveGroup(a, g, by) },
            onMoveGroupTo = { a, g, i -> vm.moveGroupTo(a, g, i) },
            onResetAisles = { vm.resetAisleOrder() },
            onWatchRetry = { vm.retryWatch() },
            onSaveKey = { vm.saveKey(it) },
            onTestKey = { vm.testKey() },
            onRemoveKey = { vm.removeKey() },
            onDismissKeyLost = { vm.dismissKeyLost() },
            onModel = { vm.setModel(it) },
            onClaudeAlways = { vm.setClaudeAlways(it) },
            onMonthlyCap = vm::setMonthlyCap,
            onDailyCalls = vm::setDailyCalls,
            onDebugLog = { vm.setDebugLog(it) },
            onRefreshLog = { vm.refreshLog() },
            onDebug = onDebug,
            onLibrary = onLibrary,
            onUsual = onUsual,
            onHealth = onHealth,
            onAisles = onAisles,
            onVoiceTest = onVoiceTest,
            onBackup = { createBackup.launch(BackupManager.suggestedName(container.clock())) },
            onRestore = {
                openBackup.launch(
                    arrayOf("application/zip", "application/json", "application/octet-stream", "text/plain", "*/*"),
                )
            },
            onConfirmRestore = vm::confirmRestore,
            onCancelRestore = vm::cancelRestore,
            onClearHistory = vm::clearHistory,
            onShareWrongNotes = { scope.launch { shareNote(context, vm.wrongNotesText()) } },
            onDeleteWrongNotes = { vm.deleteWrongNotes() },
        ),
        snackbar = own.takeIf { snackbar == null },
        onBack = onBack,
    )
}

/** Settings, stateless, grouped as PLAN §3.5: List, Aisles, Watch, Claude, Advanced. Each group is a card. */
@Composable
fun SettingsScreen(
    ui: SettingsUi,
    actions: SettingsActions,
    /** A host to draw at the bottom, when the app's isn't in reach. */
    snackbar: SnackbarHostState? = null,
    onBack: (() -> Unit)? = null,
) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize()) {
            LazyColumn(
                // The keyboard must not cover "Save and test" or a cap's "Set" button.
                Modifier.fillMaxSize().imePadding().testTag("settings"),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item(key = "top") {
                    ScreenHeader(title = "Settings", onBack = onBack, backTag = "settings-back")
                }
                // Nothing below the header until the saved settings are in, so no control jumps.
                if (!ui.loaded) {
                    item(key = "loading") {
                        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(Modifier.testTag("settings-loading"))
                        }
                    }
                    return@LazyColumn
                }
                // Step AD.1: the walking order first, so it is in reach without scrolling.
                card("Aisles", Icons.Rounded.Route, hue = 30f) { AislesRow(actions) }
                card("Appearance", Icons.Rounded.Palette, hue = 300f) { AppearanceGroup(ui, actions) }
                card("List", Icons.Rounded.Tune, hue = 140f) { ListGroup(ui, actions) }
                card("Ingredients", Icons.Rounded.LocalDining, hue = 95f) {
                    IngredientsGroup(actions)
                    EdgeDivider()
                    UsualRow(actions)
                }
                card("Watch", Icons.Rounded.Watch, hue = 205f) { WatchGroup(ui, actions) }
                card("Claude", Icons.Rounded.AutoAwesome, hue = 265f) {
                    KeySection(ui, actions)
                    EdgeDivider()
                    ClaudeAlwaysSection(ui, actions)
                    EdgeDivider()
                    CapsSection(ui, actions)
                }
                card("Health Connect", Icons.Rounded.FavoriteBorder, hue = 350f) { HealthRow(actions) }
                card("Data", Icons.Rounded.SaveAlt, hue = 45f) { DataGroup(ui, actions) }
                card("Advanced", Icons.Rounded.Code, hue = 180f) {
                    AdvancedGroup(ui, actions)
                    EdgeDivider()
                    ModelSection(ui, actions)
                }
            }
            snackbar?.let { SnackbarHost(it, Modifier.align(Alignment.BottomCenter)) }
        }
    }
    ui.restorePrompt?.let { p ->
        val date = android.text.format.DateFormat.getMediumDateFormat(LocalContext.current).format(java.util.Date(p.createdAt))
        AlertDialog(
            onDismissRequest = actions.onCancelRestore,
            icon = { Icon(Icons.Rounded.SaveAlt, contentDescription = null) },
            title = { Text("Restore this backup?") },
            text = {
                Text(
                    "From $date: ${if (p.recipes == 1) "1 recipe" else "${p.recipes} recipes"}" +
                        (
                            if (p.photos == 0) {
                                ""
                            } else if (p.photos == 1) {
                                ", 1 photo"
                            } else {
                                ", ${p.photos} photos"
                            }
                        ) + " and " +
                        "${if (p.itemsOnList == 1) "1 item" else "${p.itemsOnList} items"} on the list.\n\n" +
                        when (p.missingPhotos) {
                            0 -> ""
                            1 -> "1 recipe photo isn't in this backup and will be missing.\n\n"
                            else -> "${p.missingPhotos} recipe photos aren't in this backup and will be missing.\n\n"
                        } +
                        "Everything on this phone is replaced (Undo is offered afterwards). Your Claude key stays as it is.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = actions.onConfirmRestore,
                    modifier = Modifier.testTag("restore-confirm"),
                ) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = actions.onCancelRestore) { Text("Cancel") } },
        )
    }
    if (ui.keyLost) {
        AlertDialog(
            onDismissRequest = actions.onDismissKeyLost,
            icon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
            title = { Text("Claude key removed") },
            text = { Text("The saved key couldn't be unlocked. Enter it again.") },
            confirmButton = { TextButton(onClick = actions.onDismissKeyLost) { Text("OK") } },
        )
    }
}

private fun LazyListScope.card(
    title: String,
    icon: ImageVector,
    hue: Float,
    content: @Composable () -> Unit,
) = item(key = "group-$title") {
    SectionCard {
        // Each group has its own colour, so the page reads as sections at a glance.
        val dark = LocalDarkTheme.current
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(Brand.tint(hue, dark)),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, contentDescription = null, tint = Brand.strong(hue, dark), modifier = Modifier.size(20.dp)) }
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
        }
        content()
    }
}

@Composable
private fun SwitchRow(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun IngredientsGroup(actions: SettingsActions) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = actions.onLibrary)
            .testTag("open-library"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Ingredient library", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The way to sharing logged meals with Health Connect: what is shared, the switch and its status, on a page of its own. */
@Composable
private fun HealthRow(actions: SettingsActions) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = actions.onHealth)
            .testTag("open-health"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Share meals", style = MaterialTheme.typography.bodyLarge)
            Text(
                "The meals you log, for other apps to read. Off unless you turn it on.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The way to what was asked to be remembered for recipe nutrition: a list of its own, to change, forget or reset. */
@Composable
private fun UsualRow(actions: SettingsActions) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = actions.onUsual)
            .testTag("open-usual"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Your usual foods", style = MaterialTheme.typography.bodyLarge)
            Text(
                "Foods and weights remembered for recipe nutrition.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppearanceGroup(
    ui: SettingsUi,
    actions: SettingsActions,
) {
    SectionLabel("Theme")
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().testTag("theme")) {
        THEME_LABELS.forEachIndexed { i, (t, label) ->
            SegmentedButton(
                selected = ui.theme == t,
                // No checkmark: it would push the label sideways on every switch; the fill says which is on.
                icon = {},
                onClick = { actions.onTheme(t) },
                shape = SegmentedButtonDefaults.itemShape(i, THEME_LABELS.size),
                colors = basilSegmentedColors(),
            ) { Text(label) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun ListGroup(
    ui: SettingsUi,
    actions: SettingsActions,
) {
    SectionLabel("Units")
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        UNIT_LABELS.forEachIndexed { i, (u, label) ->
            SegmentedButton(
                selected = ui.units == u,
                icon = {},
                onClick = { actions.onUnits(u) },
                shape = SegmentedButtonDefaults.itemShape(i, UNIT_LABELS.size),
                colors = basilSegmentedColors(),
            ) { Text(label) }
        }
    }
    Spacer(Modifier.height(4.dp))
    SectionLabel("Always at home")
    if (ui.staples.isEmpty()) {
        Hint("None")
    } else {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (s in ui.staples) StapleChip(s, onRanOut = { actions.onRanOut(s) }) { actions.onRemoveStaple(s) }
        }
    }
}

/**
 * Step AC: a staple is one chip, its name only (no icons in it). A tap opens its two actions: "Add to list once"
 * (ran out this time, still a staple) and "Remove" (no longer always at home).
 */
@Composable
private fun StapleChip(
    name: String,
    onRanOut: () -> Unit = {},
    onRemove: () -> Unit,
) {
    var menu by remember { mutableStateOf(false) }
    Box {
        // A soft green, not grey: these are live settings, not disabled chips.
        Surface(
            shape = PillShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier =
                Modifier
                    .heightIn(min = 48.dp)
                    .clip(PillShape)
                    .clickable(onClickLabel = "Show actions", role = Role.Button) { menu = true }
                    .testTag("staple-$name"),
        ) {
            Box(Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                Text(name.replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelLarge)
            }
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text("Add to list once") },
                onClick = {
                    menu = false
                    onRanOut()
                },
                modifier = Modifier.testTag("ran-out-$name"),
            )
            DropdownMenuItem(
                text = { Text("Remove") },
                onClick = {
                    menu = false
                    onRemove()
                },
                modifier = Modifier.testTag("remove-staple-$name"),
            )
        }
    }
}

/** The way to the walking order: a 16-row reorder list made Settings long (UX review 22), so it has its own screen. */
@Composable
private fun AislesRow(actions: SettingsActions) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = actions.onAisles)
            .testTag("open-aisles"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Walking order", style = MaterialTheme.typography.bodyLarge)
            Text(
                "The aisles, and the groups in them, in the order you walk the store.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * The aisles in walking order and Reset: the body of [AislesScreen]. Step AD.1: each row is moved by its drag handle
 * (TalkBack: Move up / down / to top / to bottom; Ctrl or Alt + arrows on the handle). An aisle's ⌄, at its start,
 * opens its groups, which move the same way within it.
 */
@Composable
internal fun AislesGroup(
    ui: SettingsUi,
    actions: SettingsActions,
    scroll: ReorderScroll? = null,
) {
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    // Step AC: the aisles opened to show their groups.
    var open by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val aisles = rememberReorderState()
    ReorderColumn(
        ui.aisles,
        key = { it },
        onMove = { a, i -> actions.onMoveAisleTo(a, i) },
        state = aisles,
        scroll = scroll,
        spacing = 4.dp,
    ) { a, i, handle, held ->
        val groups = ui.groups[a].orEmpty()
        val opened = a.name in open
        Surface(
            color = if (held) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent,
            shape = MaterialTheme.shapes.medium,
            shadowElevation = if (held) 4.dp else 0.dp,
        ) {
            Column {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .reorderActions(moveActions(a.displayName, i, ui.aisles.size) { actions.onMoveAisleTo(a, it) })
                        .testTag("aisle-row-${a.name}"),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // The chevron sits beside the name, away from the handle, so it can't be taken for a move.
                    if (groups.isNotEmpty()) {
                        IconButton(
                            onClick = { open = if (opened) open - a.name else open + a.name },
                            modifier = Modifier.testTag("groups-${a.name}"),
                        ) {
                            Icon(
                                if (opened) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = (if (opened) "Hide the groups in " else "Show the groups in ") + a.displayName,
                            )
                        }
                    } else {
                        Spacer(Modifier.width(48.dp))
                    }
                    AisleBadge(a, size = 40.dp)
                    Text(a.displayName, Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
                    DragHandle(handle, "drag-${a.name}")
                }
                if (opened) GroupOrder(a, groups, actions, scroll)
            }
        }
    }
    TextButton(onClick = { confirmReset = true }, modifier = Modifier.testTag("reset-aisles")) { Text("Reset order") }
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset the aisle order?") },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    actions.onResetAisles()
                }) { Text("Reset") }
            },
            dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("Keep") } },
        )
    }
}

/**
 * Step AC: the groups of an opened aisle; Step AD.1: each moved by its handle, within its aisle only. Things in no group
 * are one more row, "Everything else", last until it is moved.
 */
@Composable
private fun GroupOrder(
    aisle: AisleCode,
    groups: List<String?>,
    actions: SettingsActions,
    scroll: ReorderScroll?,
) {
    val state = rememberReorderState()
    ReorderColumn(
        groups,
        key = { it ?: NO_GROUP },
        onMove = { g, i -> actions.onMoveGroupTo(aisle, g, i) },
        state = state,
        scroll = scroll,
    ) { group, j, handle, held ->
        val name = group ?: "Everything else"
        val tag = "${aisle.name}-${group ?: "none"}"
        Surface(
            color = if (held) MaterialTheme.colorScheme.surfaceVariant else Color.Transparent,
            shape = MaterialTheme.shapes.small,
            shadowElevation = if (held) 4.dp else 0.dp,
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .padding(start = 100.dp)
                    .reorderActions(moveActions(name, j, groups.size) { actions.onMoveGroupTo(aisle, group, it) })
                    .testTag("group-$tag"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                DragHandle(handle, "drag-group-$tag")
            }
        }
    }
}

/** The key of the "Everything else" row: the null group, as a reorder key. */
private const val NO_GROUP = "\u0000none"

/** Back up to a file the user picks, or restore from one; what travels and what never does. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DataGroup(
    ui: SettingsUi,
    actions: SettingsActions,
) {
    Hint(ui.backupHealth ?: "No successful manual backup recorded on this installation.")
    // Under each other where they don't fit beside: at large text "Restore" had no room for its own name.
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(
            onClick = actions.onBackup,
            enabled = !ui.dataBusy,
            modifier = Modifier.testTag("backup"),
        ) { Text("Back up to a file") }
        OutlinedButton(onClick = actions.onRestore, enabled = !ui.dataBusy, modifier = Modifier.testTag("restore")) { Text("Restore") }
    }
    EdgeDivider()
    var confirmClear by rememberSaveable { mutableStateOf(false) }
    TextButton(onClick = { confirmClear = true }, modifier = Modifier.testTag("clear-history")) { Text("Clear shopping history") }
    if (ui.wrongNotes > 0) {
        EdgeDivider()
        Hint(
            "${if (ui.wrongNotes == 1) "1 note" else "${ui.wrongNotes} notes"} of things read wrong, on this phone only " +
                "until you share them.",
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = actions.onShareWrongNotes, modifier = Modifier.testTag("share-wrong")) { Text("Share them") }
            TextButton(onClick = actions.onDeleteWrongNotes, modifier = Modifier.testTag("delete-wrong")) { Text("Delete them") }
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear shopping history?") },
            // Step AB: Buy again's sheet went; its suggestions are the Add field's usual items.
            text = { Text("Your usual items start again: past trips and the items you asked not to be suggested are forgotten.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    actions.onClearHistory()
                }, modifier = Modifier.testTag("clear-history-confirm")) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun WatchGroup(
    ui: SettingsUi,
    actions: SettingsActions,
) {
    InfoBanner(ui.watchStatus, Icons.Rounded.Watch, Modifier.testTag("watch-status"))
    if (ui.watchCanRetry) {
        TextButton(onClick = actions.onWatchRetry, modifier = Modifier.testTag("watch-retry")) { Text("Try again") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeySection(
    ui: SettingsUi,
    actions: SettingsActions,
) {
    var confirmRemove by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (ui.keyMissingAfterRestore) {
            InfoBanner(
                "Your key wasn't restored. Enter it again.",
                Icons.Rounded.Error,
                tone = Tone.ERROR,
            )
        }
        if (ui.hasKey) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text("Key saved", Modifier.testTag("key-saved"), style = MaterialTheme.typography.bodyLarge)
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onClick = actions.onTestKey, enabled = ui.keyStatus != KeyStatus.TESTING) { Text("Test key") }
                OutlinedButton(onClick = { confirmRemove = true }) { Text("Remove key") }
            }
        } else {
            // While the key field is on screen: no screenshots, no recents thumbnail. (Only
            // then: toggling the window flag on every visit to Settings made the tab janky.)
            val context = LocalContext.current
            val activity = context as? Activity
            DisposableEffect(activity) {
                activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                onDispose { activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
            }
            // Not rememberSaveable: a secret has no place in the saved instance state.
            var key by remember { mutableStateOf("") }
            OutlinedTextField(
                value = key,
                onValueChange = { key = it },
                label = { Text("Claude API key") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                // No autofill: this Compose version has none for text fields, and nothing opts in.
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                trailingIcon = {
                    // Read only when tapped, so Android shows no "pasted from your clipboard" for nothing.
                    IconButton(onClick = {
                        val clip = context.getSystemService(ClipboardManager::class.java)?.primaryClip
                        clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.let { key = it.trim() }
                    }, modifier = Modifier.testTag("key-paste")) { Icon(Icons.Rounded.ContentPaste, contentDescription = "Paste") }
                },
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth().testTag("key-field"),
            )
            Button(
                onClick = {
                    actions.onSaveKey(key)
                    key = ""
                },
                enabled = key.isNotBlank(),
            ) { Text("Save and test") }
        }
        ui.keyStatus?.let {
            Text(
                when (it) {
                    KeyStatus.TESTING -> "Testing…"
                    KeyStatus.OK -> "✓ The key works"
                    KeyStatus.BAD_KEY -> "✗ Anthropic didn't accept that key"
                    KeyStatus.MALFORMED -> "✗ That isn't a key"
                    KeyStatus.OFFLINE -> "Couldn't reach Anthropic"
                    KeyStatus.ERROR -> "Anthropic returned an error"
                },
                Modifier.semantics { liveRegion = LiveRegionMode.Polite }.testTag("key-status"),
                style = MaterialTheme.typography.titleSmall,
                color =
                    when (it) {
                        KeyStatus.OK -> MaterialTheme.colorScheme.primary
                        KeyStatus.BAD_KEY, KeyStatus.MALFORMED -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.onSurface
                    },
            )
        }
    }
    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Remove your Claude key?") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = false
                    actions.onRemoveKey()
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Keep") } },
        )
    }
}

private val MODEL_NOTES =
    mapOf(
        ClaudeModel.HAIKU to "About $0.001 a recipe",
        ClaudeModel.SONNET to "About 20× the cost",
        ClaudeModel.OPUS to "About 40× the cost",
    )

@Composable
private fun ClaudeAlwaysSection(
    ui: SettingsUi,
    actions: SettingsActions,
) {
    Column {
        SwitchRow("Read every recipe with Claude", ui.claudeAlways, actions.onClaudeAlways)
        if (ui.claudeAlways) Hint("About $0.001 a recipe.")
    }
}

/**
 * Under Advanced (cut 4 of the review): the reading was evaluated on Haiku, and a bigger model costs 20–40× as
 * much against the same monthly cap, so the choice is kept but out of the way.
 */
@Composable
private fun ModelSection(
    ui: SettingsUi,
    actions: SettingsActions,
) {
    Column {
        SectionLabel("Model")
        for (m in ClaudeModel.entries) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .selectable(selected = ui.model == m, role = Role.RadioButton) { actions.onModel(m) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = ui.model == m, onClick = null)
                Column(Modifier.padding(start = 12.dp)) {
                    Text(m.label, style = MaterialTheme.typography.bodyLarge)
                    MODEL_NOTES[m]?.let { Hint(it) }
                }
            }
        }
    }
}

@Composable
private fun CapsSection(
    ui: SettingsUi,
    actions: SettingsActions,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel("Spending")
        Text(
            "Spent this month: ${usd(ui.spentThisMonthUsd)} of ${usd(ui.monthlyCapUsd)} · " +
                "${ui.callsToday} of ${ui.dailyCalls} calls today",
            Modifier.testTag("spend"),
            style = MaterialTheme.typography.bodyMedium,
        )
        Meter(
            "This month",
            (ui.spentThisMonthUsd / ui.monthlyCapUsd.coerceAtLeast(0.01)).toFloat(),
            "This month: ${usd(ui.spentThisMonthUsd)} of ${usd(ui.monthlyCapUsd)}",
        )
        Meter("Today", ui.callsToday / ui.dailyCalls.coerceAtLeast(1).toFloat(), "Today: ${ui.callsToday} of ${ui.dailyCalls} calls")
        CapField(
            "Monthly cap (US$)",
            String.format(Locale.US, "%.2f", ui.monthlyCapUsd),
            "cap-month",
            help = "Between $0 and $100",
            keyboard = KeyboardType.Decimal,
            onSet = actions.onMonthlyCap,
        )
        CapField(
            "Calls a day",
            ui.dailyCalls.toString(),
            "cap-day",
            help = "0 to 1000",
            keyboard = KeyboardType.Number,
            onSet = actions.onDailyCalls,
        )
    }
}

/** A progress bar read by TalkBack as one sentence ([description]), not as a bar and a label. */
@Composable
private fun Meter(
    label: String,
    fraction: Float,
    description: String,
) {
    Row(
        Modifier.clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            label,
            Modifier.padding(end = 4.dp),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        // Basil on its own container; tomato once the cap is near.
        val near = fraction >= 0.9f
        LinearProgressIndicator(
            progress = { fraction.coerceIn(0f, 1f) },
            modifier = Modifier.weight(1f).height(8.dp),
            color = if (near) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
            trackColor = if (near) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primaryContainer,
            strokeCap = StrokeCap.Round,
            gapSize = 4.dp,
            drawStopIndicator = {},
        )
    }
}

@Composable
private fun CapField(
    label: String,
    current: String,
    tag: String,
    help: String,
    keyboard: KeyboardType,
    onSet: (String) -> Boolean,
) {
    var text by rememberSaveable(current) { mutableStateOf(current) }
    var bad by rememberSaveable { mutableStateOf(false) }
    val set = { if (text != current) bad = !onSet(text) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = {
                text = it
                bad = false
            },
            label = { Text(label) },
            isError = bad,
            supportingText = { Text(help) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { set() }),
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.weight(1f).testTag(tag),
        )
        FilledTonalButton(onClick = set, enabled = text != current) { Text("Set") }
    }
}

private val THEME_LABELS = listOf(ThemeMode.SYSTEM to "System", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark")

private val UNIT_LABELS =
    listOf(UnitsSetting.METRIC to "Metric", UnitsSetting.IMPERIAL to "Imperial", UnitsSetting.AS_WRITTEN to "As written")

private fun usd(v: Double) = String.format(Locale.US, "$%.2f", v)

@Composable
private fun AdvancedGroup(
    ui: SettingsUi,
    actions: SettingsActions,
) {
    SwitchRow("Show the debug log", ui.debugLog, actions.onDebugLog)
    if (ui.debugLog) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Surface(
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.cardEdge),
            ) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (ui.logLines.isEmpty()) Text("Nothing logged yet", style = MaterialTheme.typography.bodySmall)
                    for (l in ui.logLines) Text(l, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                }
            }
            TextButton(onClick = actions.onRefreshLog) { Text("Refresh") }
        }
    }
    actions.onVoiceTest?.let { open ->
        OutlinedButton(onClick = open, modifier = Modifier.testTag("open-voice-test")) { Text("Voice test") }
    }
    actions.onDebug?.let { open -> OutlinedButton(onClick = open) { Text("Debug tools") } }
}
