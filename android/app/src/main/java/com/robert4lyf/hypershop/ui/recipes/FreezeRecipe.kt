package com.robert4lyf.hypershop.ui.recipes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.robert4lyf.hypershop.core.nutrition.BatchPortions
import com.robert4lyf.hypershop.core.nutrition.CookedBatch
import com.robert4lyf.hypershop.ui.freezer.FreezerDialog
import com.robert4lyf.hypershop.ui.freezer.FreezerForm
import com.robert4lyf.hypershop.ui.freezer.batchName
import com.robert4lyf.hypershop.ui.freezer.frozenLine
import com.robert4lyf.hypershop.ui.freezer.portions
import java.time.LocalDate

internal const val PUT_IN_FREEZER = "Put in the freezer"

/** "Put in the freezer" on a recipe: how many portions, starting at all that is left of its batch or at [offered], and when. */
@Composable
internal fun FreezeRecipeDialog(
    row: LibraryRow,
    offered: Int,
    today: LocalDate,
    onFreeze: (Int, LocalDate, CookedBatch?) -> Unit,
    onDismiss: () -> Unit,
) = FreezerDialog(
    FreezerForm(
        row.title,
        fixedName = true,
        portions = row.batch?.let { BatchPortions.whole(it.left) }?.takeIf { it > 0 } ?: offered,
        batches = row.batch?.let { mapOf(batchName(row.title) to it) }.orEmpty(),
    ),
    today,
    onSave = { _, n, on, from ->
        onDismiss()
        onFreeze(n, on, from)
    },
    onDismiss = onDismiss,
)

/** "4 portions in the freezer · Frozen 4 Dec · 3 weeks ago" ("Oldest frozen 4 Dec …" of several), while there are any. */
@Composable
internal fun InTheFreezer(
    row: LibraryRow,
    today: LocalDate,
) {
    val on = row.frozenOn ?: return
    val frozen = frozenLine(on, today).let { if (row.frozenSince) "Oldest " + it.replaceFirstChar { c -> c.lowercase() } else it }
    Row(
        Modifier.semantics(mergeDescendants = true) {}.testTag("in-the-freezer"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Rounded.AcUnit, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Text(
            "${portions(row.frozen)} in the freezer · $frozen",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
