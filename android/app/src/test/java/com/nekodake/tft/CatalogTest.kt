package com.nekodake.tft

import com.nekodake.tft.data.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine

class CatalogTest {
    private fun <T> runSuspend(block: suspend () -> T): T {
        var result: Result<T>? = null
        block.startCoroutine(object : Continuation<T> {
            override val context = EmptyCoroutineContext
            override fun resumeWith(value: Result<T>) { result = value }
        })
        return result!!.getOrThrow()
    }

    private fun catalog(version: String, source: CatalogSource) = Catalog(
        version = version, season = 19, patch = "19.2", fetchedAt = version,
        champions = listOf(Champion("ahri", "阿狸")),
        items = listOf(Item("sword", "暴风大剑")), source = source,
    )

    @Test fun partialFailureRetainsPreviousSnapshot() {
        val store = InMemoryCatalogSnapshotStore(CatalogSnapshot(catalog("old", CatalogSource.OFFLINE), 1))
        val repository = CatalogRepository(
            metaTft = CatalogSourceClient { catalog("new", CatalogSource.METATFT) },
            academy = CatalogSourceClient { error("academy unavailable") },
            snapshots = store,
        )
        val result = runSuspend { repository.refresh() }
        assertTrue(result.isFailure)
        assertEquals("old", runSuspend { repository.current() }!!.version)
        assertEquals("old", (result.exceptionOrNull() as CatalogRefreshException).previous!!.version)
    }

    @Test fun successfulRefreshMergesBothSources() {
        val repository = CatalogRepository(
            metaTft = CatalogSourceClient { catalog("16.24.1", CatalogSource.METATFT) },
            academy = CatalogSourceClient { catalog("16.24.2", CatalogSource.ACADEMY).copy(academy = listOf(AcademyRating("c1", 2.1))) },
            snapshots = InMemoryCatalogSnapshotStore(),
        )
        val result = runSuspend { repository.refresh() }.getOrThrow()
        assertEquals(CatalogSource.MERGED, result.source)
        assertEquals("16.24.1", result.version)
        assertEquals(1, result.academy.size)
    }
}
