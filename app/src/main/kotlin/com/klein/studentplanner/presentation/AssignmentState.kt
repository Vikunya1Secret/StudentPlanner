package com.klein.studentplanner.presentation

import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentId
import java.util.Collections

internal enum class AssignmentOperation { Load, Save, Delete, Completion }

internal data class AssignmentIssue(val operation: AssignmentOperation, val editor: String? = null)
internal data class SaveReceipt(val requestId: Long, val editor: String)
internal data class PaletteSelection(val color: PickerColor, val selected: Boolean)

internal data class PendingWrite(
    val requestId: Long,
    val operation: AssignmentOperation,
    val editor: String?,
    val editedId: AssignmentId? = null,
    val palette: PaletteSelection? = null,
)

internal data class AssignmentListState(
    val assignments: List<Assignment> = emptyList(),
    val palettes: Map<AssignmentId, PaletteSelection> = emptyMap(),
    val hasLoaded: Boolean = false,
    val requestId: Long = 0L,
    val activeLoad: Long? = null,
    val pendingWrite: PendingWrite? = null,
    val issue: AssignmentIssue? = null,
    val saveReceipt: SaveReceipt? = null,
) {
    val canChange: Boolean
        get() = hasLoaded && activeLoad == null && pendingWrite == null && issue?.operation != AssignmentOperation.Load

    fun draftFor(argument: String?): AssignmentDraft? {
        if (argument == null) return AssignmentDraft()
        val id = AssignmentId.parse(argument) ?: return null
        val assignment = assignments.firstOrNull { it.uid == id } ?: return null
        val draft = AssignmentDraft.from(assignment)
        val palette = palettes[id] ?: return draft
        return draft.copy(customColor = palette.color, usesCustomColor = palette.selected)
    }
}

internal sealed interface AssignmentAction {
    sealed interface UserAction : AssignmentAction
    data object Load : UserAction
    data class SaveDraft(val editor: String, val draft: AssignmentDraft) : UserAction
    data class Delete(val id: AssignmentId) : UserAction
    data class SetDone(val id: AssignmentId, val done: Boolean) : UserAction
    data class ConsumeSave(val receipt: SaveReceipt) : UserAction
    data class InvalidDraft(val editor: String) : AssignmentAction
    data class LoadStarted(val id: Long) : AssignmentAction
    data class WriteStarted(val write: PendingWrite) : AssignmentAction

    sealed interface LoadResult : AssignmentAction { val id: Long }
    data class Loaded(override val id: Long, val assignments: List<Assignment>) : LoadResult
    data class LoadFailed(override val id: Long) : LoadResult

    sealed interface WriteResult : AssignmentAction { val id: Long }
    data class Written(override val id: Long, val assignments: List<Assignment>) : WriteResult
    data class WriteFailed(override val id: Long) : WriteResult
}

internal fun reduce(state: AssignmentListState, action: AssignmentAction): AssignmentListState = when (action) {
    AssignmentAction.Load, is AssignmentAction.SaveDraft, is AssignmentAction.Delete, is AssignmentAction.SetDone -> state
    is AssignmentAction.ConsumeSave ->
        if (state.saveReceipt == action.receipt) state.copy(saveReceipt = null) else state
    is AssignmentAction.InvalidDraft -> state.copy(issue = AssignmentIssue(AssignmentOperation.Save, action.editor))
    is AssignmentAction.LoadStarted ->
        state.copy(requestId = action.id, activeLoad = action.id, issue = null)
    is AssignmentAction.Loaded -> if (state.activeLoad != action.id) state else {
        val previousColors = state.assignments.associate { it.uid to it.color }
        val retained = action.assignments.filter { previousColors[it.uid] == it.color }.mapTo(HashSet(), Assignment::uid)
        state.copy(
            assignments = immutableAssignments(action.assignments),
            palettes = Collections.unmodifiableMap(state.palettes.filterKeys { it in retained }),
            hasLoaded = true,
            activeLoad = null,
        )
    }
    is AssignmentAction.LoadFailed -> if (state.activeLoad != action.id) state else
        state.copy(activeLoad = null, issue = AssignmentIssue(AssignmentOperation.Load))
    is AssignmentAction.WriteStarted -> state.copy(
        requestId = action.write.requestId, activeLoad = null, pendingWrite = action.write,
        issue = null, saveReceipt = null,
    )
    is AssignmentAction.Written -> {
        val write = state.pendingWrite
        if (write?.requestId != action.id) state else {
            val ids = action.assignments.mapTo(HashSet(), Assignment::uid)
            val retained = state.palettes.filterKeys { it in ids && it != write.editedId }.toMutableMap()
            val edited = write.editedId
            if (edited != null && edited in ids && write.palette != null) retained[edited] = write.palette
            state.copy(
                assignments = immutableAssignments(action.assignments),
                palettes = Collections.unmodifiableMap(retained),
                pendingWrite = null,
                saveReceipt = write.editor?.let { SaveReceipt(action.id, it) },
            )
        }
    }
    is AssignmentAction.WriteFailed -> {
        val write = state.pendingWrite
        if (write?.requestId != action.id) state else state.copy(
            pendingWrite = null,
            issue = AssignmentIssue(write.operation, write.editor),
        )
    }
}

internal fun immutableAssignments(assignments: List<Assignment>): List<Assignment> =
    Collections.unmodifiableList(ArrayList(assignments))
