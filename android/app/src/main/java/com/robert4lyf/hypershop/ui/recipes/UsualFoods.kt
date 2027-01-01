package com.robert4lyf.hypershop.ui.recipes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.robert4lyf.hypershop.core.nutrition.UsualEntry
import com.robert4lyf.hypershop.core.nutrition.UsualKind
import com.robert4lyf.hypershop.di.AppContainer
import com.robert4lyf.hypershop.ui.common.ScreenHeader
import com.robert4lyf.hypershop.ui.common.UiMessage
import com.robert4lyf.hypershop.ui.list.show
import com.robert4lyf.hypershop.ui.util.collectOnMain
import com.robert4lyf.hypershop.ui.util.factoryFor
import com.robert4lyf.hypershop.ui.util.onMain
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Changing and forgetting what was asked to be remembered for recipe nutrition ([UsualEntry]), the same from a recipe's
 * own line and from Settings. Every change is of the entry as the screen showed it: one that was changed or forgotten
 * meanwhile is left as it is, and it says so.
 */
internal object UsualFoods {
    const val CHANGED = "That has changed since. Look again."

    suspend fun change(
        c: AppContainer,
        messages: SendChannel<UiMessage>,
        was: UsualEntry,
        grams: String,
    ) {
        if (!c.repository.changeUsualWeight(was, grams)) messages.send(UiMessage(CHANGED))
    }

    suspend fun forget(
        c: AppContainer,
        messages: SendChannel<UiMessage>,
        was: UsualEntry,
    ) {
        if (c.repository.forgetUsual(was)) {
            messages.send(UiMessage("Forgotten. Recipes go by the food table again.", undo = { c.repository.restoreUsual(listOf(was)) }))
        } else {
            messages.send(UiMessage(CHANGED))
        }
    }

    /** By what they are about, foods before weights, so that the list reads the same each time it is opened. */
    fun sorted(entries: List<UsualEntry>): List<UsualEntry> =
        entries.sortedWith(compareBy({ it.name }, { it.kind }, { it.measure.orEmpty() }, { it.size.orEmpty() }, { it.key }))
}

