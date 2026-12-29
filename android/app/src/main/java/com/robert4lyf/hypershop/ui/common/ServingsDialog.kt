package com.robert4lyf.hypershop.ui.common

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties

/** The word for giving a recipe the number it doesn't say: on its card, its page and its Edit screen. */
const val SET_SERVINGS = "Set servings"

/**
 * A number of servings, typed. [asWritten]: how many the recipe itself serves, which changes no amount; else how many
 * to shop for, which does.
 */
@Composable
fun ServingsDialog(
    current: Int?,
    asWritten: Boolean,
    onDismiss: () -> Unit,
    onSet: (Int) -> Unit,
) {
    var text by rememberSaveable { mutableStateOf(current?.toString().orEmpty()) }
    val value = text.trim().toIntOrNull()?.takeIf { it in 1..MAX_SERVINGS }
    val focus = remember { FocusRequester() }
    val save = {
        value?.let {
            onSet(it)
            onDismiss()
        }
        Unit
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        // As the freezer's: with a text field, a platform-width dialog never goes idle in tests of a phone's screen size.
        modifier = Modifier.padding(horizontal = 24.dp).fillMaxWidth(),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = { Text(if (asWritten) "How many does it serve?" else "Servings") },
        text = {
            // In here, with the field: outside, it can run before the dialog has one to focus.
            LaunchedEffect(Unit) { focus.requestFocus() }
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.filter { ch -> ch.isDigit() }.take(2) },
                label = { Text("Serves") },
                supportingText = { Text(if (asWritten) "As the recipe is written. Its amounts stay the same." else "1 to $MAX_SERVINGS") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag("servings-field"),
            )
        },
        confirmButton = {
            TextButton(enabled = value != null, onClick = save, modifier = Modifier.testTag("servings-save")) { Text("Set") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
