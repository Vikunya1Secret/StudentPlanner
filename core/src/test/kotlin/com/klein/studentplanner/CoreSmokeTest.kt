package com.klein.studentplanner

import org.junit.Assert.assertEquals
import org.junit.Test

class CoreSmokeTest {
    @Test
    fun runsOnJava17() {
        assertEquals(17, Runtime.version().feature())
    }
}
