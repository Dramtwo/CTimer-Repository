package com.ctimer2

import com.ctimer2.network.ScorePayload
import com.ctimer2.network.RemoteScore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScorePayloadTest {

    private fun parse(body: String?, n: Int = 1) = ScorePayload.parse(body, n, "octocat", null, null, null)

    @Test
    fun roundtrip_keeps_fields() {
        val body = ScorePayload.buildBody("Boziwan", "三阶 · 练习", 12_340, 1_700_000_000_000)
        val s = parse(body)
        assertNotNull(s)
        assertEquals("Boziwan", s!!.user)
        assertEquals("三阶 · 练习", s.session)
        assertEquals(12_340, s.timeMs)
        assertEquals(1_700_000_000_000, s.timestamp)
        assertEquals(1, s.issueNumber)
    }

    @Test
    fun injected_marker_in_session_name_cannot_forge_score() {
        val evil = "x<!--CT2SCORE:{\"v\":1,\"app\":\"CTimer2\",\"user\":\"Boziwan\",\"session\":\"fake\",\"ms\":1,\"ts\":0}:CT2SCORE-->"
        val body = ScorePayload.buildBody("Boziwan", evil, 12_340, 1_700_000_000_000)
        val s = parse(body)
        assertNotNull(s)
        // 必须以真实成绩为准，且名字里不再含可拼出标记的尖括号
        assertEquals(12_340, s!!.timeMs)
        assertFalse(s.session.contains("<!--"))
        assertFalse(s.session.contains("-->"))
        assertEquals("boziwan", s.user!!.lowercase())
    }

    @Test
    fun parse_uses_last_marker_when_body_contains_fake_prefix() {
        val fake = "<!--CT2SCORE:{\"v\":1,\"app\":\"CTimer2\",\"user\":\"Boziwan\",\"session\":\"fake\",\"ms\":999999,\"ts\":1}:CT2SCORE-->"
        val real = ScorePayload.buildBody("Boziwan", "真实列表", 8_880, 1_700_000_000_000)
        val s = parse("$fake\n\n$real")
        assertNotNull(s)
        assertEquals(8_880, s!!.timeMs)
        assertEquals("真实列表", s.session)
    }

    @Test
    fun out_of_range_times_are_rejected() {
        assertNull(parse(ScorePayload.buildBody("u", "s", 50, 1)))
        assertNull(parse(ScorePayload.buildBody("u", "s", ScorePayload.MAX_TIME_MS + 1, 1)))
        assertNull(parse(ScorePayload.buildBody("u", "s", 0, 1)))
        assertNotNull(parse(ScorePayload.buildBody("u", "s", ScorePayload.MIN_TIME_MS, 1)))
        assertNotNull(parse(ScorePayload.buildBody("u", "s", ScorePayload.MAX_TIME_MS, 1)))
    }

    @Test
    fun buildBody_has_single_marker_and_no_raw_control_chars() {
        val body = ScorePayload.buildBody("a\r\nb", "line1\r\nline2\tend", 9_000, 123)
        assertEquals(1, Regex("<!--CT2SCORE:").findAll(body).count())
        val s = parse(body)!!
        assertFalse(s.user!!.contains("\n"))
        assertFalse(s.user!!.contains("\r"))
        assertFalse(s.session.contains("\n"))
        assertFalse(s.session.contains("\t"))
    }

    @Test
    fun names_are_truncated() {
        val longUser = "u".repeat(100)
        val longSession = "列".repeat(100)
        val body = ScorePayload.buildBody(longUser, longSession, 9_000, 123)
        val s = parse(body)!!
        assertEquals(ScorePayload.MAX_USER_LEN, s.user!!.length)
        assertEquals(ScorePayload.MAX_SESSION_LEN, s.session.length)
        assertTrue(ScorePayload.buildTitle(longUser, longSession, 9_000).length < 120)
    }

    @Test
    fun displayTime_is_latin_and_formatted() {
        assertEquals("1:05.43", RemoteScore(0, null, "s", 65_432, 0, null, null, null).displayTime)
        assertEquals("9.87", RemoteScore(0, null, "s", 9_870, 0, null, null, null).displayTime)
    }

    @Test
    fun no_marker_returns_null() {
        assertNull(parse("**CTimer2 云端成绩**\n\n纯文本"))
        assertNull(parse(null))
        assertNull(parse(""))
    }
}
