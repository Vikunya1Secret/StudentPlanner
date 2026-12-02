package com.klein.studentplanner.architecture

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
        assertSame(loading, reduce(loading, AssignmentAction.Loaded(3, emptyList())))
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
        val committed = reduce(writing, AssignmentAction.Written(7, emptyList()))
        assertEquals(SaveReceipt(7, "editor"), committed.saveReceipt)
        assertSame(committed, reduce(committed, AssignmentAction.Written(7, emptyList())))
        assertNull(reduce(committed, AssignmentAction.ConsumeSave(SaveReceipt(7, "editor"))).saveReceipt)
    }
}
