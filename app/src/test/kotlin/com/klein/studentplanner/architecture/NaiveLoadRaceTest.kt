package com.klein.studentplanner.architecture

import org.junit.Assert.assertEquals
import org.junit.Test

class NaiveLoadRaceTest {
    @Test
    fun lateAOverwritesCurrentBWithoutARequestCheck() {
        val pending = mutableMapOf<Long, (List<String>) -> Unit>()
        var displayed = emptyList<String>()
        val onResult: (List<String>) -> Unit = { displayed = it }
        pending[1L] = onResult
        pending[2L] = onResult

        pending.remove(2L)?.invoke(listOf("current B"))
        assertEquals(listOf("current B"), displayed)
        println("B(2) -> $displayed")
        pending.remove(1L)?.invoke(listOf("stale A"))
        assertEquals(listOf("stale A"), displayed)
        println("A(1) -> $displayed (naive overwrite reproduced)")
    }
}
