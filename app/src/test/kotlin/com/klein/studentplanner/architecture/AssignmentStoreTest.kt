package com.klein.studentplanner.architecture

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.klein.studentplanner.data.*
import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentId
import com.klein.studentplanner.model.Importance
import com.klein.studentplanner.presentation.*
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AssignmentStoreTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = ControlledRepository()
    private val generatedId = AssignmentId.generate()
    private val now = Instant.parse("2026-12-06T12:00:00Z")
    private val store = AssignmentStore(repository, { generatedId }, Clock.fixed(now, ZoneOffset.UTC))
    private val state get() = store.state.value

    @Before fun setMain() = Dispatchers.setMain(dispatcher)
    @After fun resetMain() = Dispatchers.resetMain()

    @Test
    fun initialStateLoadsOnceThroughLifecycleOwnerAndHandlesFailureAndRetry() = runTest(dispatcher) {
        assertEquals(AssignmentListState(), state)
        val owner = ViewModelStore()
        try {
            val model = provider(owner)[AssignmentViewModel::class]
            runCurrent()
            assertEquals(1L, model.state.value.activeLoad)
            assertSame(model, provider(owner)[AssignmentViewModel::class])
            assertEquals(1, repository.loads.size)
            repository.failLoad(1)
            runCurrent()
            assertFalse(state.hasLoaded)
            assertEquals(AssignmentIssue(AssignmentOperation.Load), state.issue)
            model.dispatch(AssignmentAction.Load)
            runCurrent()
            assertEquals(2L, state.activeLoad)
            assertNull(state.issue)
            repository.completeLoad(2, emptyList())
            runCurrent()
            assertTrue(state.hasLoaded)
            assertNull(state.activeLoad)
        } finally { owner.clear() }
    }

    @Test
    fun createsValidAssignmentAndReplacesTheSameIdOnEditOnlyAfterCommit() = runTest(dispatcher) {
        load()
        val initial = requireNotNull(state.draftFor(null))
        assertEquals(AssignmentDraft(), initial)
        assertNull(state.draftFor(""))
        assertNull(state.draftFor("invalid"))
        val missing = AssignmentId.generate()
        assertNull(state.draftFor(missing.toString()))
        send(AssignmentAction.SaveDraft("editor", initial.copy(subject = " ")))
        assertEquals(AssignmentIssue(AssignmentOperation.Save, "editor"), state.issue)
        assertTrue(repository.writes.isEmpty())

        val submit = AssignmentAction.SaveDraft("editor", initial.copy(subject = "Математика", description = "Решить пример"))
        store.dispatch(submit)
        send(submit)
        assertEquals(1, repository.writes.size)
        assertTrue(state.assignments.isEmpty())
        val created = (repository.writes.single().change as AssignmentChange.Save).assignment
        assertEquals(generatedId, created.uid)
        commit(1, listOf(created))
        assertEquals(SaveReceipt(2, "editor"), state.saveReceipt)
        send(submit)
        assertEquals(1, repository.writes.size)
        send(AssignmentAction.ConsumeSave(SaveReceipt(2, "wrong editor")))
        assertNotNull(state.saveReceipt)
        send(AssignmentAction.ConsumeSave(SaveReceipt(2, "editor")))
        assertNull(state.saveReceipt)

        val editor = requireNotNull(state.draftFor(generatedId.toString()))
        send(AssignmentAction.SaveDraft("edit", editor.copy(id = missing)))
        assertEquals(1, repository.writes.size)
        send(AssignmentAction.SaveDraft("edit", editor.copy(description = "Проверить решение", isDone = true)))
        assertEquals("Решить пример", state.assignments.single().text)
        val edited = (repository.writes.last().change as AssignmentChange.Save).assignment
        commit(2, listOf(edited))
        assertEquals(generatedId, state.assignments.single().uid)
        assertEquals("Проверить решение", state.assignments.single().text)
        assertTrue(state.assignments.single().isDone)
    }

    @Test
    fun deleteAndCompletionUseOneWriteAtATimeAndPreserveEarlierSnapshots() = runTest(dispatcher) {
        val first = assignment("Оставить")
        val second = assignment("Удалить")
        val incoming = mutableListOf(first, second)
        load(incoming)
        val previous = state
        incoming.clear()
        assertEquals(listOf(first, second), previous.assignments)
        assertThrows(UnsupportedOperationException::class.java) {
            (previous.assignments as MutableList<Assignment>).clear()
        }
        store.dispatch(AssignmentAction.SetDone(first.uid, true))
        store.dispatch(AssignmentAction.Delete(second.uid))
        send(AssignmentAction.Load)
        assertEquals(AssignmentOperation.Completion, state.pendingWrite?.operation)
        assertEquals(AssignmentChange.SetDone(first.uid, true), repository.writes.single().change)
        assertEquals(1, repository.loads.size)
        val done = first.copy(isDone = true)
        commit(1, listOf(done, second))
        assertTrue(state.assignments.first().isDone)
        send(AssignmentAction.Delete(second.uid))
        assertEquals(AssignmentChange.Delete(second.uid), repository.writes.last().change)
        commit(2, listOf(done))
        assertEquals(listOf(done), state.assignments)
        assertEquals(listOf(first, second), previous.assignments)
    }

    @Test
    fun failedSaveKeepsCommittedDataAndProducesNoNavigationReceipt() = runTest(dispatcher) {
        val saved = assignment("Исходный текст")
        load(listOf(saved))
        val draft = requireNotNull(state.draftFor(saved.uid.toString())).copy(description = "Черновик")
        val save = AssignmentAction.SaveDraft("editor", draft)
        send(save)
        repository.writes.single().persisted.completeExceptionally(IOException("fixture failure"))
        runCurrent()
        assertEquals(listOf(saved), state.assignments)
        assertNull(state.pendingWrite)
        assertNull(state.saveReceipt)
        assertEquals(AssignmentIssue(AssignmentOperation.Save, "editor"), state.issue)
        assertNull(withTimeoutOrNull(1) { store.events.first() })
        send(save)
        commit(2, listOf(saved.copy(text = "Черновик")))
        assertEquals("Черновик", state.assignments.single().text)
        assertNull(state.issue)
        assertEquals(SaveReceipt(3, "editor"), state.saveReceipt)
    }

    @Test
    fun confirmedHsvIsPreservedWhenAssignmentIsReopenedInSession() = runTest(dispatcher) {
        load()
        val custom = PickerColor(285f, .8f, 0f)
        send(AssignmentAction.SaveDraft("editor", AssignmentDraft(
            subject = "Графика", description = "Подготовить палитру", customColor = custom, usesCustomColor = true,
        )))
        commit(1, listOf((repository.writes.last().change as AssignmentChange.Save).assignment))
        val selected = requireNotNull(state.draftFor(generatedId.toString()))
        assertEquals(custom, selected.customColor)
        assertTrue(selected.usesCustomColor)
        assertEquals(0, selected.color.rgb)
        send(AssignmentAction.ConsumeSave(SaveReceipt(2, "editor")))
        send(AssignmentAction.SaveDraft("editor", selected.copy(usesCustomColor = false)))
        commit(2, listOf((repository.writes.last().change as AssignmentChange.Save).assignment))
        val reopened = requireNotNull(state.draftFor(generatedId.toString()))
        assertEquals(custom, reopened.customColor)
        assertFalse(reopened.usesCustomColor)
        assertEquals(0xFFFFFF, reopened.color.rgb)
    }

    @Test
    fun secondLoadWinsAndLateAUnableToRestoreDeletedAssignments() = runTest(dispatcher) {
        store.startIn(backgroundScope)
        val current = assignment("current B")
        val stale = assignment("stale A")
        store.dispatch(AssignmentAction.Load)
        send(AssignmentAction.Load)
        assertEquals(2, repository.loads.size)
        repository.completeLoad(2, listOf(current))
        runCurrent()
        val afterB = state
        assertEquals(listOf(current), afterB.assignments)
        repository.completeLoad(1, listOf(stale))
        runCurrent()
        assertSame(afterB, state)
        println("B(2) -> " + afterB.assignments.map(Assignment::text) + "; late A(1) -> " + state.assignments.map(Assignment::text))

        store.dispatch(AssignmentAction.Load)
        send(AssignmentAction.Load)
        repository.completeLoad(4, listOf(current))
        runCurrent()
        send(AssignmentAction.Delete(current.uid))
        commit(1, emptyList(), revision = 5)
        repository.completeLoad(3, listOf(current, stale))
        repository.observed.value = AssignmentSnapshot(4, listOf(current))
        runCurrent()
        assertTrue(state.assignments.isEmpty())
        assertNull(state.activeLoad)
        assertNull(state.issue)
        assertEquals(5L, state.localRevision)
    }

    @Test
    fun staleFailureCannotStopCurrentLoadOrOverrideItsSuccess() = runTest(dispatcher) {
        store.startIn(backgroundScope)
        store.dispatch(AssignmentAction.Load)
        send(AssignmentAction.Load)
        val waiting = state
        repository.failLoad(1)
        runCurrent()
        assertSame(waiting, state)
        assertEquals(2L, state.activeLoad)
        repository.completeLoad(2, listOf(assignment("Актуально")))
        runCurrent()
        store.dispatch(AssignmentAction.Load)
        send(AssignmentAction.Load)
        repository.completeLoad(4, emptyList())
        runCurrent()
        val loaded = state
        repository.failLoad(3)
        runCurrent()
        assertSame(loaded, state)
        assertNull(state.issue)
    }

    @Test
    fun queuedCommandsAndImmediateResultsAreProcessedInFifoOrder() = runTest(dispatcher) {
        repository.immediate = true
        store.startIn(backgroundScope)
        store.dispatch(AssignmentAction.Load)
        store.dispatch(AssignmentAction.Load)
        assertEquals(AssignmentListState(), state)
        runCurrent()
        assertEquals(2, repository.loads.size)
        assertEquals("load 2", state.assignments.single().text)
        assertNull(state.activeLoad)
    }

    @Test
    fun pendingSyncDoesNotBlockActionsAndOfflineNoticeHasOneConsumerAcrossSubscriptions() = runTest(dispatcher) {
        load()
        send(AssignmentAction.SaveDraft("editor", AssignmentDraft(subject = "Алгебра", description = "Проверить")))
        val created = (repository.writes.single().change as AssignmentChange.Save).assignment
        commit(1, listOf(created), sync = null)
        assertNotNull(state.saveReceipt)
        assertNull(state.pendingWrite)
        send(AssignmentAction.Delete(created.uid))
        commit(2, emptyList())
        repository.writes.first().synchronized.complete(false)
        runCurrent()
        assertTrue(state.assignments.isEmpty())
        assertNull(state.issue)
        assertEquals(AssignmentEvent.ChangesNotSynchronized, store.events.first())
        assertNull(withTimeoutOrNull(1) { store.events.first() })
        println("network notice buffered without collector, received once, later subscription empty")
    }

    @Test
    fun clearingViewModelCancelsPendingChildrenWithoutAnOfflineNotice() = runTest(dispatcher) {
        val owner = ViewModelStore()
        provider(owner)[AssignmentViewModel::class]
        runCurrent()
        owner.clear()
        runCurrent()
        assertEquals(1, repository.cancelledLoads)
        assertNull(state.issue)
        assertEquals(emptyList<AssignmentEvent>(), store.events.toList())
    }

    @Test
    fun expiredDraftUsesInjectedClockAndNeverStartsWriting() = runTest(dispatcher) {
        load()
        val draft = AssignmentDraft(subject = "Физика", description = "Проверить", deadline = now)
        send(AssignmentAction.SaveDraft("editor", draft))
        assertEquals(AssignmentIssue(AssignmentOperation.Save, "editor", AssignmentFailure.ExpiredDeadline), state.issue)
        assertTrue(repository.writes.isEmpty())
        assertNull(state.saveReceipt)
    }

    private fun provider(owner: ViewModelStore) =
        ViewModelProvider.create(owner, viewModelFactory { initializer { AssignmentViewModel(store) } })

    private fun TestScope.load(items: List<Assignment> = emptyList()) {
        store.startIn(backgroundScope)
        send(AssignmentAction.Load)
        repository.completeLoad(1, items)
        runCurrent()
    }

    private fun TestScope.send(action: AssignmentAction) {
        store.dispatch(action)
        runCurrent()
    }

    private fun TestScope.commit(index: Int, items: List<Assignment>, revision: Long = index + 1L, sync: Boolean? = true) {
        val request = repository.writes[index - 1]
        request.persisted.complete(AssignmentSnapshot(revision, items))
        sync?.let { request.synchronized.complete(it) }
        runCurrent()
    }
}