/** Settings › Nutrition › Your usual foods: everything remembered, to change, forget or forget altogether. */
class UsualViewModel(
    private val c: AppContainer,
) : ViewModel() {
    private val messages = Channel<UiMessage>(Channel.BUFFERED)
    val events: Flow<UiMessage> = messages.receiveAsFlow()

    /** Null until read, so that "Nothing remembered yet" is never shown over entries still on their way. */
    val entries: StateFlow<List<UsualEntry>?> =
        c.repository.observeUsual().map<_, List<UsualEntry>?> { UsualFoods.sorted(it.entries) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun change(
        was: UsualEntry,
        grams: String,
    ) = c.applicationScope.launch { UsualFoods.change(c, messages, was, grams) }

    fun forget(was: UsualEntry) = c.applicationScope.launch { UsualFoods.forget(c, messages, was) }

    /** Everything forgotten: [shown] is the list that was on the screen, and nothing goes if that is not what is kept. */
    fun forgetAll(shown: List<UsualEntry>) =
        c.applicationScope.launch {
            val were = c.repository.forgetAllUsual(shown)
            when {
                were == null -> messages.send(UiMessage(UsualFoods.CHANGED))
                were.isNotEmpty() ->
                    messages.send(
                        UiMessage("All forgotten. Recipes go by the food table again.", undo = { c.repository.restoreUsual(were) }),
                    )
            }
        }
}

@Composable
fun UsualRoute(
    container: AppContainer,
    onBack: () -> Unit,
    /** The app's snackbar host; without one the screen shows its own. */
    snackbar: SnackbarHostState? = null,
) {
    val vm: UsualViewModel = viewModel(factory = factoryFor { UsualViewModel(container) })
    val entries by vm.entries.collectOnMain()
    val own = remember { SnackbarHostState() }
    val host = snackbar ?: own
    LaunchedEffect(vm, host) { onMain { vm.events.collect { show(container, host, it) } } }
    UsualScreen(
        entries,
        onChange = vm::change,
        onForget = vm::forget,
        onForgetAll = vm::forgetAll,
        onBack = onBack,
        snackbar = own.takeIf { snackbar == null },
    )
}

/** The list, stateless. One line says what it is for; each row says exactly what is remembered. */
@Composable
fun UsualScreen(
    entries: List<UsualEntry>?,
    onChange: (UsualEntry, String) -> Unit = { _, _ -> },
    onForget: (UsualEntry) -> Unit = {},
    /** With the list that was on the screen when "Forget all" was tapped. */
    onForgetAll: (List<UsualEntry>) -> Unit = {},
    onBack: () -> Unit = {},
    snackbar: SnackbarHostState? = null,
) {
    // The entry itself, as it was when its page was opened, and the list as it was when "Forget all" was tapped: a change
    // is of what was seen. Whatever is kept under the same key by the time Save is tapped is not what the page showed.
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var forgetting by rememberSaveable { mutableStateOf<ArrayList<String>?>(null) }
    UsualEntry.decode(open)?.let { e ->
        UsualDialog(e, onChange = { onChange(e, it) }, onForget = { onForget(e) }) { open = null }
    }
    val confirmAll = forgetting != null
    if (confirmAll) {
        AlertDialog(
            onDismissRequest = { forgetting = null },
            title = { Text("Forget all of these?") },
            text = { Text("Recipes go by the food table again. What you corrected in any one recipe stays.") },
            confirmButton = {
                TextButton(onClick = {
                    val shown = forgetting.orEmpty().mapNotNull(UsualEntry::decode)
                    forgetting = null
                    onForgetAll(shown)
                }, modifier = Modifier.heightIn(min = 48.dp).testTag("usual-forget-all-confirm")) { Text("Forget all") }
            },
            dismissButton = { TextButton(onClick = { forgetting = null }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Keep") } },
        )
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().testTag("usual")) {
                ScreenHeader(title = "Your usual foods", subtitle = "For recipe nutrition", onBack = onBack, backTag = "usual-back")
                LazyColumn(
                    Modifier.fillMaxSize().testTag("usual-list"),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                ) {
                    item(key = "scope") {
                        Text(
                            NutritionText.USUAL_SCOPE,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    }
                    if (entries?.isEmpty() == true) {
                        item(key = "none") {
                            Text(
                                "Nothing remembered yet. Tick “Remember for other recipes” when you correct an ingredient.",
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.padding(vertical = 16.dp).testTag("usual-none"),
                            )
                        }
                    }
                    items(entries.orEmpty(), key = { it.key }) { e ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clickable(onClickLabel = "Change or forget", role = Role.Button) { open = e.encode() }
                                .padding(vertical = 8.dp)
                                .testTag("usual-${e.key}"),
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(NutritionText.usualTitle(e), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                NutritionText.usualDetail(e),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        HorizontalDivider()
                    }
                    if (!entries.isNullOrEmpty()) {
                        item(key = "all") {
                            TextButton(
                                onClick = { forgetting = ArrayList(entries.map { it.encode() }) },
                                modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp).testTag("usual-forget-all"),
                            ) { Text("Forget all") }
                        }
                    }
                }
            }
            snackbar?.let { SnackbarHost(it, Modifier.align(Alignment.BottomCenter)) }
        }
    }
}

/**
 * One remembered thing: what it is, a new weight for one of it (for every recipe), or forgotten. A food choice is
 * changed by forgetting it and choosing again in a recipe, where the line it is for can be seen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun UsualDialog(
    e: UsualEntry,
    onChange: (String) -> Unit,
    onForget: () -> Unit,
    onDismiss: () -> Unit,
) {
    var grams by rememberSaveable(e) { mutableStateOf(e.grams.orEmpty()) }
    val weight = e.kind == UsualKind.WEIGHT
    val ok = weight && grams != e.grams && e.copy(grams = grams).problem() == null
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.padding(horizontal = 24.dp).fillMaxWidth().testTag("usual-dialog"),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text(NutritionText.usualTitle(e), style = MaterialTheme.typography.titleLarge) },
        text = {
            // At the largest text on a small phone there is more to say than fits: it scrolls, and nothing is squeezed.
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(NutritionText.usualDetail(e), style = MaterialTheme.typography.bodyMedium)
                if (weight) {
                    if (e.tin == null) {
                        NumberField(grams, { grams = it }, "One weighs, g", "usual-grams", supporting = "Without shell, bone, skin or peel")
                    } else {
                        NumberField(grams, { grams = it }, "One tin, drained, g", "usual-grams", supporting = "From the tin's label")
                    }
                }
                Text(
                    NutritionText.usualScope(e),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            // Side by side where there is room, and one under another at the largest text.
            FlowRow(horizontalArrangement = Arrangement.End) {
                TextButton(onClick = {
                    onForget()
                    onDismiss()
                }, modifier = Modifier.heightIn(min = 48.dp).testTag("usual-forget")) { Text("Forget") }
                TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp).testTag("usual-cancel")) { Text("Cancel") }
                if (weight) {
                    TextButton(enabled = ok, onClick = {
                        onChange(grams)
                        onDismiss()
                    }, modifier = Modifier.heightIn(min = 48.dp).testTag("usual-save")) { Text("Save") }
                }
            }
        },
    )
}
