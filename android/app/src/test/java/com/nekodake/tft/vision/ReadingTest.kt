package com.nekodake.tft.vision

import org.junit.Assert.*
import org.junit.Test

class ReadingTest {
    private val names = Names(mapOf("a" to "奈德丽", "b" to "非主流", "c" to "经纪人", "d" to "8比特音乐"))
    private fun word(text: String) = Word(text, .5f, .5f, .92f)
    @Test fun labels() {
        assertEquals("a", names.resolve(word("奈德丽.. ."))?.value)
        assertEquals("c" to 2, names.trait(word("12 经纪人")))
        assertEquals("d" to 1, names.trait(word("8比特音乐")))
        assertEquals("b" to 1, names.trait(word("」非王流")))
        assertNull(names.trait(word("非王流").copy(confidence = .69f)))
        assertNull(names.resolve(word("奈德")))
    }
    @Test fun hiddenAndSoldAreDifferent() {
        assertEquals(0f, shopReading(null, false, false).confidence)
        assertEquals(0f, shopReading(null, true, true).confidence)
        assertTrue(shopReading(null, true, false).confidence > .85f)
    }
    @Test fun anvilRequiresThreeDistinctItemsOfSameKind() {
        val choices = listOf("DA_Artifact_a", "DA_Artifact_b", "DA_Artifact_c").map { Reading(it, .95f, "icon:item") }
        assertTrue(consistentAnvil(choices + listOf(null)))
        assertFalse(consistentAnvil(choices + choices.first()))
        assertFalse(consistentAnvil(choices + Reading("DA_Component_x", .95f, "icon:item")))
    }
    @Test fun partialChoiceNeverBecomesSelection() {
        val a = Reading("a", .94f, "ocr")
        assertTrue(completeChoices(listOf(a, null, a)).isEmpty())
        assertTrue(completeChoices(listOf(a, a, a)).isEmpty())
        assertEquals(listOf("a", "b", "c"), completeChoices(listOf(a, a.copy(value="b"), a.copy(value="c"))).map { it.value })
    }
}
