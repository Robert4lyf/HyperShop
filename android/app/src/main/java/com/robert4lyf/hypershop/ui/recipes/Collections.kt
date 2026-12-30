package com.robert4lyf.hypershop.ui.recipes

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.robert4lyf.hypershop.core.search.CollectionRule
import com.robert4lyf.hypershop.core.search.RecipeSearch
import com.robert4lyf.hypershop.data.ListRepository

/** One collection of saved recipes, and which recipes are in it (by library key). */
data class CollectionRow(
    val id: Long,
    val name: String,
    val recipes: Set<String> = emptySet(),
    /** Those its ingredients take in, whether or not they were then kept out by hand. */
    val byRule: Set<String> = emptySet(),
)

/** What the Recipes tab and a recipe's page can do with collections. */
data class CollectionActions(
    /** Show only this one; null shows every recipe again. */
    val onChoose: (Long?) -> Unit = {},
    val onEdit: (Long) -> Unit = {},
    /** A new one, starting with this recipe in it when given. */
    val onNew: (LibraryRow?) -> Unit = {},
    val onPut: (LibraryRow, CollectionRow, Boolean) -> Unit = { _, _, _ -> },
)

/** A collection being made ([id] null) or changed. */
data class CollectionEditor(
    val id: Long?,
    val name: String = "",
    val ingredients: String = "",
    /** By library key: put in (true) or kept out (false) by hand. */
    val chosen: Map<String, Boolean> = emptyMap(),
    /** Every saved recipe, those in the collection first. */
    val recipes: List<EditorRecipe> = emptyList(),
    /** The other collections' names. */
    val taken: List<String> = emptyList(),
)

data class EditorRecipe(
    val key: String,
    val title: String,
    val ingredients: List<RecipeSearch.Ingredient> = emptyList(),
)

/** What the form offers as a name for a new one. */
internal val COLLECTION_NAMES = listOf("Batch cooking", "Spring", "Summer", "Autumn", "Winter")

/** The collections as chips, the one shown selected (tap it again for every recipe), then "New collection". */
@Composable
internal fun CollectionChips(
    collections: List<CollectionRow>,
    shown: CollectionRow?,
    actions: CollectionActions,
) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).testTag("collections"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (c in collections) {
            val on = c.id == shown?.id
            FilterChip(
                selected = on,
                onClick = { actions.onChoose(c.id.takeIf { !on }) },
                label = { Text(c.name) },
                leadingIcon = tick(on),
                modifier = Modifier.testTag("collection-${c.id}"),
            )
        }
        NewCollectionChip { actions.onNew(null) }
    }
}

private fun tick(on: Boolean): (@Composable () -> Unit)? =
    if (on) {
        { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp)) }
    } else {
        null
    }

@Composable
internal fun NewCollectionChip(onNew: () -> Unit) =
    AssistChip(
        onClick = onNew,
        label = { Text("New collection") },
        leadingIcon = { Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp)) },
        modifier = Modifier.testTag("collection-new"),
    )

/** On a recipe's page: every collection, those it is in selected; a tap puts it in or takes it out. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RecipeCollections(
    row: LibraryRow,
    collections: List<CollectionRow>,
    actions: CollectionActions,
) {
    Column(Modifier.testTag("recipe-collections")) {
        Text("Collections", style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (c in collections) {
                val isIn = row.key in c.recipes
                FilterChip(
                    selected = isIn,
                    onClick = { actions.onPut(row, c, !isIn) },
                    label = { Text(c.name) },
                    leadingIcon = tick(isIn),
                    modifier = Modifier.testTag("in-collection-${c.id}"),
                )
            }
            NewCollectionChip { actions.onNew(row) }
        }
    }
}

/** The form, over the whole screen. Leaving it with something changed asks first. */
@Composable
internal fun CollectionDialog(
    editor: CollectionEditor,
    onSave: (String, String, Map<String, Boolean>) -> Unit,
    onDelete: () -> Unit,
    onClose: () -> Unit,
) {
    var changed by rememberSaveable { mutableStateOf(false) }
    var leaving by rememberSaveable { mutableStateOf(false) }
    val leave = { if (changed) leaving = true else onClose() }
    Dialog(onDismissRequest = leave, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        CollectionForm(editor, onSave, onDelete, onCancel = leave, onChanged = { changed = it })
    }
    if (leaving) {
        AlertDialog(
            onDismissRequest = { leaving = false },
            title = { Text("Discard changes?") },
            confirmButton = { TextButton(onClick = onClose) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { leaving = false }) { Text("Keep editing") } },
        )
    }
}

