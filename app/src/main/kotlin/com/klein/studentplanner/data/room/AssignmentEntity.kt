package com.klein.studentplanner.data.room

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.klein.studentplanner.model.Assignment
import com.klein.studentplanner.model.AssignmentColor
import com.klein.studentplanner.model.AssignmentId
import com.klein.studentplanner.model.Importance
import java.io.IOException
import java.time.Instant

@Entity(tableName = "assignments")
internal data class AssignmentEntity(
    @PrimaryKey val uid: String,
    val subject: String,
    val text: String,
    val importance: Int,
    @ColumnInfo(name = "color_rgb") val colorRgb: Int,
    @ColumnInfo(name = "deadline_ms") val deadlineMillis: Long?,
    @ColumnInfo(name = "is_done") val isDone: Boolean,
    @ColumnInfo(name = "sort_order") val sortOrder: Long,
)

@Entity(tableName = "cache_initialization")
internal data class CacheInitialization(
    @PrimaryKey val id: Int,
    @ColumnInfo(name = "legacy_file_found") val legacyFileFound: Boolean,
)

internal const val INITIALIZATION_ID = 1

private fun Importance.toDatabaseCode(): Int = when (this) {
    Importance.LOW -> 0
    Importance.NORMAL -> 1
    Importance.HIGH -> 2
}

private fun importanceFromCode(code: Int): Importance = when (code) {
    0 -> Importance.LOW
    1 -> Importance.NORMAL
    2 -> Importance.HIGH
    else -> throw IOException("Unknown assignment importance")
}

internal fun Assignment.toEntity(sortOrder: Long) = AssignmentEntity(
    uid.toString(), subject, text, importance.toDatabaseCode(), color.rgb, deadline?.toEpochMilli(), isDone, sortOrder,
)

internal fun AssignmentEntity.toAssignment(): Assignment = try {
    Assignment(
        uid = requireNotNull(AssignmentId.parse(uid)),
        text = text,
        subject = subject,
        importance = importanceFromCode(importance),
        color = AssignmentColor(colorRgb),
        deadline = deadlineMillis?.let(Instant::ofEpochMilli),
        isDone = isDone,
    )
} catch (error: IllegalArgumentException) {
    throw IOException("Invalid cached assignment", error)
}
