package com.evo.evorez.browser

/**
 * Pure neighbour-index resolver for closing browser tabs.
 */
object TabCloseHelper {
    fun resolveNeighbourIndex(
        remainingSize: Int,
        closedIndex: Int,
        wasActive: Boolean,
        parentIndex: Int,
        keptActiveIndex: Int,
        fallbackActiveIndex: Int
    ): Int {
        if (remainingSize <= 0) return -1
        return if (wasActive) {
            if (parentIndex in 0 until remainingSize) {
                parentIndex
            } else {
                closedIndex.coerceIn(0, remainingSize - 1)
            }
        } else {
            if (keptActiveIndex in 0 until remainingSize) {
                keptActiveIndex
            } else {
                fallbackActiveIndex.coerceIn(0, remainingSize - 1)
            }
        }
    }
}
