package com.groovio.desktop

internal object QueueTraversal {
    fun shuffle(size: Int, current: Int): List<Int> =
        (0 until size).filterNot { it == current }.shuffled().let { if (current in 0 until size) listOf(current) + it else it }
    fun next(order: List<Int>, current: Int, delta: Int, wrap: Boolean): Int? {
        if (order.isEmpty()) return null
        val position = order.indexOf(current)
        val target = position + delta
        return if (wrap) order[Math.floorMod(target, order.size)] else order.getOrNull(target)
    }
}
