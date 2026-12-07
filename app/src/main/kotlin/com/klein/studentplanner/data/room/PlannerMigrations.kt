package com.klein.studentplanner.data.room

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

internal val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE assignments_new (
                uid TEXT NOT NULL PRIMARY KEY,
                subject TEXT NOT NULL,
                text TEXT NOT NULL,
                importance INTEGER NOT NULL,
                color_rgb INTEGER NOT NULL,
                deadline_ms INTEGER,
                is_done INTEGER NOT NULL,
                sort_order INTEGER NOT NULL
            )
            """.trimIndent(),
        )
        db.execSQL(
            """
            INSERT INTO assignments_new
                (uid, subject, text, importance, color_rgb, deadline_ms, is_done, sort_order)
            SELECT uid, subject, text,
                CASE importance WHEN 'LOW' THEN 0 WHEN 'NORMAL' THEN 1 WHEN 'HIGH' THEN 2 END,
                color_rgb, deadline_ms, is_done, sort_order
            FROM assignments
            """.trimIndent(),
        )
        db.execSQL("DROP TABLE assignments")
        db.execSQL("ALTER TABLE assignments_new RENAME TO assignments")
    }
}
