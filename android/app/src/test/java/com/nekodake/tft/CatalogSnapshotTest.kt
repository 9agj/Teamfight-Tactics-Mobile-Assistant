package com.nekodake.tft

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nekodake.tft.data.CatalogAssetDecoder
import com.nekodake.tft.data.CatalogSnapshot
import com.nekodake.tft.data.SharedPrefsCatalogSnapshotStore
import kotlin.coroutines.Continuation
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.startCoroutine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CatalogSnapshotTest {
    private fun <T> runSuspend(block: suspend () -> T): T {
        var result: Result<T>? = null
        block.startCoroutine(object : Continuation<T> {
            override val context = EmptyCoroutineContext
            override fun resumeWith(value: Result<T>) { result = value }
        })
        return result!!.getOrThrow()
    }

    @Test fun completeCatalogSurvivesSnapshotRoundTrip() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val catalog = CatalogAssetDecoder(context).readBundled()
        val store = SharedPrefsCatalogSnapshotStore(context)
        runSuspend { store.write(CatalogSnapshot(catalog, 1234L)) }
        val restored = runSuspend { store.read() }!!.catalog
        assertEquals(1234L, runSuspend { store.read() }!!.savedAtMillis)
        assertEquals(catalog.version, restored.version)
        assertEquals(catalog.comps.map { it.id }, restored.comps.map { it.id })
        assertEquals(catalog.recipes["DA_KDA19_Emblem"], restored.recipes["DA_KDA19_Emblem"])
        assertEquals(catalog.academyPatch, restored.academyPatch)
        assertEquals(catalog.metaQueue, restored.metaQueue)
        assertTrue(restored.comps.any { it.id == "academy:set-19-jaxdd" })
    }
}
