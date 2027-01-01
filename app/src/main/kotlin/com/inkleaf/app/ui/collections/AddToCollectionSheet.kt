package com.inkleaf.app.ui.collections

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.ui.components.ChoiceRow
import com.inkleaf.app.ui.components.EinkOutlinedButton
import com.inkleaf.ui.catalog.dialog.AdaptiveDialog
import com.inkleaf.ui.catalog.dialog.AdaptiveDialogSpec
import com.inkleaf.ui.catalog.dialog.DialogButtonSpec
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.domain.model.CollectionKind
import com.inkleaf.domain.model.CollectionMember
import com.inkleaf.domain.model.UserCollection

/**
 * Picker sheet "Add to collection" — reusable for series and books.
 *
 * **Staged selection:** tapping a row only changes the local selection, **Confirm**
 * applies it (add/remove against the current membership state), **Cancel** discards it.
 * The **"+" in the header** (where the close X would otherwise sit) toggles the inline creation form.
 *
 * Connected via [hiltViewModel] to the activity-wide [CollectionsViewModel]; opening
 * screens only render the sheet — no own VM needed.
 */
@Composable
fun AddToCollectionSheet(
    kind: CollectionKind,
    member: CollectionMember,
    onDismiss: () -> Unit,
    viewModel: CollectionsViewModel = hiltViewModel(),
) {
    val s = LocalStrings.current
    val allCollections by viewModel.collections.collectAsState()
    val filtered = allCollections.filter { it.kind == kind }

    var showNewField by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }

    // Local (staged) selection: the collection IDs in which the work should end up after confirming.
    // Seeded once from the current membership state as soon as the list is there for the first
    // time (newly created collections don't reset the seed → no selection is lost).
    val staged = remember { mutableStateListOf<Long>() }
    var seeded by remember { mutableStateOf(false) }
    LaunchedEffect(filtered) {
        if (!seeded && filtered.isNotEmpty()) {
            staged.clear()
            staged.addAll(filtered.filter { it.isMemberOf(member) }.map { it.id })
            seeded = true
        }
    }

    AdaptiveDialog(
        AdaptiveDialogSpec.Choice(
            title = s.addToCollection,
            dismissButton = DialogButtonSpec(s.cancel, onClick = onDismiss),
            confirmButton = DialogButtonSpec(
                label = s.save,
                onClick = {
                    // Reconcile the staged selection against the actual state: apply only real changes.
                    filtered.forEach { collection ->
                        val want = collection.id in staged
                        val have = collection.isMemberOf(member)
                        when {
                            want && !have -> viewModel.addMember(collection.id, member)
                            !want && have -> viewModel.removeMember(collection.id, member.sourceId, member.remoteId)
                        }
                    }
                    onDismiss()
                },
            ),
            headerAction = {
                IconButton(onClick = { showNewField = !showNewField }) {
                    Icon(AppIcons.Plus, contentDescription = s.newCollection)
                }
            },
            content = {
        if (filtered.isEmpty() && !showNewField) {
            Text(
                text = s.collectionsEmpty,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            filtered.forEach { collection ->
                ChoiceRow(
                    label = collection.name,
                    selected = collection.id in staged,
                    dense = true,
                    onSelect = {
                        if (collection.id in staged) staged.remove(collection.id)
                        else staged.add(collection.id)
                    },
                )
            }
        }

        // Inline creation via the "+" in the header: field + "Create". The new collection
        // then appears in the list and can be selected.
        if (showNewField) {
            Spacer(Modifier.height(4.dp))
            OutlinedTextField(
                value = newName,
                onValueChange = { newName = it },
                label = { Text(s.collectionName) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(4.dp))
            EinkOutlinedButton(
                onClick = {
                    if (newName.isNotBlank()) {
                        viewModel.create(newName.trim(), kind)
                        newName = ""
                        showNewField = false
                    }
                },
                enabled = newName.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(s.create)
            }
        }
            },
        ),
    )
}

/** Is [member] (same source + remote ID) in this collection? */
private fun UserCollection.isMemberOf(member: CollectionMember): Boolean =
    members.any { it.sourceId == member.sourceId && it.remoteId == member.remoteId }
