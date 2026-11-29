package com.evo.evorez

import com.evo.evorez.browser.TabCloseHelper
import org.junit.Assert.assertEquals
import org.junit.Test

class TabCloseHelperTest {
    @Test
    fun closingLastTabReturnsMinusOne() {
        val next = TabCloseHelper.resolveNeighbourIndex(
            remainingSize = 0,
            closedIndex = 0,
            wasActive = true,
            parentIndex = -1,
            keptActiveIndex = -1,
            fallbackActiveIndex = 0
        )
        assertEquals(-1, next)
    }

    @Test
    fun closingActiveTabWithValidParentSelectsParent() {
        val next = TabCloseHelper.resolveNeighbourIndex(
            remainingSize = 3,
            closedIndex = 2,
            wasActive = true,
            parentIndex = 0,
            keptActiveIndex = -1,
            fallbackActiveIndex = 2
        )
        assertEquals(0, next)
    }

    @Test
    fun closingActiveTailTabClampsToNewLastIndex() {
        val next = TabCloseHelper.resolveNeighbourIndex(
            remainingSize = 2,
            closedIndex = 2,
            wasActive = true,
            parentIndex = -1,
            keptActiveIndex = -1,
            fallbackActiveIndex = 2
        )
        assertEquals(1, next)
    }

    @Test
    fun closingActiveMiddleTabSelectsRightNeighbourAtSameIndex() {
        val next = TabCloseHelper.resolveNeighbourIndex(
            remainingSize = 3,
            closedIndex = 1,
            wasActive = true,
            parentIndex = -1,
            keptActiveIndex = -1,
            fallbackActiveIndex = 1
        )
        assertEquals(1, next)
    }

    @Test
    fun closingInactiveTabBeforeActivePreservesActiveTab() {
        val next = TabCloseHelper.resolveNeighbourIndex(
            remainingSize = 3,
            closedIndex = 0,
            wasActive = false,
            parentIndex = -1,
            keptActiveIndex = 1,
            fallbackActiveIndex = 2
        )
        assertEquals(1, next)
    }

    @Test
    fun closingInactiveTabAfterActivePreservesActiveTab() {
        val next = TabCloseHelper.resolveNeighbourIndex(
            remainingSize = 2,
            closedIndex = 2,
            wasActive = false,
            parentIndex = -1,
            keptActiveIndex = 0,
            fallbackActiveIndex = 0
        )
        assertEquals(0, next)
    }
}
