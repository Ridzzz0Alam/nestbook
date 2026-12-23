package com.binarynest.nestnotebook.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.binarynest.nestnotebook.core.SourceRef
import com.binarynest.nestnotebook.nest
import com.binarynest.nestnotebook.record.RecorderService

/** Where screens can go. */
class Navigator(private val go: (String) -> Unit, val back: () -> Unit) {
    fun notebook(id: Long, chat: Boolean = false) = go("notebook/$id?chat=$chat")
    fun recording(id: Long, segment: Int = -1) = go("recording/$id?segment=$segment")
    fun note(id: Long) = go("note/$id")
    fun settings() = go("settings")
    fun settings(page: SettingsPage) = go("settings/${page.name}")
    fun search() = go("search")
    fun trash() = go("trash")
    fun tour() = go("tour")
    fun cite(ref: SourceRef) = when (ref) {
        is SourceRef.InRecording -> recording(ref.recordingId, ref.segmentIdx)
        is SourceRef.InNote -> note(ref.noteId)
    }
}

@Composable
fun NestNavigation() {
    val controller = rememberNavController()
    val nav = Navigator(go = { controller.navigate(it) }, back = { controller.popBackStack() })
    val context = LocalContext.current

    val message by RecorderService.message.collectAsStateWithLifecycle()
    LaunchedEffect(message) {
        message?.let {
            context.toast(it)
            RecorderService.messageShown()
        }
    }

    ShareImport(nav)

    val opening by context.nest.opening.collectAsStateWithLifecycle()
    LaunchedEffect(opening) {
        opening?.let {
            context.nest.opening.value = null
            nav.recording(it)
        }
    }

    val id = navArgument("id") { type = NavType.LongType }
    NavHost(controller, startDestination = "notebooks") {
        composable("notebooks") { HomeScreen(nav) }
        composable(
            "notebook/{id}?chat={chat}",
            listOf(id, navArgument("chat") { type = NavType.BoolType; defaultValue = false }),
        ) { NotebookScreen(it.arguments!!.getLong("id"), nav, it.arguments!!.getBoolean("chat")) }
        composable(
            "recording/{id}?segment={segment}",
            listOf(id, navArgument("segment") { type = NavType.IntType; defaultValue = -1 }),
        ) { RecordingScreen(it.arguments!!.getLong("id"), it.arguments!!.getInt("segment"), nav) }
        composable("note/{id}", listOf(id)) { NoteScreen(it.arguments!!.getLong("id"), nav) }
        composable("settings") { SettingsScreen(nav) }
        composable("settings/{page}") { SettingsPageScreen(SettingsPage.valueOf(it.arguments!!.getString("page")!!), nav) }
        composable("search") { SearchScreen(nav) }
        composable("tour") { TourScreen(nav) }
        composable("trash") { TrashScreen(nav) }
    }
}
