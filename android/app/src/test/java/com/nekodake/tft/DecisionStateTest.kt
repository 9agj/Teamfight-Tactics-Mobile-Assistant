package com.nekodake.tft

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class DecisionStateTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    @Test fun coldStartAndRecovery() {
        val store = MatchStore(context)
        assertEquals(MatchSnapshot(), store.snapshot.value)
        val slot = BoardSlot("unit", listOf("item"), "note", 2)
        store.setBoard(listOf(null, slot))
        store.setShop(listOf("unit", null, "unit"))
        store.setOwnedParts(listOf("part", "part"))
        store.setCustomTeams(listOf(CustomTeam("custom:1", "队", listOf("unit"), store.snapshot.value.board)))
        store.setRecommendedPool(setOf("custom:1"))
        store.setLockedTeam("custom:1")
        val restored = MatchStore(context)
        val current = restored.snapshot.value
        assertEquals(28, current.board.size)
        assertEquals(slot, current.board[1])
        assertEquals(listOf("unit", null, "unit", null, null), current.shop)
        assertEquals(listOf("part", "part"), current.ownedParts)
        assertEquals(slot, current.customTeams.single().board[1])
        restored.resetMatch()
        assertEquals(current.customTeams, restored.snapshot.value.customTeams)
        assertEquals(current.recommendedPool, restored.snapshot.value.recommendedPool)
        assertNull(restored.snapshot.value.lockedTeamId)
        assertTrue(restored.snapshot.value.ownedParts.isEmpty())
    }

    @Test fun timelineRecordsChoicesAndObservedResourcesWithoutInferringSelection() {
        val store = MatchStore(context)
        store.edit { it.copy(
            phase = "2-1", choices = listOf("aug-a", "aug-b", "aug-c"), augments = emptyList(),
            traits = mapOf("羁绊" to 2), emblems = mapOf("纹章" to 1),
            board = listOf(BoardSlot("unit", listOf("item"))) + List(27) { null },
            ownedItems = listOf("item"), ownedParts = listOf("part"),
        ) }
        val event = store.snapshot.value.events.last()
        assertEquals(listOf("aug-a", "aug-b", "aug-c"), event.choices)
        assertTrue(event.augments.isEmpty())
        assertEquals(listOf("2羁绊", "1纹章"), event.traits)
        assertEquals(listOf("item"), event.equipped)
        assertEquals(listOf("part"), event.parts)
    }

    @Test fun correctionWinsUntilReleased() {
        val store = MatchStore(context)
        val old = store.snapshot.value.revision
        store.setGold(7)
        store.observe(old, MatchObservation(gold = 50, level = 7))
        assertEquals(1, store.snapshot.value.level)
        store.observe(store.snapshot.value.revision, MatchObservation(gold = 50, level = 7))
        assertEquals(7, store.snapshot.value.gold)
        assertEquals(7, store.snapshot.value.level)
        store.resumeRecognition()
        store.observe(store.snapshot.value.revision, MatchObservation(gold = 50))
        assertEquals(50, store.snapshot.value.gold)
    }
}
