package com.nekodake.tft.board

import com.nekodake.tft.BoardSlot
import com.nekodake.tft.CustomTeam
import com.nekodake.tft.data.Composition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BoardStorageTest {
    private val hero = BoardSlot("DA_Zoe19", listOf("bow", "bow"), "换位\n避开", stars = 3)
    private val cells = List(28) { if (it == 27) hero else null }

    @Test fun savesSparseBoardAndNotes() {
        val team = CustomTeam("custom:abc", "对角", listOf("DA_Zoe19"), board = cells,
            earlyBoard = cells.reversed(), notes = "升八\n找牌", pace = "速8", tempoNote = "4-2")
        val teams = listOf(team)
        assertEquals(teams, BoardStorage.decodeTeams(BoardStorage.encodeTeams(teams)))
        assertEquals(cells, BoardStorage.decodeBoard(BoardStorage.encodeBoard(cells)))
        val copy = team.duplicate()
        assertNotEquals(copy.id, team.id)
        assertEquals(cells, copy.board)
        assertEquals("对角", team.name)
        assertEquals(hero.itemIds, copy.toComposition().items["DA_Zoe19"])
    }

    @Test fun missingPlacementFallsBackWithoutMovingExistingHeroes() {
        val comp = Composition(id = "import", name = "顺序", champions = listOf("A", "B"),
            positioning = List(28) { if (it == 27) "B" else "" }, threeStar = listOf("B"))
        val board = boardCells(comp)
        assertEquals("B", board[27]?.unitId)
        assertEquals(3, board[27]?.stars)
        assertEquals("A", board[0]?.unitId)
    }

    @Test fun invalidDataDoesNotShiftCellsOrCrash() {
        assertTrue(BoardStorage.decodeTeams("{broken").isEmpty())
        assertEquals(List<BoardSlot?>(28) { null }, BoardStorage.decodeBoard(null))
        val old = BoardStorage.decodeBoard("A\u001f\u0000\u001fB")
        assertEquals(listOf("A", null, "B"), old.take(3).map { it?.unitId })
    }
}
