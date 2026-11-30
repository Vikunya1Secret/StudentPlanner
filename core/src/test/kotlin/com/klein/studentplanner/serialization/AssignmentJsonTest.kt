package com.klein.studentplanner.serialization

import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentColor
import com.klein.studentplanner.model.Importance
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.math.BigInteger
import java.time.Instant

class AssignmentJsonTest {
    private val original = Assignment(text = "Цитата \"Привет\"\n📚", subject = "Литература", importance = Importance.NORMAL)

    @Test
    fun writerOmitsDefaultsAndKeepsRequiredScalars() {
        val json = original.json

        assertEquals(setOf("uid", "text", "subject", "isDone"), json.keySet())
        assertEquals(original.uid.toString(), json.get("uid"))
        assertEquals(false, json.get("isDone"))
        assertEquals(original, Assignment.parse(json))
    }

    @Test
    fun roundTripsAllPrioritiesAndDeadlineRangesThroughObjectAndString() {
        val deadlines = listOf(null, 0L, -1L, Int.MAX_VALUE.toLong() + 1, Long.MIN_VALUE, Long.MAX_VALUE)
        for (importance in Importance.entries) {
            for (millis in deadlines) {
                val assignment = original.copy(
                    importance = importance,
                    color = AssignmentColor(0x0000A5),
                    deadline = millis?.let(Instant::ofEpochMilli),
                    isDone = true,
                )
                val json = assignment.json
                assertEquals("#0000A5", json.get("color"))
                assertEquals(millis, json.opt("deadline"))
                assertEquals(assignment, Assignment.parse(json))
                assertEquals(assignment, Assignment.parse(JSONObject(json.toString())))
            }
        }
    }

    @Test
    fun missingOrNullOptionalFieldsUseDefaultsAndUnknownFieldsAreIgnored() {
        val json = original.json
        json.remove("isDone")
        json.put("futureField", JSONObject())
        assertEquals(original, Assignment.parse(json))

        for (key in listOf("importance", "color", "deadline", "isDone")) {
            json.put(key, JSONObject.NULL)
        }
        assertEquals(original, Assignment.parse(json))
        assertEquals(original, Assignment.parse(JSONObject(json.toString())))
    }

    @Test
    fun missingOrNullRequiredFieldsInvalidateRecord() {
        for (key in listOf("uid", "text", "subject")) {
            val json = original.json
            json.remove(key)
            assertNull("Missing $key", Assignment.parse(json))
            json.put(key, JSONObject.NULL)
            assertNull("Null $key", Assignment.parse(json))
        }
    }

    @Test
    fun rejectsMalformedValuesWithoutCoercionOrNewIds() {
        val invalidValues = mapOf(
            "uid" to listOf(1, "1-1-1-1-1", "garbage"),
            "text" to listOf(1, true, JSONObject(), " \n"),
            "subject" to listOf(JSONArray(), 3, ""),
            "importance" to listOf("normal", "URGENT", 2),
            "color" to listOf("#00112233", "#00GG11", 12, JSONObject()),
            "deadline" to listOf("123", true, 1.0, 0.1, BigInteger.valueOf(Long.MAX_VALUE).add(BigInteger.ONE)),
            "isDone" to listOf("true", 1, JSONArray()),
        )
        for ((key, values) in invalidValues) {
            for (value in values) {
                assertNull("$key = $value", Assignment.parse(original.json.put(key, value)))
            }
        }
        val prefix = original.json.toString().dropLast(1)
        for (value in listOf("-9223372036854775809", "9223372036854775808", "1.0", "1e3")) {
            assertNull(value, Assignment.parse(JSONObject("$prefix,\"deadline\":$value}")))
        }
    }
}
