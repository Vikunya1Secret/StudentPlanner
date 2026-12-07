package com.klein.studentplanner.data.room

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
internal interface AssignmentDao {
    @Query("SELECT * FROM assignments ORDER BY sort_order, uid")
    fun observeAll(): Flow<List<AssignmentEntity>>

    @Query("SELECT * FROM assignments ORDER BY sort_order, uid")
    suspend fun loadAll(): List<AssignmentEntity>

    @Query("SELECT * FROM assignments WHERE uid = :uid")
    suspend fun find(uid: String): AssignmentEntity?

    @Query("SELECT MIN(sort_order) FROM assignments")
    suspend fun firstPosition(): Long?

    @Upsert
    suspend fun upsert(assignment: AssignmentEntity)

    @Upsert
    suspend fun upsertAll(assignments: List<AssignmentEntity>)

    @Query("UPDATE assignments SET is_done = :done WHERE uid = :uid")
    suspend fun setDone(uid: String, done: Boolean): Int

    @Query("DELETE FROM assignments WHERE uid = :uid")
    suspend fun delete(uid: String)

    @Query("DELETE FROM assignments WHERE deadline_ms <= :now")
    suspend fun deleteExpired(now: Long)

    @Query("DELETE FROM assignments")
    suspend fun clear()

    @Query("SELECT * FROM cache_initialization WHERE id = :id")
    suspend fun initialization(id: Int): CacheInitialization?

    @Insert
    suspend fun markInitialized(state: CacheInitialization)
}
