package com.robert4lyf.hypershop.ui.recipes

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.robert4lyf.hypershop.ui.common.siteName
import com.robert4lyf.hypershop.ui.common.webLink

/**
 * "Pick for me": the recipe the dice offers, with "No" (another) and "Yes, add to list". [row] null: none left to
 * offer, every one said no to ([passedAny]: "Start again") or on the list already.
 */
@Composable
fun DiceContent(
    row: LibraryRow?,
    passedAny: Boolean,
    onYes: (LibraryRow) -> Unit,
    onNo: () -> Unit,
    onStartAgain: () -> Unit,
    now: Long = System.currentTimeMillis(),
) {
    Column(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 24.dp).testTag("dice-sheet"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (row == null) {
            NothingToOffer(passedAny, onStartAgain)
        } else {
            Offer(row, onYes, onNo, now)
        }
    }
}

@Composable
private fun NothingToOffer(
    passedAny: Boolean,
    onStartAgain: () -> Unit,
) {
    Text(
        if (passedAny) "That's every recipe" else "Nothing to pick",
        style = MaterialTheme.typography.headlineSmall,
        modifier = Modifier.semantics { heading() },
    )
    Text(
        if (passedAny) "You've said no to each one shown." else "Every recipe shown is already on your list.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (passedAny) {
        Button(onClick = onStartAgain, modifier = Modifier.padding(top = 8.dp).testTag("dice-again")) { Text("Start again") }
    }
}

@Composable
private fun Offer(
    row: LibraryRow,
    onYes: (LibraryRow) -> Unit,
    onNo: () -> Unit,
    now: Long,
) {
    Text("How about…", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    // A new recipe, a new picture: the old one's never shows under the new title while it loads.
    key(row.key) {
        RecipeArt(
            row.title,
            row.photo,
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(MaterialTheme.shapes.large).testTag("dice-art"),
        )
    }
    Text(row.title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.testTag("dice-title"))
    val (shown, spoken) = diceFacts(row, now)
    Text(
        shown,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.semantics { contentDescription = spoken }.testTag("dice-facts"),
    )
    row.notes?.let {
        Text(
            "Your notes: $it",
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(onClick = onNo, modifier = Modifier.weight(1f).testTag("dice-no")) { Text("No") }
        Button(onClick = { onYes(row) }, modifier = Modifier.weight(2f).testTag("dice-yes")) { Text("Yes, add to list") }
    }
}

/** "BBC Good Food · Serves 4 · 4★ · last added 3 weeks ago", and the same for TalkBack with the stars in words. */
internal fun diceFacts(
    row: LibraryRow,
    now: Long,
): Pair<String, String> {
    val where = webLink(row.url)?.let { siteName(it) } ?: row.bookRef
    val serves = row.writtenFor?.let { "Serves $it" }
    val added =
        row.lastAddedToList?.let {
            "last added " + addedWhen(DateUtils.getRelativeTimeSpanString(it, now, DateUtils.DAY_IN_MILLIS).toString())
        } ?: "never added"
    val shown = listOfNotNull(where, serves, row.rating?.let { "$it★" }, added)
    val spoken = listOfNotNull(where, serves, row.rating?.let { "rated $it out of 5" }, added)
    return shown.joinToString(" · ") to spoken.joinToString(", ")
}
