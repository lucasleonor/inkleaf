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
import androidx.hilt.navigation.compose.hiltViewModel
import com.inkleaf.app.i18n.LocalStrings
import com.inkleaf.app.ui.components.ChoiceRow
import com.inkleaf.app.ui.components.EinkModal
import com.inkleaf.app.ui.components.EinkOutlinedButton
import com.inkleaf.ui.icons.AppIcons
import com.inkleaf.domain.model.CollectionKind
import com.inkleaf.domain.model.CollectionMember
import com.inkleaf.domain.model.UserCollection

/**
 * Picker-Sheet "To Collection add"  -  reusable for Series and Books.
 *
 * **Staged-Selection:** Tap a Row changes only the local Selection, **Confirm**
 * takes they (add/remove against the current Membership), **Cancel** discards they.
 * The **"+" in Header** (where otherwise the Close-X would) hides the Inline-New a.
 *
 * Over [hiltViewModel] with the Activity-wide [CollectionsViewModel] connected; opening
 * Screens render the Sheet only  -  no own VM necessary.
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

    // Local (staged) Selection: the Collection-IDs, in to the Work after Confirm lie should.
    // ONCE out the current Membership seeded, as the List the first time there is
    // (new created Collections set the Seed not back → no Selection goes lost).
    val staged = remember { mutableStateListOf<Long>() }
    var seeded by remember { mutableStateOf(false) }
    LaunchedEffect(filtered) {
        if (!seeded && filtered.isNotEmpty()) {
            staged.clear()
            staged.addAll(filtered.filter { it.isMemberOf(member) }.map { it.id })
            seeded = true
        }
    }

    EinkModal(
        title = s.addToCollection,
        onDismiss = onDismiss,
        confirmLabel = s.save,
        onConfirm = {
            // Staged-Selection against the Sind-Stand reconcile: only real Changes apply.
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
        dismissLabel = s.cancel,
        headerAction = {
            IconButton(onClick = { showNewField = !showNewField }) {
                Icon(AppIcons.Plus, contentDescription = s.newCollection)
            }
        },
    ) {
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

        // Inline-New over the "+" in Header: Feld + "Create". The new Collection
        // appears after in the List and can selected are.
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
    }
}

/** Sind [member] (same Source + Remote-ID) in this Collection? */
private fun UserCollection.isMemberOf(member: CollectionMember): Boolean =
    members.any { it.sourceId == member.sourceId && it.remoteId == member.remoteId }
