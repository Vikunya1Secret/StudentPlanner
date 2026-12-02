package com.klein.studentplanner.ui

import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentId
import com.klein.studentplanner.model.Importance
import com.klein.studentplanner.presentation.AssignmentDraft
import com.klein.studentplanner.presentation.PickerColor
import org.junit.Assert.*
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class EditorStateTest {
    @Test
    fun authoredRgbColorsRoundTripThroughHsv() {
        val colors = listOf(0x000000, 0xFFFFFF, 0x808080, 0xFF0000, 0x00FF00, 0x0000FF, 0x164B42, 0x023F5E, 0xFE0100)
        colors.forEach { assertEquals(it, PickerColor.fromRgb(it).toRgb()) }
    }

    @Test
    fun paletteCoordinatesClampAndMatchGradientStops() {
        val vivid = PickerColor(42f, .4f, 1f)
        assertEquals(0xFFFFFF, vivid.at(.5f, -1f).toRgb())
        assertEquals(0xFF0000, vivid.at(-1f, 2f).toRgb())
        assertEquals(0x00FFFF, vivid.at(.5f, 1f).toRgb())
        assertEquals(0xFFFF00, vivid.at(1f / 6f, 1f).toRgb())
        val redRight = vivid.at(2f, 1f)
        assertEquals(360f, redRight.hue, 0f)
        assertEquals(0xFF0000, redRight.toRgb())
    }

    @Test
    fun blackRetainsCoordinatesAndCanRestoreItsSaturatedHue() {
        val vivid = PickerColor(300f, 1f, .5f)
        val black = vivid.copy(brightness = 0f)
        assertEquals(0, black.toRgb())
        assertEquals(300f, black.hue, 0f)
        assertEquals(1f, black.saturation, 0f)
        assertEquals(0x800080, black.copy(brightness = .5f).toRgb())
    }

    @Test
    fun chosenDateEndsAtLastMillisecondOfLocalDayAcrossDst() {
        val zone = ZoneId.of("Europe/Berlin")
        val date = LocalDate.of(2026, 3, 29)
        val deadline = datePickerDeadline(datePickerMillis(date), zone)
        assertEquals(date, deadline.atZone(zone).toLocalDate())
        assertEquals(LocalTime.of(23, 59, 59, 999_000_000), deadline.atZone(zone).toLocalTime())
        assertEquals(Duration.ofHours(23), Duration.between(date.atStartOfDay(zone).toInstant(), deadline.plusMillis(1)))
        val westernZone = ZoneId.of("America/Los_Angeles")
        assertEquals(date, datePickerDeadline(datePickerMillis(date), westernZone).atZone(westernZone).toLocalDate())
    }

    @Test
    fun draftAcceptsEmptyFieldsAndPreservesIdWhenValid() {
        val assignment = Assignment(text = "Проверить", subject = "Физика", importance = Importance.HIGH)
        val draft = AssignmentDraft.from(assignment)
        assertEquals(assignment, draft.toAssignmentOrNull(AssignmentId::generate))
        assertNull(draft.copy(description = " ").toAssignmentOrNull(AssignmentId::generate))
        assertNull(draft.copy(subject = "").toAssignmentOrNull(AssignmentId::generate))
        assertEquals(assignment.uid, draft.copy(isDone = true).toAssignmentOrNull(AssignmentId::generate)?.uid)
    }
}