private fun assignment(text: String): Assignment = Assignment(text = text, subject = "Физика", importance = Importance.NORMAL)

private class ControlledRepository : AssignmentRepository {
    data class Write(
        val change: AssignmentChange,
        val persisted: CompletableDeferred<AssignmentSnapshot> = CompletableDeferred(),
        val synchronized: CompletableDeferred<Boolean> = CompletableDeferred(),
    )

    val loads = mutableListOf<CompletableDeferred<AssignmentSnapshot>>()
    val writes = mutableListOf<Write>()
    val observed = MutableStateFlow<AssignmentSnapshot?>(null)
    var immediate = false
    var cancelledLoads = 0

    override fun observeAssignments() = observed.filterNotNull()
    override suspend fun getAssignment(id: AssignmentId) = observed.value?.assignments?.firstOrNull { it.uid == id }
    override suspend fun refreshFromBackend() = true

    override suspend fun load(): AssignmentSnapshot {
        val reply = CompletableDeferred<AssignmentSnapshot>()
        loads += reply
        if (immediate) completeLoad(loads.size, listOf(assignment("load " + loads.size)))
        try {
            return reply.await()
        } finally {
            if (!reply.isCompleted) cancelledLoads++
        }
    }

    override fun write(change: AssignmentChange): Flow<WriteProgress> = flow {
        val request = Write(change).also { writes += it }
        emit(WriteProgress.Persisted(request.persisted.await()))
        emit(WriteProgress.Synchronized(request.synchronized.await()))
    }

    fun completeLoad(index: Int, assignments: List<Assignment>) {
        loads[index - 1].complete(AssignmentSnapshot(index.toLong(), assignments))
    }

    fun failLoad(index: Int) { loads[index - 1].completeExceptionally(IOException("fixture failure")) }
}
