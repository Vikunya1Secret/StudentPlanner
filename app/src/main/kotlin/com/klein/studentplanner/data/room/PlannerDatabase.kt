package com.klein.studentplanner.data.room

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [AssignmentEntity::class, CacheInitialization::class], version = 2, exportSchema = true)
internal abstract class PlannerDatabase : RoomDatabase() {
    abstract fun assignments(): AssignmentDao

    companion object {
        const val NAME = "student-planner.db"

        fun open(context: Context, name: String = NAME): PlannerDatabase =
            Room.databaseBuilder(context.applicationContext, PlannerDatabase::class.java, name)
                .addMigrations(MIGRATION_1_2)
                .build()
    }
}
