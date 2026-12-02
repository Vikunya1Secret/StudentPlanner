package com.klein.studentplanner.presentation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentId
import java.util.concurrent.Executor

internal interface AssignmentService {
    fun load(id: Long, respond: (AssignmentAction.LoadResult) -> Unit)
    fun write(id: Long, assignments: List<Assignment>, respond: (AssignmentAction.WriteResult) -> Unit)
}

/** Drains one mailbox on the supplied owner executor, including reentrant callbacks. */
internal class AssignmentStore(
    private val service: AssignmentService,
    private val owner: Executor,
    private val newId: () -> AssignmentId,
) {
    private val mailbox = ArrayDeque<AssignmentAction>()
    private var draining = false

    var state by mutableStateOf(AssignmentListState())
        private set

    fun dispatch(action: AssignmentAction) {
        val schedule = synchronized(mailbox) {
            mailbox.addLast(action)
            if (draining) false else {
                draining = true
                true
            }
        }
        if (schedule) owner.execute(::drain)
    }

    private fun drain() {
        while (true) {
            val action = synchronized(mailbox) {
                mailbox.removeFirstOrNull().also { if (it == null) draining = false }
            } ?: return
            handle(action)
        }
    }

    private fun handle(action: AssignmentAction) {
        state = reduce(state, action)
        when (action) {
            AssignmentAction.Load -> if (state.pendingWrite == null) {
                val id = state.requestId + 1
                state = reduce(state, AssignmentAction.LoadStarted(id))
                service.load(id, ::dispatch)
            }
            is AssignmentAction.SaveDraft -> if (state.canChange && state.saveReceipt?.editor != action.editor) {
                saveDraft(action)
            }
            is AssignmentAction.Delete -> if (state.canChange && state.assignments.any { it.uid == action.id }) {
                beginWrite(AssignmentOperation.Delete, state.assignments.filterNot { it.uid == action.id })
            }
            is AssignmentAction.SetDone -> if (state.canChange) {
                if (state.assignments.any { it.uid == action.id && it.isDone != action.done }) {
                    beginWrite(AssignmentOperation.Completion, state.assignments.map {
                        if (it.uid == action.id) it.copy(isDone = action.done) else it
                    })
                }
            }
            is AssignmentAction.LoadStarted, is AssignmentAction.WriteStarted, is AssignmentAction.InvalidDraft,
            is AssignmentAction.LoadResult, is AssignmentAction.WriteResult, is AssignmentAction.ConsumeSave -> Unit
        }
    }

    private fun saveDraft(action: AssignmentAction.SaveDraft) {
        val draft = action.draft
        val assignment = draft.toAssignmentOrNull(newId)
        val position = assignment?.let { replacement -> state.assignments.indexOfFirst { it.uid == replacement.uid } } ?: -1
        val creating = draft.id == null
        if (assignment == null || creating == (position >= 0)) {
            state = reduce(state, AssignmentAction.InvalidDraft(action.editor))
            return
        }
        val snapshot = if (creating) listOf(assignment) + state.assignments
        else state.assignments.toMutableList().apply { set(position, assignment) }
        val palette = draft.customColor?.let { PaletteSelection(it, draft.usesCustomColor) }
        beginWrite(AssignmentOperation.Save, snapshot, action.editor, assignment.uid, palette)
    }

    private fun beginWrite(
        operation: AssignmentOperation,
        assignments: List<Assignment>,
        editor: String? = null,
        editedId: AssignmentId? = null,
        palette: PaletteSelection? = null,
    ) {
        val write = PendingWrite(state.requestId + 1, operation, editor, editedId, palette)
        state = reduce(state, AssignmentAction.WriteStarted(write))
        service.write(write.requestId, immutableAssignments(assignments), ::dispatch)
    }
}
