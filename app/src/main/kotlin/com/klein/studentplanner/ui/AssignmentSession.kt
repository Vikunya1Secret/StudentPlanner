package com.klein.studentplanner.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentId

/** Activity-scoped in-memory list, retained across configuration changes. */
internal class AssignmentSession : ViewModel() {
    private data class Entry(
        val assignment: Assignment,
        val customColor: PickerColor? = null,
        val usesCustomColor: Boolean = false,
    )

    private var entries by mutableStateOf(emptyList<Entry>())
    private var initialized = false
    var storageUnavailable by mutableStateOf(false)
        private set

    val assignments: List<Assignment>
        get() = entries.map(Entry::assignment)

    fun initialize(load: () -> List<Assignment>?) {
        if (initialized) return
        val initialAssignments = load()
        entries = initialAssignments.orEmpty().map { Entry(it) }
        storageUnavailable = initialAssignments == null
        initialized = true
    }

    fun draftFor(argument: String?): AssignmentDraft? {
        if (argument == null) return AssignmentDraft()
        val id = AssignmentId.parse(argument) ?: return null
        val entry = entries.firstOrNull { it.assignment.uid == id } ?: return null
        val draft = AssignmentDraft.from(entry.assignment)
        return if (entry.customColor == null) draft
        else draft.copy(customColor = entry.customColor, usesCustomColor = entry.usesCustomColor)
    }

    fun save(draft: AssignmentDraft): Boolean {
        val replacement = draft.toAssignmentOrNull() ?: return false
        val entry = Entry(replacement, draft.customColor, draft.usesCustomColor)
        if (draft.id == null) {
            entries = listOf(entry) + entries
            return true
        }
        val index = entries.indexOfFirst { it.assignment.uid == draft.id }
        if (index < 0) return false
        entries = entries.toMutableList().apply { set(index, entry) }
        return true
    }

    fun delete(id: AssignmentId) {
        entries = entries.filterNot { it.assignment.uid == id }
    }
}
