package com.binarynest.nestnotebook.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.binarynest.nestnotebook.R
import com.binarynest.nestnotebook.core.Folder
import com.binarynest.nestnotebook.core.Notebook

/** Crisp iOS pill chips: solid cobalt active, pure card white/dark inactive. */
@Composable
fun chipColors() = FilterChipDefaults.filterChipColors(
    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    labelColor = MaterialTheme.colorScheme.onSurface,
    selectedContainerColor = MaterialTheme.colorScheme.primary,
    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
)

/** Chooses which folder's notebooks are shown; null shows all of them. */
@Composable
fun FolderChips(folders: List<Folder>, selected: Long?, onSelect: (Long?) -> Unit, onNew: () -> Unit) {
    val noBorder = FilterChipDefaults.filterChipBorder(
        enabled = true,
        selected = false,
        borderColor = Color.Transparent,
        selectedBorderColor = Color.Transparent,
    )
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (folders.isNotEmpty()) {
            FilterChip(
                selected = selected == null, onClick = { onSelect(null) },
                label = { Text("All", fontWeight = if (selected == null) FontWeight.SemiBold else FontWeight.Medium) },
                shape = RoundedCornerShape(50), colors = chipColors(), border = noBorder,
            )
        }
        folders.forEach { folder ->
            val isSelected = selected == folder.id
            FilterChip(
                selected = isSelected, onClick = { onSelect(folder.id) },
                label = { Text(folder.name, maxLines = 1, fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium) },
                shape = RoundedCornerShape(50), colors = chipColors(), border = noBorder,
            )
        }
        AssistChip(
            onClick = onNew,
            label = { Text("New folder", fontWeight = FontWeight.Medium) },
            leadingIcon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null, modifier = Modifier.size(16.dp)) },
            shape = RoundedCornerShape(50),
        )
    }
}

@Composable
fun MoveToFolderSheet(notebook: Notebook, onDismiss: () -> Unit) {
    val folders by rememberQuery { folders() }
    val writer = rememberWriter()
    var creating by rememberSaveable { mutableStateOf(false) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 20.dp)) {
            Text(
                "Move \"${notebook.name}\"",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
            )
            FolderRow("No folder", R.drawable.ic_notes, notebook.folderId == null) {
                onDismiss()
                writer.write { moveNotebook(notebook.id, null) }
            }
            folders.orEmpty().forEach { folder ->
                FolderRow(folder.name, R.drawable.ic_folder, notebook.folderId == folder.id) {
                    onDismiss()
                    writer.write { moveNotebook(notebook.id, folder.id) }
                }
            }
            FolderRow("New folder", R.drawable.ic_add, current = false) { creating = true }
        }
    }
    if (creating) {
        TextDialog("New folder", "", onDismiss = { creating = false }) { name ->
            onDismiss()
            writer.write { moveNotebook(notebook.id, addFolder(name)) }
        }
    }
}

@Composable
private fun FolderRow(name: String, icon: Int, current: Boolean, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(name, fontWeight = if (current) FontWeight.Bold else FontWeight.Medium) },
        leadingContent = { Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(22.dp)) },
        trailingContent = if (current) {
            { Icon(painterResource(R.drawable.ic_check), contentDescription = "Current folder", tint = MaterialTheme.colorScheme.primary) }
        } else {
            null
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickableRow(onClick),
    )
}
