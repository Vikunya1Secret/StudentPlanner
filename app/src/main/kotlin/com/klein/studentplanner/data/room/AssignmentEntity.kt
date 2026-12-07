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
    val importance: String,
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

internal fun Assignment.toEntity(sortOrder: Long) = AssignmentEntity(
    uid.toString(), subject, text, importance.name, color.rgb, deadline?.toEpochMilli(), isDone, sortOrder,
)

internal fun AssignmentEntity.toAssignment(): Assignment = try {
    Assignment(
        uid = requireNotNull(AssignmentId.parse(uid)),
        text = text,
        subject = subject,
        importance = Importance.valueOf(importance),
        color = AssignmentColor(colorRgb),
        deadline = deadlineMillis?.let(Instant::ofEpochMilli),
        isDone = isDone,
    )
} catch (error: IllegalArgumentException) {
    throw IOException("Invalid cached assignment", error)
}
