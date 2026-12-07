package com.klein.studentplanner.presentation

import com.klein.studentplanner.data.AssignmentChange
import com.klein.studentplanner.data.AssignmentRepository
import com.klein.studentplanner.data.WriteProgress
import com.klein.studentplanner.model.AssignmentId
import com.klein.studentplanner.storage.ExpiredAssignmentException
import java.io.IOException
import java.time.Clock
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import org.slf4j.LoggerFactory

internal class AssignmentStore(
    private val repository: AssignmentRepository,
    private val newId: () -> AssignmentId,
    private val clock: Clock,
) {
    private val actions = Channel<AssignmentAction>(Channel.UNLIMITED)
    private val notices = Channel<AssignmentEvent>(Channel.UNLIMITED)
    private val mutableState = MutableStateFlow(AssignmentListState())
    val state = mutableState.asStateFlow()
    val events = notices.receiveAsFlow()

    fun startIn(scope: CoroutineScope) {
        scope.launch(CoroutineName("assignment-actions")) {
            launch(CoroutineName("assignment-observer")) {
                repository.observeAssignments().collect { dispatch(AssignmentAction.Observed(it)) }
            }
            for (action in actions) handle(action, this)
        }
    }

    fun dispatch(action: AssignmentAction) {
        actions.trySend(action)
    }

    fun close() {
        actions.cancel()
        notices.close()
    }

    private fun publish(action: AssignmentAction) {
        mutableState.value = reduce(state.value, action)
    }

    private fun handle(action: AssignmentAction, scope: CoroutineScope) {
        val prior = state.value
        publish(action)
        when (action) {
            AssignmentAction.Load -> if (prior.pendingWrite == null) load(scope)
            AssignmentAction.RetryNetwork -> if (prior.canChange && prior.activeRefresh == null) retryNetwork(scope)
            is AssignmentAction.SaveDraft -> if (prior.canChange && prior.saveReceipt?.editor != action.editor) {
                saveDraft(action, scope)
            }
            is AssignmentAction.Delete -> if (prior.canChange && prior.assignments.any { it.uid == action.id }) {
                beginWrite(scope, AssignmentOperation.Delete, AssignmentChange.Delete(action.id))
            }
            is AssignmentAction.SetDone -> if (prior.canChange) {
                if (prior.assignments.any { it.uid == action.id && it.isDone != action.done }) {
                    beginWrite(scope, AssignmentOperation.Completion, AssignmentChange.SetDone(action.id, action.done))
                }
            }
            is AssignmentAction.RefreshFinished -> if (prior.activeRefresh == action.id && !action.successful) {
                notify(if (action.manual) AssignmentEvent.RetryUnavailable else AssignmentEvent.RefreshUnavailable)
            }
            is AssignmentAction.SynchronizationFinished -> if (!action.successful) {
                notify(AssignmentEvent.ChangesNotSynchronized)
            }
            is AssignmentAction.LoadStarted, is AssignmentAction.RetryStarted, is AssignmentAction.WriteStarted, is AssignmentAction.InvalidDraft,
            is AssignmentAction.LoadResult, is AssignmentAction.WriteResult, is AssignmentAction.ConsumeSave,
            is AssignmentAction.Observed -> Unit
        }
    }

    private fun load(scope: CoroutineScope) {
        val id = state.value.requestId + 1
        publish(AssignmentAction.LoadStarted(id))
        scope.launch(CoroutineName("assignment-load-$id")) {
            val snapshot = try {
                repository.load()
            } catch (_: IOException) {
                dispatch(AssignmentAction.LoadFailed(id))
                return@launch
            } catch (_: SecurityException) {
                dispatch(AssignmentAction.LoadFailed(id))
                return@launch
            }
            dispatch(AssignmentAction.Loaded(id, snapshot))
            dispatch(AssignmentAction.RefreshFinished(id, repository.refreshFromBackend()))
        }
    }

    private fun retryNetwork(scope: CoroutineScope) {
        val id = state.value.requestId + 1
        publish(AssignmentAction.RetryStarted(id))
        scope.launch(CoroutineName("assignment-retry-$id")) {
            dispatch(AssignmentAction.RefreshFinished(id, repository.retryNetwork(), manual = true))
        }
    }

    private fun saveDraft(action: AssignmentAction.SaveDraft, scope: CoroutineScope) {
        val draft = action.draft
        if (draft.deadline?.let { it <= clock.instant() } == true) {
            publish(AssignmentAction.InvalidDraft(action.editor, AssignmentFailure.ExpiredDeadline))
            return
        }
        val assignment = draft.toAssignmentOrNull(newId)
        val exists = assignment != null && state.value.assignments.any { it.uid == assignment.uid }
        if (assignment == null || (draft.id == null) == exists) {
            publish(AssignmentAction.InvalidDraft(action.editor))
            return
        }
        val palette = draft.customColor?.let { PaletteSelection(it, draft.usesCustomColor) }
        beginWrite(scope, AssignmentOperation.Save, AssignmentChange.Save(assignment), action.editor, assignment.uid, palette)
    }

    private fun beginWrite(
        scope: CoroutineScope,
        operation: AssignmentOperation,
        change: AssignmentChange,
        editor: String? = null,
        editedId: AssignmentId? = null,
        palette: PaletteSelection? = null,
    ) {
        val id = state.value.requestId + 1
        publish(AssignmentAction.WriteStarted(PendingWrite(id, operation, editor, editedId, palette)))
        scope.launch(CoroutineName("assignment-write-$id")) {
            try {
                repository.write(change).collect { result ->
                    dispatch(when (result) {
                        is WriteProgress.Persisted -> AssignmentAction.Written(id, result.snapshot)
                        is WriteProgress.Synchronized -> AssignmentAction.SynchronizationFinished(result.successful)
                    })
                }
            } catch (_: ExpiredAssignmentException) {
                dispatch(AssignmentAction.WriteFailed(id, AssignmentFailure.ExpiredDeadline))
            } catch (_: IOException) {
                dispatch(AssignmentAction.WriteFailed(id))
            } catch (_: SecurityException) {
                dispatch(AssignmentAction.WriteFailed(id))
            }
        }
    }

    private fun notify(event: AssignmentEvent) {
        if (notices.trySend(event).isSuccess) logger.info("queued notice={}", event)
    }

    private companion object {
        val logger = LoggerFactory.getLogger("AssignmentStore")
    }
}
