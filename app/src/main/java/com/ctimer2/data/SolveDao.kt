package com.ctimer2.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query

/** 每个列表的成绩条数（抽屉左栏一次拿全，不用把每个列表的成绩都查出来） */
data class SessionSolveCount(val sessionId: Long, val count: Int)

@Dao
interface SolveDao {
    @Insert
    suspend fun insert(record: SolveRecord): Long

    @Query("SELECT * FROM SolveRecord WHERE sessionId = :sessionId ORDER BY timestamp DESC")
    suspend fun getBySession(sessionId: Long): List<SolveRecord>

    @Query("SELECT * FROM SolveRecord ORDER BY timestamp ASC")
    suspend fun getAll(): List<SolveRecord>

    @Query("SELECT COUNT(*) FROM SolveRecord WHERE sessionId = :sessionId")
    suspend fun countBySession(sessionId: Long): Int

    @Query("SELECT COUNT(*) FROM SolveRecord")
    suspend fun totalCount(): Int

    @Query("SELECT sessionId, COUNT(*) AS count FROM SolveRecord GROUP BY sessionId")
    suspend fun countsBySession(): List<SessionSolveCount>

    @Query("DELETE FROM SolveRecord WHERE sessionId = :sessionId")
    suspend fun deleteBySession(sessionId: Long)

    @Query("DELETE FROM SolveRecord WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("UPDATE SolveRecord SET penalty = :penalty WHERE id = :id")
    suspend fun updatePenalty(id: Long, penalty: Int)
}
