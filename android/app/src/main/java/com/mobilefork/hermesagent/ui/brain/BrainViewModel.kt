package com.mobilefork.hermesagent.ui.brain

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.model.InterAgentMessageEntity
import com.example.data.model.LibraryItem
import com.example.data.model.WorkspaceProfile
import com.example.data.model.WorkspaceTaskEntity
import com.example.data.model.WorkspaceTaskStatus
import com.mobilefork.hermesagent.calendar.CalendarChange
import com.mobilefork.hermesagent.calendar.CalendarEvent
import com.mobilefork.hermesagent.library.LibraryDesk
import com.mobilefork.hermesagent.library.newPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** The library (notes and documents), calendar and projects, kept on this phone. */
class BrainViewModel(application: Application) : AndroidViewModel(application) {
    private val workspaceStore = BrainWorkspaceStore(application)
    private val database by lazy { AppDatabase.getDatabase(application) }

    internal val library = LibraryDesk(application, viewModelScope)
    val libraryItems: StateFlow<List<LibraryItem>> = library.items.map { it.orEmpty() }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _calendarEvents = MutableStateFlow<List<CalendarEvent>>(emptyList())
    val calendarEvents: StateFlow<List<CalendarEvent>> = _calendarEvents.asStateFlow()

    private val _workspaces = MutableStateFlow(workspaceStore.load() ?: defaultBrainWorkspaces())
    val workspaces: StateFlow<List<WorkspaceProfile>> = _workspaces.asStateFlow()

    private val _activeWorkspaceId = MutableStateFlow(MAIN_WORKSPACE_ID)
    val activeWorkspaceId: StateFlow<String> = _activeWorkspaceId.asStateFlow()

    val tasks: StateFlow<List<WorkspaceTaskEntity>> by lazy {
        database.workspaceTaskDao.getAllTasks().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val interAgentMessages: StateFlow<List<InterAgentMessageEntity>> by lazy {
        _activeWorkspaceId
            .flatMapLatest { id -> database.interAgentMessageDao.getMessagesForWorkspace(id) }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    }

    init {
        // Collecting also delivers the current value, which is the first load; after that, every
        // change by a page or by the agent reloads what is on screen.
        viewModelScope.launch(Dispatchers.IO) {
            BrainDataStore.revision.collect { _calendarEvents.value = BrainDataStore.calendar(application) }
        }
    }

    // ---------------------------------------------------------------- library

    /** The page of the library that stays with [event]; its id is known at once, the page follows. */
    fun addPageFor(event: CalendarEvent): String = newPage(event.title).also { library.add(it) }.id

    // ---------------------------------------------------------------- calendar

    /** Adds, changes or takes out events; the same change [CalendarChange.undone] puts them back. */
    fun changeCalendar(change: CalendarChange) {
        viewModelScope.launch(Dispatchers.IO) { BrainDataStore.withCalendar(getApplication(), change::applyTo) }
    }

    // ---------------------------------------------------------------- projects

    fun selectWorkspace(id: String) {
        _activeWorkspaceId.value = id
    }

    fun saveWorkspace(workspace: WorkspaceProfile) {
        val current = _workspaces.value
        val updated = if (current.any { it.id == workspace.id }) {
            current.map { if (it.id == workspace.id) workspace else it }
        } else {
            current + workspace
        }
        persistWorkspaces(updated)
    }

    fun deleteWorkspace(id: String) {
        val remaining = _workspaces.value.filter { it.id != id }
        if (remaining.isEmpty()) return
        if (_activeWorkspaceId.value == id) _activeWorkspaceId.value = remaining.first().id
        persistWorkspaces(remaining)
    }

    private fun persistWorkspaces(updated: List<WorkspaceProfile>) {
        _workspaces.value = updated
        viewModelScope.launch(Dispatchers.IO) { workspaceStore.save(updated) }
    }

    /** Files attached to a project, as the project's Files page lists them. */
    fun attachedFiles(workspaces: List<WorkspaceProfile>): List<File> =
        workspaces.flatMap { it.attachedFiles }.map(::File).filter { it.isFile }.distinct()

    fun createTask(workspaceId: String, title: String, instructions: String, role: String) {
        viewModelScope.launch(Dispatchers.IO) {
            database.workspaceTaskDao.insertTask(
                WorkspaceTaskEntity(
                    workspaceId = workspaceId,
                    title = title,
                    instructions = instructions,
                    assignedSubRole = role,
                ),
            )
        }
    }

    fun updateTaskStatus(taskId: Long, status: WorkspaceTaskStatus, summary: String) {
        viewModelScope.launch(Dispatchers.IO) { database.workspaceTaskDao.updateTaskStatus(taskId, status, summary) }
    }

    fun deleteTask(taskId: String) {
        val id = taskId.toLongOrNull() ?: return
        viewModelScope.launch(Dispatchers.IO) { database.workspaceTaskDao.deleteTaskById(id) }
    }

    companion object {
        /** The core project, which is the main agent. */
        const val MAIN_WORKSPACE_ID = "agent_hermes"
    }
}
