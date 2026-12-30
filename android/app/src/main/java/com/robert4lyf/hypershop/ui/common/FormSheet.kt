package com.robert4lyf.hypershop.ui.common

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.launch

/** A sheet with a form in it: swiped down, or left by Back, with something typed ([dirty]), it asks before dropping it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormSheet(
    dirty: Boolean,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val typed by rememberUpdatedState(dirty)
    var asking by rememberSaveable { mutableStateOf(false) }
    val leave = { if (typed) asking = true else onDismiss() }
    val state =
        rememberModalBottomSheetState(skipPartiallyExpanded = true, confirmValueChange = {
            (it != SheetValue.Hidden || !typed).also { ok -> if (!ok) asking = true }
        })
    // Back slides the sheet away before it says so: kept, it has to come back.
    val scope = rememberCoroutineScope()
    val keep: () -> Unit = {
        asking = false
        scope.launch { state.show() }
    }
    BackHandler { leave() }
    ModalBottomSheet(onDismissRequest = leave, sheetState = state, content = content)
    if (asking) {
        AlertDialog(
            onDismissRequest = keep,
            title = { Text("Discard what you typed?") },
            confirmButton = {
                TextButton(onClick = {
                    asking = false
                    onDismiss()
                }, modifier = Modifier.testTag("form-discard")) { Text("Discard") }
            },
            dismissButton = {
                TextButton(onClick = keep, modifier = Modifier.testTag("form-keep")) { Text("Keep editing") }
            },
        )
    }
}
