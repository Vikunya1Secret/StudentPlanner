package com.klein.studentplanner.model

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.util.UUID

class AssignmentTest {
    @Test
    fun generatesUniqueIdsAndUsesDefaults() {
        val first = assignment()
        val second = assignment()

        assertNotEquals(first.uid, second.uid)
        assertEquals(4, first.uid.value.version())
        assertEquals(AssignmentColor.WHITE, first.color)
        assertNull(first.deadline)
        assertFalse(first.isDone)
        assertEquals(listOf(Importance.LOW, Importance.NORMAL, Importance.HIGH), Importance.entries)
    }

    @Test
    fun copyPreservesIdAndDoesNotMutateOriginal() {
        val id = AssignmentId(UUID.fromString("abcde123-1234-4567-9876-123456789abc"))
        val original = Assignment(uid = id, text = "Читать", subject = "История", importance = Importance.LOW)
        val edited = original.copy(text = "Сделать конспект", isDone = true)

        assertEquals(id, edited.uid)
        assertEquals("Читать", original.text)
        assertFalse(original.isDone)
        assertTrue(edited.isDone)
    }

    @Test
    fun rejectsBlankRequiredFieldsAndNonEncodableDeadlines() {
        val original = assignment()

        assertThrows(IllegalArgumentException::class.java) { original.copy(text = "\t ") }
        assertThrows(IllegalArgumentException::class.java) { original.copy(subject = "\n") }
        assertThrows(IllegalArgumentException::class.java) { original.copy(deadline = Instant.MAX) }
        assertThrows(IllegalArgumentException::class.java) { original.copy(deadline = Instant.MIN) }
        assertThrows(IllegalArgumentException::class.java) { original.copy(deadline = Instant.ofEpochSecond(0, 1)) }
    }

    @Test
    fun uuidParserRequiresCanonicalShape() {
        val raw = "abcde123-1234-4567-9876-123456789abc"
        assertEquals(AssignmentId(UUID.fromString(raw)), AssignmentId.parse(raw.uppercase()))
        for (invalid in listOf("1-1-1-1-1", "$raw ", "{$raw}", raw.replace('a', 'g'))) {
            assertNull(invalid, AssignmentId.parse(invalid))
        }
    }

    @Test
    fun colorValidatesRgbAndConvertsToOpaqueArgb() {
        val color = AssignmentColor(0x0010AF)

        assertEquals("#0010AF", color.toHex())
        assertEquals(color, AssignmentColor.parse("#0010af"))
        assertEquals(0xFF0010AF.toInt(), color.toArgb())
        assertEquals(-1, AssignmentColor.WHITE.toArgb())
        assertNull(AssignmentColor.parse("#FF0010AF"))
        assertNull(AssignmentColor.parse("0010AF"))
        assertThrows(IllegalArgumentException::class.java) { AssignmentColor(-1) }
        assertThrows(IllegalArgumentException::class.java) { AssignmentColor(0x1000000) }
    }

    private fun assignment() = Assignment(text = "Читать", subject = "История", importance = Importance.NORMAL)
}