/**
 * A collection's name, the ingredients that fill it, and every saved recipe with a tick. The ticks follow the
 * ingredients as they are typed; a tick changed by hand stands whatever is typed after.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CollectionForm(
    editor: CollectionEditor,
    onSave: (String, String, Map<String, Boolean>) -> Unit,
    onDelete: () -> Unit = {},
    onCancel: () -> Unit = {},
    onChanged: (Boolean) -> Unit = {},
) {
    var name by rememberSaveable { mutableStateOf(editor.name) }
    var rule by rememberSaveable { mutableStateOf(editor.ingredients) }
    // A HashMap: it is saved across a rotation as it is.
    var chosen by rememberSaveable { mutableStateOf(HashMap(editor.chosen)) }
    val byRule =
        remember(rule, editor.recipes) {
            val terms = CollectionRule.terms(rule)
            editor.recipes.mapNotNull { r -> CollectionRule.match(r.ingredients, terms)?.let { r.key to it } }.toMap()
        }
    val taken = editor.taken.any { it.equals(name.trim(), ignoreCase = true) }

    fun isIn(key: String) = chosen[key] ?: (key in byRule)

    fun touched() = onChanged(name != editor.name || rule != editor.ingredients || chosen != editor.chosen)
    Surface(Modifier.fillMaxSize().testTag("collection-form"), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onCancel) { Text("Cancel") }
                Text(
                    if (editor.id == null) "New collection" else "Edit collection",
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp).semantics { heading() },
                )
                Button(
                    onClick = { onSave(name.trim(), rule.trim(), chosen) },
                    enabled = name.isNotBlank() && !taken,
                    modifier = Modifier.testTag("collection-save"),
                ) { Text("Save") }
            }
            LazyColumn(
                Modifier.fillMaxSize().testTag("collection-recipes"),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
            ) {
                item(key = "fields") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = name,
                            onValueChange = {
                                name = it.take(ListRepository.MAX_COLLECTION_NAME)
                                touched()
                            },
                            label = { Text("Name") },
                            singleLine = true,
                            isError = taken,
                            supportingText = if (taken) ({ Text("You already have a collection with this name") }) else null,
                            keyboardOptions =
                                KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Next),
                            modifier = Modifier.fillMaxWidth().testTag("collection-name"),
                        )
                        val names = COLLECTION_NAMES.filter { n -> editor.taken.none { it.equals(n, ignoreCase = true) } }
                        if (editor.id == null && names.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                for (n in names) {
                                    SuggestionChip(
                                        onClick = {
                                            name = n
                                            touched()
                                        },
                                        label = { Text(n) },
                                        modifier = Modifier.testTag("name-$n"),
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = rule,
                            onValueChange = {
                                rule = it.take(ListRepository.MAX_COLLECTION_RULE)
                                touched()
                            },
                            label = { Text("Add every recipe with (optional)") },
                            placeholder = { Text("chicken, tofu") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            modifier = Modifier.fillMaxWidth().testTag("collection-ingredients"),
                        )
                        Text(
                            "Recipes · ${editor.recipes.count { isIn(it.key) }} in it",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(top = 8.dp).semantics { heading() }.testTag("collection-count"),
                        )
                    }
                }
                items(editor.recipes, key = { "r-${it.key}" }) { r ->
                    RecipeTick(r, isIn(r.key), byRule[r.key]) { on ->
                        // The same as its ingredients say: nothing to remember by hand.
                        chosen = HashMap(chosen).apply { if (on == r.key in byRule) remove(r.key) else put(r.key, on) }
                        touched()
                    }
                }
                if (editor.id != null) {
                    item(key = "delete") {
                        TextButton(
                            onClick = onDelete,
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier.padding(top = 16.dp).testTag("collection-delete"),
                        ) { Text("Delete collection") }
                    }
                }
            }
        }
    }
}

@Composable
private fun RecipeTick(
    recipe: EditorRecipe,
    isIn: Boolean,
    /** The ingredient that takes it in, when one does. */
    has: String?,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(isIn, role = Role.Checkbox, onValueChange = onChange)
            .testTag("collection-recipe-${recipe.key}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = isIn, onCheckedChange = null, modifier = Modifier.padding(end = 12.dp))
        Column(Modifier.weight(1f)) {
            Text(recipe.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            has?.let {
                Text(
                    "Has $it",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
