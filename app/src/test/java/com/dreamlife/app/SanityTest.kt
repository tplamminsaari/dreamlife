package com.dreamlife.app

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SanityTest {
    @Test
    fun `app package is correct`() {
        assertEquals("com.dreamlife.app", this::class.java.`package`?.name)
    }
}
