package com.klein.studentplanner.ui

import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentId
import com.klein.studentplanner.model.Importance
import org.junit.Assert.*
import org.junit.Test

class AssignmentSessionTest {
    @Test
    fun sessionUsesInitialSnapshotOnlyOnceAndHandlesUnavailableStorage() {
        val session = AssignmentSession()
        val saved = Assignment(text = "Проверить расчёты", subject = "Физика", importance = Importance.NORMAL)
        val initial = mutableListOf(saved)
        session.initialize { initial }
        initial.clear()
        session.initialize { error("Repeated initialization") }
        assertEquals(listOf(saved), session.assignments)
        assertFalse(session.storageUnavailable)

        val unavailable = AssignmentSession()
        unavailable.initialize { null }
        assertTrue(unavailable.storageUnavailable)
        assertTrue(unavailable.assignments.isEmpty())
    }

    @Test
    fun creationAndEditingValidateInputsPreserveIdAndRejectUnknownRecords() {
        val session = AssignmentSession()
        session.initialize { emptyList() }
        val initial = requireNotNull(session.draftFor(null))
        assertEquals(AssignmentDraft(), initial)
        assertNull(session.draftFor(""))
        assertNull(session.draftFor("invalid"))
        val missing = AssignmentId.generate()
        assertNull(session.draftFor(missing.toString()))
        assertFalse(session.save(initial.copy(subject = " ")))
        assertTrue(session.assignments.isEmpty())

        assertTrue(session.save(initial.copy(subject = "Математика", description = "Решить пример")))
        val id = session.assignments.single().uid
        val editor = requireNotNull(session.draftFor(id.toString()))
        assertFalse(session.save(editor.copy(id = missing)))
        assertTrue(session.save(editor.copy(description = "Проверить решение", isDone = true)))
        assertEquals(id, session.assignments.single().uid)
        assertEquals("Проверить решение", session.assignments.single().text)
        assertTrue(session.assignments.single().isDone)
        session.delete(id)
        assertTrue(session.assignments.isEmpty())
    }

    @Test
    fun confirmedHsvIsPreservedWhenAssignmentIsReopened() {
        val session = AssignmentSession()
        session.initialize { emptyList() }
        val custom = PickerColor(285f, .8f, 0f)
        assertTrue(session.save(AssignmentDraft(
            subject = "Графика", description = "Подготовить палитру",
            customColor = custom, usesCustomColor = true,
        )))
        val id = session.assignments.single().uid.toString()
        val selected = requireNotNull(session.draftFor(id))
        assertEquals(custom, selected.customColor)
        assertTrue(selected.usesCustomColor)
        assertEquals(0, selected.color.rgb)
        assertTrue(session.save(selected.copy(usesCustomColor = false)))
        val reopened = requireNotNull(session.draftFor(id))
        assertEquals(custom, reopened.customColor)
        assertFalse(reopened.usesCustomColor)
        assertEquals(0xFFFFFF, reopened.color.rgb)
    }
}
