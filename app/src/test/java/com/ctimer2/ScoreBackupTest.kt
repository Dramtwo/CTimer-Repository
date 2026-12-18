package com.ctimer2

import com.ctimer2.data.SessionEntity
import com.ctimer2.data.SolveRecord
import com.ctimer2.util.ScoreBackup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScoreBackupTest {

    @Test
    fun buildJson_then_parse_roundtrip() {
        val sessions = listOf(
            SessionEntity(id = 1, name = "默认列表", createdAt = 1000, sortOrder = 0),
            SessionEntity(id = 2, name = "二阶", createdAt = 2000, sortOrder = 1)
        )
        val solves = listOf(
            SolveRecord(id = 10, sessionId = 1, timeMs = 12_340, timestamp = 5_000),
            SolveRecord(id = 11, sessionId = 2, timeMs = 4_560, timestamp = 6_000)
        )
        val parsed = ScoreBackup.parse(ScoreBackup.buildJson(sessions, solves))
        assertEquals(2, parsed!!.sessions.size)
        assertEquals("二阶", parsed.sessions[1].name)
        assertEquals(1, parsed.sessions[1].sortOrder)
        assertEquals(2, parsed.solves.size)
        assertEquals(12_340, parsed.solves[0].timeMs)
        assertEquals(2L, parsed.solves[1].sessionId)
    }

    @Test
    fun malformed_or_empty_returns_null() {
        assertNull(ScoreBackup.parse("not json"))
        assertNull(ScoreBackup.parse("{}"))
        assertNull(ScoreBackup.parse("{\"sessions\":[],\"solves\":[]}"))
    }
}
