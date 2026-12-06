package com.klein.studentplanner.architecture

import com.klein.studentplanner.data.AssignmentSnapshot
import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.Importance
import com.klein.studentplanner.presentation.*
import org.junit.Assert.*
import org.junit.Test

class AssignmentReducerTest {
    @Test
    fun reducerKeepsPreviousSnapshotWhileLoadingAndAcceptsOnlyMatchingResults() {
        val previous = Assignment(text = "Решить", subject = "Математика", importance = Importance.NORMAL)
        val initial = AssignmentListState(assignments = listOf(previous), hasLoaded = true)
        val loading = reduce(initial, AssignmentAction.LoadStarted(4))
        assertEquals(listOf(previous), loading.assignments)
        assertNull(initial.activeLoad)
        assertSame(loading, reduce(loading, AssignmentAction.Loaded(3, AssignmentSnapshot(1, emptyList()))))
        val failed = reduce(loading, AssignmentAction.LoadFailed(4))
        assertEquals(listOf(previous), failed.assignments)
        assertEquals(AssignmentIssue(AssignmentOperation.Load), failed.issue)
        assertTrue(failed.hasLoaded)
        assertFalse(failed.canChange)
        assertNull(failed.activeLoad)
    }

    @Test
    fun reducerIgnoresUnexpectedWriteResultsAndProducesOneReceipt() {
        val pending = PendingWrite(7, AssignmentOperation.Save, "editor")
        val writing = reduce(AssignmentListState(hasLoaded = true), AssignmentAction.WriteStarted(pending))
        assertSame(writing, reduce(writing, AssignmentAction.WriteFailed(6)))
        val result = AssignmentAction.Written(7, AssignmentSnapshot(1, emptyList()))
        val committed = reduce(writing, result)
        assertEquals(SaveReceipt(7, "editor"), committed.saveReceipt)
        assertSame(committed, reduce(committed, result))
        assertNull(reduce(committed, AssignmentAction.ConsumeSave(SaveReceipt(7, "editor"))).saveReceipt)
    }

    @Test
    fun newestLocalRevisionWinsEvenWhenLoadIdIsCurrent() {
        val local = Assignment(text = "Новая правка", subject = "Математика", importance = Importance.NORMAL)
        val state = reduce(AssignmentListState(), AssignmentAction.Observed(AssignmentSnapshot(8, listOf(local))))
        val loading = reduce(state, AssignmentAction.LoadStarted(4))
        val loaded = reduce(loading, AssignmentAction.Loaded(4, AssignmentSnapshot(7, emptyList())))
        assertEquals(8L, loaded.localRevision)
        assertEquals(listOf(local), loaded.assignments)
        assertNull(loaded.activeLoad)
    }
}
