package com.klein.studentplanner.architecture

import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentId
import com.klein.studentplanner.model.Importance
import com.klein.studentplanner.presentation.*
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.Executor

class AssignmentStoreTest {
    private val service = ControlledAssignmentService()
    private val generatedId = AssignmentId.generate()
    private val store = AssignmentStore(service, Executor(Runnable::run)) { generatedId }

    @Test
    fun initialStateLoadsOnceThroughLifecycleOwnerAndHandlesFailureAndRetry() {
        assertEquals(AssignmentListState(), store.state)
        val viewModel = AssignmentViewModel(store)
        assertEquals(1L, viewModel.state.activeLoad)
        repeat(2) { assertFalse(viewModel.state.hasLoaded) }
        assertEquals(listOf(1L), service.loads.keys.toList())
        service.failLoad(1)
        assertFalse(store.state.hasLoaded)
        assertNull(store.state.activeLoad)
        assertEquals(AssignmentIssue(AssignmentOperation.Load), store.state.issue)
        viewModel.dispatch(AssignmentAction.Load)
        assertEquals(2L, store.state.activeLoad)
        assertNull(store.state.issue)
        service.completeLoad(2, emptyList())
        assertTrue(store.state.hasLoaded)
        assertEquals(2L, store.state.requestId)
        assertNull(store.state.activeLoad)
    }

    @Test
    fun createsValidAssignmentAndReplacesTheSameIdOnEditOnlyAfterCommit() {
        load()
        val initial = requireNotNull(store.state.draftFor(null))
        assertEquals(AssignmentDraft(), initial)
        assertNull(store.state.draftFor(""))
        assertNull(store.state.draftFor("invalid"))
        val missing = AssignmentId.generate()
        assertNull(store.state.draftFor(missing.toString()))
        store.dispatch(AssignmentAction.SaveDraft("editor", initial.copy(subject = " ")))
        assertEquals(AssignmentIssue(AssignmentOperation.Save, "editor"), store.state.issue)
        assertTrue(service.writes.isEmpty())

        val submit = AssignmentAction.SaveDraft("editor", initial.copy(subject = "Математика", description = "Решить пример"))
        store.dispatch(submit)
        store.dispatch(submit)
        assertEquals(listOf(2L), service.writes.keys.toList())
        assertTrue(store.state.assignments.isEmpty())
        assertEquals(generatedId, service.writes.getValue(2).snapshot.single().uid)
        service.completeWrite(2)
        assertEquals(SaveReceipt(2, "editor"), store.state.saveReceipt)
        store.dispatch(submit)
        assertTrue(service.writes.isEmpty())
        store.dispatch(AssignmentAction.ConsumeSave(SaveReceipt(2, "wrong editor")))
        assertNotNull(store.state.saveReceipt)
        store.dispatch(AssignmentAction.ConsumeSave(SaveReceipt(2, "editor")))
        assertNull(store.state.saveReceipt)

        val editor = requireNotNull(store.state.draftFor(generatedId.toString()))
        store.dispatch(AssignmentAction.SaveDraft("edit", editor.copy(id = missing)))
        assertTrue(service.writes.isEmpty())
        store.dispatch(AssignmentAction.SaveDraft("edit", editor.copy(description = "Проверить решение", isDone = true)))
        assertEquals("Решить пример", store.state.assignments.single().text)
        service.completeWrite(3)
        assertEquals(generatedId, store.state.assignments.single().uid)
        assertEquals("Проверить решение", store.state.assignments.single().text)
        assertTrue(store.state.assignments.single().isDone)
    }

    @Test
    fun deleteAndCompletionUseOneWriteAtATimeAndPreserveEarlierSnapshots() {
        val first = assignment("Оставить")
        val second = assignment("Удалить")
        val incoming = mutableListOf(first, second)
        load(incoming)
        val previous = store.state
        incoming.clear()
        assertEquals(listOf(first, second), previous.assignments)
        assertThrows(UnsupportedOperationException::class.java) {
            (previous.assignments as MutableList<Assignment>).clear()
        }
        store.dispatch(AssignmentAction.SetDone(first.uid, true))
        store.dispatch(AssignmentAction.Delete(second.uid))
        store.dispatch(AssignmentAction.Load)
        assertEquals(AssignmentOperation.Completion, store.state.pendingWrite?.operation)
        assertEquals(listOf(2L), service.writes.keys.toList())
        assertTrue(service.loads.isEmpty())
        service.completeWrite(2)
        assertTrue(store.state.assignments.first().isDone)
        store.dispatch(AssignmentAction.Delete(second.uid))
        service.completeWrite(3)
        assertEquals(listOf(first.copy(isDone = true)), store.state.assignments)
        assertEquals(listOf(first, second), previous.assignments)
    }

    @Test
    fun failedSaveKeepsCommittedDataAndProducesNoNavigationReceipt() {
        val saved = assignment("Исходный текст")
        load(listOf(saved))
        val draft = requireNotNull(store.state.draftFor(saved.uid.toString())).copy(description = "Черновик")
        val save = AssignmentAction.SaveDraft("editor", draft)
        store.dispatch(save)
        service.failWrite(2)
        assertEquals(listOf(saved), store.state.assignments)
        assertNull(store.state.pendingWrite)
        assertNull(store.state.saveReceipt)
        assertEquals(AssignmentIssue(AssignmentOperation.Save, "editor"), store.state.issue)
        store.dispatch(save)
        service.completeWrite(3)
        assertEquals("Черновик", store.state.assignments.single().text)
        assertNull(store.state.issue)
        assertEquals(SaveReceipt(3, "editor"), store.state.saveReceipt)
    }

