package com.nekodake.tft.board

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BoardTest {
    private val ids = listOf("DA_Elise19", "DA_Gnar19", "DA_Taric19")
    private val planner = TeamPlanner(ids.zip(listOf("3FD", "402", "430")).toMap())
    private val expected = "023fd402430" + "000".repeat(7) + "TFTSet19"

    @Test fun roundTrip() {
        assertEquals(expected, planner.encode(ids))
        assertEquals(ids, planner.decode(requireNotNull(planner.encode(ids))))
        assertEquals(expected, planner.encode(listOf("unknown", ids.first()) + ids))
        assertNull(planner.encode(listOf("unknown")))
    }

    @Test fun tenDistinctSlots() {
        val codes = (1..11).associate { "id$it" to it.toString(16).padStart(3, '0') }
        val codec = TeamPlanner(codes)
        val code = requireNotNull(codec.encode(codes.keys))
        assertEquals("0200100200300400500600700800900aTFTSet19", code)
        assertEquals(codes.keys.take(10), codec.decode(code))
    }

    @Test fun invalidCodeNeverImportsPartialBoard() {
        for (bad in listOf("", expected.drop(1), expected.replace("19", "18"),
            expected.replace("402", "fff"), expected.replace("402", "-12"),
            "02" + "000".repeat(10) + "TFTSet19")) assertNull(planner.decode(bad))
    }

    @Test fun offsetRowsAndOutsideDrops() {
        for (i in 0..27) {
            val x = i % 7 + if (i / 7 % 2 == 0) .5f else 1f
            val y = .5f + i / 7 * .75f
            assertEquals(i, HexGrid.hit(x, y))
        }
        assertNull(HexGrid.hit(.01f, .01f))
        assertNull(HexGrid.hit(7.6f, 2f))
        assertNull(HexGrid.hit(2f, -.1f))
    }

    @Test fun swapAndMovePreserveOtherSlots() {
        val cells = List(28) { ids.getOrNull(it) }
        val swapped = swapCells(cells, 0, 2)
        assertEquals(ids.reversed(), swapped.take(3))
        val moved = swapCells(swapped, 0, 27)
        assertNull(moved[0])
        assertEquals(ids.last(), moved.last())
        assertEquals(ids, cells.take(3))
        assertEquals(moved, swapCells(moved, 27, -1))
    }
}
