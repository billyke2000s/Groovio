package com.groovio.desktop

import kotlin.test.*

class QueueTraversalTest {
    @Test fun traversesFixedOrder() {
        val order = listOf(3, 0, 2, 1)
        assertEquals(0, QueueTraversal.next(order, 3, 1, false))
        assertEquals(3, QueueTraversal.next(order, 0, -1, false))
        assertNull(QueueTraversal.next(order, 1, 1, false))
        assertEquals(3, QueueTraversal.next(order, 1, 1, true))
        assertEquals(1, QueueTraversal.next(order, 3, -1, true))
    }
    @Test fun shuffleContainsAllTracksOnce() {
        val order = QueueTraversal.shuffle(100, 9)
        assertEquals(9, order.first())
        assertEquals((0 until 100).toSet(), order.toSet())
        assertEquals(100, order.size)
    }
}
