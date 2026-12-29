package com.robert4lyf.hypershop.ui.recipes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** A saved recipe that goes well with another, and why ("1 pot of double cream does both"). */
data class GoesWellRow(
    val row: LibraryRow,
    val why: String,
)

/** What goes well with the recipe [key]. */
data class GoesWellWith(
    val key: String,
    val title: String,
    val rows: List<GoesWellRow>,
)

/** "Goes well with" where it shows: on an open recipe's page, and under the card of the one just put on the list. */
data class GoesWellUi(
    val page: GoesWellWith? = null,
    val added: GoesWellWith? = null,
)

/** What the panel under a card can do. */
data class GoesWellActions(
    val onAdd: (LibraryRow) -> Unit = {},
    val onOpen: (LibraryRow) -> Unit = {},
    val onClose: () -> Unit = {},
)

const val GOES_WELL_WITH = "Goes well with"

/** Under the card of a recipe just put on the list: what else to cook from the same shop, each a tap from the list. */
@Composable
internal fun GoesWellPanel(
    with: GoesWellWith,
    actions: GoesWellActions,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier.fillMaxWidth().padding(horizontal = 20.dp).testTag("goes-well"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Column(Modifier.padding(start = 16.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "$GOES_WELL_WITH ${with.title}",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                IconButton(onClick = actions.onClose, modifier = Modifier.testTag("goes-well-close")) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", modifier = Modifier.size(20.dp))
                }
            }
            for (r in with.rows) {
                Suggestion(r, onOpen = { actions.onOpen(r.row) }) {
                    // Added from here: said in the button's place, so nothing moves under the finger.
                    if (r.row.onList) {
                        return@Suggestion OnYourList(
                            r.row.listCount,
                            Modifier.padding(end = 12.dp),
                            LocalContentColor.current,
                        )
                    }
                    TextButton(
                        onClick = { actions.onAdd(r.row) },
                        // The theme's green is too faint on this panel's own.
                        colors = ButtonDefaults.textButtonColors(contentColor = LocalContentColor.current),
                        modifier =
                            Modifier.testTag("goes-well-add-${r.row.key}")
                                .semantics { contentDescription = "Add ${r.row.title} to list" },
                    ) { Text("Add to list") }
                }
            }
        }
    }
}

/** On a recipe's page: the same, each opening its own page. */
@Composable
internal fun GoesWellSection(
    rows: List<GoesWellRow>,
    onOpen: (LibraryRow) -> Unit,
) {
    Column(Modifier.padding(top = 12.dp).testTag("goes-well-page")) {
        Text(GOES_WELL_WITH, style = MaterialTheme.typography.titleSmall, modifier = Modifier.semantics { heading() })
        for (r in rows) {
            Suggestion(r, onOpen = { onOpen(r.row) }) {
                if (r.row.onList) OnYourList(r.row.listCount)
            }
        }
    }
}

@Composable
private fun Suggestion(
    r: GoesWellRow,
    onOpen: () -> Unit,
    end: @Composable () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(MaterialTheme.shapes.medium)
            .clickable(onClickLabel = "Open", onClick = onOpen).testTag("goes-well-${r.row.key}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RecipeArt(r.row.title, r.row.photo, Modifier.size(40.dp).clip(MaterialTheme.shapes.small), maxPx = 128)
        Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
            Text(r.row.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(r.why, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        end()
    }
}
