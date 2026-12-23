package com.binarynest.nestnotebook.ui

import android.app.Activity
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.binarynest.nestnotebook.nest
import com.binarynest.nestnotebook.record.AudioFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Asks which notebook should get the sound files that another app shared. */
@Composable
fun ShareImport(nav: Navigator) {
    val context = LocalContext.current
    val app = context.nest
    val files by app.shared.collectAsStateWithLifecycle()
    val notebooks by rememberQuery { notebooks() }
    var creating by rememberSaveable { mutableStateOf(false) }
    val list = notebooks
    if (files.isEmpty() || list == null) return

    fun save(notebook: suspend () -> Long) {
        val chosen = files
        app.shared.value = emptyList()
        creating = false
        context.toast(if (chosen.size == 1) "Importing…" else "Importing ${chosen.size} files…")
        app.scope.launch(Dispatchers.Main) {
            val id = withContext(Dispatchers.IO) { notebook() }
            val problem = withContext(Dispatchers.IO) { importAll(app, id, chosen) }
            if (problem != null) app.toast(problem)
            // The screen can be gone by now, for example after a rotation.
            if ((context as? Activity)?.isDestroyed == false) nav.notebook(id)
        }
    }

    if (creating || list.isEmpty()) {
        NewNotebookSheet(
            onDismiss = { if (list.isEmpty()) app.shared.value = emptyList() else creating = false },
            onCreate = { name, language -> save { app.repository.addNotebook(name, language) } },
        )
    } else {
        PickNotebookSheet(
            title = if (files.size == 1) "Add the sound file to" else "Add ${files.size} sound files to",
            notebooks = list,
            onDismiss = { app.shared.value = emptyList() },
            onPick = { id -> save { id } },
            onCreateNew = { creating = true },
        )
    }
}

/** Imports what it can and returns a message about the rest, or null when everything worked. */
private fun importAll(context: Context, notebookId: Long, files: List<Uri>): String? {
    val problems = files.mapNotNull { uri ->
        runCatching { AudioFiles.import(context, context.nest.repository, notebookId, uri) }.exceptionOrNull()
    }
    return when {
        problems.isEmpty() -> null
        files.size == 1 -> problems.first().message ?: "The file couldn't be imported."
        else -> "${problems.size} of ${files.size} files couldn't be imported."
    }
}
