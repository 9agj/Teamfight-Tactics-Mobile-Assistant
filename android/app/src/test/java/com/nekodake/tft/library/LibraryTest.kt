package com.nekodake.tft.library

import com.nekodake.tft.data.AcademyRating
import com.nekodake.tft.data.Catalog
import com.nekodake.tft.data.Champion
import com.nekodake.tft.data.Composition
import com.nekodake.tft.data.MetaStats
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryTest {
    private val base = Composition("m", "星界", champions = listOf("zoe"),
        meta = MetaStats(avgPlace = 4.1, top4Rate = .65, winRate = .15, count = 5000))
    private val guides = (1..17).map { base.copy(id = "g$it", name = "专家$it", meta = null) }
    private val catalog = Catalog("1", 19, "19", "", champions = listOf(Champion("zoe", "佐伊", "Zoe")),
        comps = guides + listOf(base,
            base.copy(id = "b", meta = MetaStats(4.3, null, .55, 2000, .3)),
            base.copy(id = "small", meta = base.meta?.copy(count = 999))),
        academy = guides.map { AcademyRating(it.id, tier = if (it.id == "g17") "C" else "A") })
    private val index = LibraryIndex(catalog)

    @Test fun ranksAndQualification() {
        assertEquals(listOf("b", "m"), index.search().map { it.comp.id })
        assertEquals("m", index.search(goal = Goal.TOP4).first().comp.id)
        assertEquals("m", index.search(goal = Goal.BALANCED).first().comp.id)
        assertEquals(3, index.search(all = true).size)
    }

    @Test fun bilingualSearchBeforeLimit() {
        assertEquals(15, index.search(Source.ACADEMY).size)
        assertEquals(17, index.search(Source.ACADEMY, all = true).size)
        assertEquals("g17", index.search(Source.ACADEMY, query = "专家17 ZOE").single().comp.id)
        assertEquals(2, index.search(query = "星界 佐伊").size)
        assertEquals(0, index.search(query = "星界 其他").size)
    }

    @Test fun poolDoesNotLeakAcrossSources() {
        assertEquals("m", index.search(pool = setOf("m", "g1")).single().comp.id)
        assertEquals(0, index.search(pool = emptySet()).size)
    }
}
