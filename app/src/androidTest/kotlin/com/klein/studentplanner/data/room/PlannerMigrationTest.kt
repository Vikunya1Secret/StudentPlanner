package com.klein.studentplanner.data.room

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.klein.studentplanner.model.Importance
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlannerMigrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @get:Rule
    val migrations = MigrationTestHelper(instrumentation, PlannerDatabase::class.java)

    @Test
    fun migrationFromExportedSchemaTransformsEveryPriorityAndPreservesFields() {
        val name = "room-migration-${UUID.randomUUID()}.db"
        val source = listOf(
            Row(UUID.randomUUID().toString(), "Математика", "Проверить интеграл", "LOW", 0x112233, null, false),
            Row(UUID.randomUUID().toString(), "Русский язык", "Разобрать причастия", "NORMAL", 0xFFFFFF, 1_956_527_999_999L, true),
            Row(UUID.randomUUID().toString(), "Физика", "Решить задачу о волнах", "HIGH", 0xAABBCC, 1_956_614_399_999L, false),
        )

        try {
            migrations.createDatabase(name, 1).use { db ->
                source.forEachIndexed { index, row ->
                    db.execSQL(
                        """INSERT INTO assignments
                           (uid, subject, text, importance, color_rgb, deadline_ms, is_done, sort_order)
                           VALUES (?, ?, ?, ?, ?, ?, ?, ?)""",
                        arrayOf(row.id, row.subject, row.text, row.importance, row.rgb, row.deadline, row.done, index),
                    )
                }
                db.execSQL("INSERT INTO cache_initialization (id, legacy_file_found) VALUES (1, 1)")
            }
            migrations.runMigrationsAndValidate(name, 2, true, MIGRATION_1_2).use { db ->
                assertEquals(2, db.version)
                db.query(
                    """SELECT uid, subject, text, importance, color_rgb, deadline_ms, is_done, sort_order,
                              typeof(importance) FROM assignments ORDER BY sort_order""",
                ).use { cursor ->
                    assertEquals(3, cursor.count)
                    source.forEachIndexed { index, row ->
                        assertTrue(cursor.moveToNext())
                        assertEquals(row.id, cursor.getString(0))
                        assertEquals(row.subject, cursor.getString(1))
                        assertEquals(row.text, cursor.getString(2))
                        val expected = when (row.importance) {
                            "LOW" -> 0
                            "NORMAL" -> 1
                            "HIGH" -> 2
                            else -> error("Unknown fixture")
                        }
                        assertEquals(expected, cursor.getInt(3))
                        assertEquals(row.rgb, cursor.getInt(4))
                        assertEquals(row.deadline, if (cursor.isNull(5)) null else cursor.getLong(5))
                        assertEquals(if (row.done) 1 else 0, cursor.getInt(6))
                        assertEquals(index, cursor.getInt(7))
                        assertEquals("integer", cursor.getString(8))
                    }
                }
            }
            val database = PlannerDatabase.open(instrumentation.targetContext, name)
            try {
                runBlocking {
                    val dao = database.assignments()
                    assertEquals(true, dao.initialization(INITIALIZATION_ID)?.legacyFileFound)
                    assertEquals(source.map { Importance.valueOf(it.importance) }, dao.loadAll().map { it.toAssignment().importance })
                }
            } finally {
                database.close()
            }
        } finally {
            instrumentation.targetContext.deleteDatabase(name)
        }
    }

    private data class Row(
        val id: String,
        val subject: String,
        val text: String,
        val importance: String,
        val rgb: Int,
        val deadline: Long?,
        val done: Boolean,
    )
}
