package com.pocketllm.app

import com.pocketllm.app.nav.Destination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun arithmetic_isCorrect() {
        assertEquals(4, 2 + 2)
    }

    @Test
    fun navigation_hasFiveDestinations() {
        assertEquals(5, Destination.All.size)
    }

    @Test
    fun navigation_routesAreUnique() {
        val routes = Destination.All.map { it.route }
        assertEquals(routes.size, routes.toSet().size)
    }

    @Test
    fun navigation_startsOnChat() {
        assertEquals("chat", Destination.Start.route)
    }

    @Test
    fun navigation_routesAreNonEmpty() {
        assertTrue(Destination.All.all { it.route.isNotBlank() })
    }
}
