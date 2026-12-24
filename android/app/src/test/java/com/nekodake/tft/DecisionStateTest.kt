package com.nekodake.tft

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DecisionStateTest {
    @Test fun refreshSpendsGoldAndReplacesShop() {
        val result = DecisionState().refresh(listOf("敖兴"))
        assertEquals(36, result.gold)
        assertEquals(listOf("敖兴"), result.shop)
    }

    @Test fun lockedShopDoesNotRefresh() {
        val state = DecisionState().toggleLock()
        assertTrue(state.locked)
        assertEquals(DecisionState().copy(locked = true), state.refresh(listOf("敖兴")))
    }

    @Test fun levelUpSpendsFourGold() {
        val result = DecisionState().levelUp()
        assertEquals(34, result.gold)
        assertEquals(8, result.level)
        assertEquals(0, result.experience)
    }
}
