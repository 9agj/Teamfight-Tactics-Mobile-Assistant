package com.nekodake.tft

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.nekodake.tft.data.CatalogAssetDecoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CatalogAssetTest {
    @Test fun bundledCatalogHasCompsRecipesAndBothSources() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val catalog = CatalogAssetDecoder(context).readBundled()
        assertFalse(catalog.champions.isEmpty())
        assertFalse(catalog.items.isEmpty())
        assertFalse(catalog.comps.isEmpty())
        assertTrue(catalog.comps.any { it.source.name == "ACADEMY" })
        assertFalse(catalog.recipes.isEmpty())
        assertTrue(catalog.comps.any { it.id == "431000" })
        assertTrue(catalog.comps.any { it.id == "academy:set-19-jaxdd" })
        assertTrue(catalog.recipes["DA_KDA19_Emblem"] == listOf("DA_Component_Spatula", "DA_Component_NeedlesslyLargeRod"))
        assertTrue(catalog.comps.any { it.id == "academy:set-19-jaxdd" && it.nameEn == "JAXDD" })
        assertTrue(catalog.items.any { it.components.isNotEmpty() } || catalog.recipes.isNotEmpty())
        assertTrue(catalog.traits.isNotEmpty())
        assertEquals("447", catalog.championHex["DA_Olaf19"])
        assertTrue(catalog.comps.any { it.meta?.count ?: 0 > 0 })
    }
}
