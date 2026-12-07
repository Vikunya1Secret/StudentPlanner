package com.klein.studentplanner.presentation

import com.klein.studentplanner.data.AssignmentSnapshot
import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentId
import java.util.Collections

internal enum class AssignmentOperation { Load, Save, Delete, Completion }

internal enum class AssignmentFailure { Local, ExpiredDeadline }
internal enum class AssignmentEvent { RefreshUnavailable, ChangesNotSynchronized, RetryUnavailable }
internal data class AssignmentIssue(
    val operation: AssignmentOperation,
    val editor: String? = null,
    val failure: AssignmentFailure = AssignmentFailure.Local,
)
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
    val localRevision: Long = 0L,
    val activeLoad: Long? = null,
    val activeRefresh: Long? = null,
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
    data object RetryNetwork : UserAction
    data class SaveDraft(val editor: String, val draft: AssignmentDraft) : UserAction
    data class Delete(val id: AssignmentId) : UserAction
    data class SetDone(val id: AssignmentId, val done: Boolean) : UserAction
    data class ConsumeSave(val receipt: SaveReceipt) : UserAction
    data class InvalidDraft(val editor: String, val failure: AssignmentFailure = AssignmentFailure.Local) : AssignmentAction
    data class LoadStarted(val id: Long) : AssignmentAction
    data class RetryStarted(val id: Long) : AssignmentAction
    data class WriteStarted(val write: PendingWrite) : AssignmentAction

    sealed interface LoadResult : AssignmentAction { val id: Long }
    data class Loaded(override val id: Long, val snapshot: AssignmentSnapshot) : LoadResult
    data class LoadFailed(override val id: Long) : LoadResult
    data class Observed(val snapshot: AssignmentSnapshot) : AssignmentAction
    data class RefreshFinished(val id: Long, val successful: Boolean, val manual: Boolean = false) : AssignmentAction
    data class SynchronizationFinished(val successful: Boolean) : AssignmentAction

    sealed interface WriteResult : AssignmentAction { val id: Long }
    data class Written(override val id: Long, val snapshot: AssignmentSnapshot) : WriteResult
    data class WriteFailed(override val id: Long, val failure: AssignmentFailure = AssignmentFailure.Local) : WriteResult
}

internal fun reduce(state: AssignmentListState, action: AssignmentAction): AssignmentListState = when (action) {
    AssignmentAction.Load, AssignmentAction.RetryNetwork, is AssignmentAction.SaveDraft, is AssignmentAction.Delete, is AssignmentAction.SetDone -> state
    is AssignmentAction.ConsumeSave ->
        if (state.saveReceipt == action.receipt) state.copy(saveReceipt = null) else state
    is AssignmentAction.InvalidDraft -> state.copy(issue = AssignmentIssue(AssignmentOperation.Save, action.editor, action.failure))
    is AssignmentAction.LoadStarted ->
        state.copy(requestId = action.id, activeLoad = action.id, activeRefresh = null, issue = null)
    is AssignmentAction.RetryStarted -> state.copy(requestId = action.id, activeRefresh = action.id)
    is AssignmentAction.Loaded -> if (state.activeLoad != action.id) state else
        state.withSnapshot(action.snapshot).copy(hasLoaded = true, activeLoad = null, activeRefresh = action.id)
    is AssignmentAction.LoadFailed -> if (state.activeLoad != action.id) state else
        state.copy(activeLoad = null, issue = AssignmentIssue(AssignmentOperation.Load))
    is AssignmentAction.Observed -> state.withSnapshot(action.snapshot)
    is AssignmentAction.RefreshFinished -> if (state.activeRefresh == action.id) state.copy(activeRefresh = null) else state
    is AssignmentAction.SynchronizationFinished -> state
    is AssignmentAction.WriteStarted -> state.copy(
        requestId = action.write.requestId, activeLoad = null, pendingWrite = action.write,
        issue = null, saveReceipt = null,
    )
    is AssignmentAction.Written -> {
        val write = state.pendingWrite
        if (write?.requestId != action.id) state else {
            val saved = state.withSnapshot(action.snapshot)
            val retained = saved.palettes.toMutableMap()
            val edited = write.editedId
            val written = edited == null || action.snapshot.assignments.any { it.uid == edited }
            if (edited != null && saved.localRevision == action.snapshot.revision) {
                retained.remove(edited)
                if (written && write.palette != null) retained[edited] = write.palette
            }
            saved.copy(
                palettes = Collections.unmodifiableMap(retained),
                pendingWrite = null,
                saveReceipt = write.editor?.takeIf { written }?.let { SaveReceipt(action.id, it) },
                issue = if (written) null else AssignmentIssue(write.operation, write.editor, AssignmentFailure.ExpiredDeadline),
            )
        }
    }
    is AssignmentAction.WriteFailed -> {
        val write = state.pendingWrite
        if (write?.requestId != action.id) state else state.copy(
            pendingWrite = null,
            issue = AssignmentIssue(write.operation, write.editor, action.failure),
        )
    }
}

private fun AssignmentListState.withSnapshot(snapshot: AssignmentSnapshot): AssignmentListState {
    if (snapshot.revision <= localRevision) return this
    val previousColors = assignments.associate { it.uid to it.color }
    val retained = snapshot.assignments.filter { previousColors[it.uid] == it.color }.mapTo(HashSet(), Assignment::uid)
    return copy(
        assignments = Collections.unmodifiableList(ArrayList(snapshot.assignments)),
        palettes = Collections.unmodifiableMap(palettes.filterKeys { it in retained }),
        localRevision = snapshot.revision,
    )
}
