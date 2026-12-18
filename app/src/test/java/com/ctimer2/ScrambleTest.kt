package com.ctimer2

import com.ctimer2.util.Scramble
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrambleTest {

    private fun axis(face: Char): Int = when (face) {
        'R', 'L' -> 0
        'U', 'D' -> 1
        else -> 2 // F, B
    }

    @Test
    fun generate_respects_random_move_constraints() {
        val legal = Regex("^[RLUDFB][2']?$")
        repeat(300) {
            val s = Scramble.generate()
            val moves = s.split(" ")
            assertEquals("默认应为 21 步", 21, moves.size)
            moves.forEach { assertTrue("非法步: $it", legal.matches(it)) }
            var prevFace = ' '
            var prevAxis = -1
            var prevPrevAxis = -1
            moves.forEach { m ->
                val face = m[0]
                val ax = axis(face)
                assertTrue("同一面相邻: $s", face != prevFace)
                assertTrue("连续三步同轴: $s", !(ax == prevAxis && ax == prevPrevAxis))
                prevFace = face
                prevPrevAxis = prevAxis
                prevAxis = ax
            }
        }
    }

    @Test
    fun toChinese_basic() {
        assertEquals("上 回 顺顺 左逆 提", Scramble.toChinese("R U' F2 L' B"))
    }
}