    @Test
    fun confirmedHsvIsPreservedWhenAssignmentIsReopenedInSession() {
        load()
        val custom = PickerColor(285f, .8f, 0f)
        store.dispatch(AssignmentAction.SaveDraft("editor", AssignmentDraft(
            subject = "Графика", description = "Подготовить палитру", customColor = custom, usesCustomColor = true,
        )))
        service.completeWrite(2)
        val selected = requireNotNull(store.state.draftFor(generatedId.toString()))
        assertEquals(custom, selected.customColor)
        assertTrue(selected.usesCustomColor)
        assertEquals(0, selected.color.rgb)
        store.dispatch(AssignmentAction.ConsumeSave(SaveReceipt(2, "editor")))
        store.dispatch(AssignmentAction.SaveDraft("editor", selected.copy(usesCustomColor = false)))
        service.completeWrite(3)
        val reopened = requireNotNull(store.state.draftFor(generatedId.toString()))
        assertEquals(custom, reopened.customColor)
        assertFalse(reopened.usesCustomColor)
        assertEquals(0xFFFFFF, reopened.color.rgb)
    }

    @Test
    fun secondLoadWinsAndLateAUnableToRestoreDeletedAssignments() {
        val current = assignment("current B")
        val stale = assignment("stale A")
        store.dispatch(AssignmentAction.Load)
        store.dispatch(AssignmentAction.Load)
        assertEquals(listOf(1L, 2L), service.loads.keys.toList())
        service.completeLoad(2, listOf(current))
        val afterB = store.state
        assertEquals(listOf(current), afterB.assignments)
        service.completeLoad(1, listOf(stale))
        assertSame(afterB, store.state)
        println("B(2) -> " + afterB.assignments.map(Assignment::text) + "; late A(1) -> " + store.state.assignments.map(Assignment::text))

        store.dispatch(AssignmentAction.Load)
        store.dispatch(AssignmentAction.Load)
        service.completeLoad(4, listOf(current))
        store.dispatch(AssignmentAction.Delete(current.uid))
        service.completeWrite(5)
        service.completeLoad(3, listOf(current, stale))
        assertTrue(store.state.assignments.isEmpty())
        assertNull(store.state.activeLoad)
        assertNull(store.state.issue)
    }

    @Test
    fun staleFailureCannotStopCurrentLoadOrOverrideItsSuccess() {
        val current = assignment("Актуально")
        store.dispatch(AssignmentAction.Load)
        store.dispatch(AssignmentAction.Load)
        val waiting = store.state
        service.failLoad(1)
        assertSame(waiting, store.state)
        assertEquals(2L, store.state.activeLoad)
        service.completeLoad(2, listOf(current))
        store.dispatch(AssignmentAction.Load)
        store.dispatch(AssignmentAction.Load)
        service.completeLoad(4, listOf(current))
        val loaded = store.state
        service.failLoad(3)
        assertSame(loaded, store.state)
        assertNull(store.state.issue)
    }

    @Test
    fun queuedCommandsAndReentrantResultsDrainInOneOwnerTaskInFifoOrder() {
        val tasks = ArrayDeque<Runnable>()
        val events = mutableListOf<Long>()
        val immediate = object : AssignmentService {
            override fun load(id: Long, respond: (AssignmentAction.LoadResult) -> Unit) {
                events += id
                respond(AssignmentAction.Loaded(id, listOf(assignment("load $id"))))
            }

            override fun write(id: Long, assignments: List<Assignment>, respond: (AssignmentAction.WriteResult) -> Unit) {
                error("Unexpected write")
            }
        }
        val queued = AssignmentStore(immediate, Executor { tasks.addLast(it) }) { generatedId }
        queued.dispatch(AssignmentAction.Load)
        queued.dispatch(AssignmentAction.Load)
        assertEquals(1, tasks.size)
        assertEquals(AssignmentListState(), queued.state)
        tasks.removeFirst().run()
        assertTrue(tasks.isEmpty())
        assertEquals(listOf(1L, 2L), events)
        assertEquals("load 2", queued.state.assignments.single().text)
        assertNull(queued.state.activeLoad)
    }

    private fun load(assignments: List<Assignment> = emptyList()) {
        store.dispatch(AssignmentAction.Load)
        service.completeLoad(1, assignments)
    }

    private fun assignment(text: String): Assignment =
        Assignment(text = text, subject = "Физика", importance = Importance.NORMAL)
}

private class ControlledAssignmentService : AssignmentService {
    data class Write(val snapshot: List<Assignment>, val respond: (AssignmentAction.WriteResult) -> Unit)

    val loads = linkedMapOf<Long, (AssignmentAction.LoadResult) -> Unit>()
    val writes = linkedMapOf<Long, Write>()

    override fun load(id: Long, respond: (AssignmentAction.LoadResult) -> Unit) {
        check(loads.put(id, respond) == null)
    }

    override fun write(id: Long, assignments: List<Assignment>, respond: (AssignmentAction.WriteResult) -> Unit) {
        check(writes.put(id, Write(assignments, respond)) == null)
    }

    fun completeLoad(id: Long, assignments: List<Assignment>) =
        requireNotNull(loads.remove(id)).invoke(AssignmentAction.Loaded(id, assignments))

    fun failLoad(id: Long) = requireNotNull(loads.remove(id)).invoke(AssignmentAction.LoadFailed(id))

    fun completeWrite(id: Long) = requireNotNull(writes.remove(id)).let {
        it.respond(AssignmentAction.Written(id, it.snapshot))
    }

    fun failWrite(id: Long) = requireNotNull(writes.remove(id)).respond(AssignmentAction.WriteFailed(id))
}
