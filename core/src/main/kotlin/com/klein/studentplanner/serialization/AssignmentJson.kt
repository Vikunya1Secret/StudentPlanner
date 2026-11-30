package com.klein.studentplanner.serialization

import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentColor
import com.klein.studentplanner.model.AssignmentId
import com.klein.studentplanner.model.Importance
import org.json.JSONObject
import java.time.Instant

private const val UID = "uid"
private const val TEXT = "text"
private const val SUBJECT = "subject"
private const val IMPORTANCE = "importance"
private const val COLOR = "color"
private const val DEADLINE = "deadline"
private const val IS_DONE = "isDone"

val Assignment.json: JSONObject
    get() = JSONObject().apply {
        put(UID, uid.toString())
        put(TEXT, text)
        put(SUBJECT, subject)
        put(IS_DONE, isDone)
        if (importance != Importance.NORMAL) put(IMPORTANCE, importance.name)
        if (color != AssignmentColor.WHITE) put(COLOR, color.toHex())
        deadline?.let { put(DEADLINE, it.toEpochMilli()) }
    }

fun Assignment.Companion.parse(json: JSONObject): Assignment? = parseAssignment { key ->
    json.opt(key).takeUnless { it === JSONObject.NULL }
}

internal fun parseAssignment(read: (String) -> Any?): Assignment? {
    val uid = (read(UID) as? String)?.let(AssignmentId::parse) ?: return null
    val text = (read(TEXT) as? String)?.takeIf(String::isNotBlank) ?: return null
    val subject = (read(SUBJECT) as? String)?.takeIf(String::isNotBlank) ?: return null
    val importance = when (val value = read(IMPORTANCE)) {
        null -> Importance.NORMAL
        is String -> Importance.entries.find { it.name == value } ?: return null
        else -> return null
    }
    val color = when (val value = read(COLOR)) {
        null -> AssignmentColor.WHITE
        is String -> AssignmentColor.parse(value) ?: return null
        else -> return null
    }
    val deadline = when (val value = read(DEADLINE)) {
        null -> null
        is Int -> Instant.ofEpochMilli(value.toLong())
        is Long -> Instant.ofEpochMilli(value)
        else -> return null
    }
    val isDone = when (val value = read(IS_DONE)) {
        null -> false
        is Boolean -> value
        else -> return null
    }
    return Assignment(uid, text, subject, importance, color, deadline, isDone)
}
