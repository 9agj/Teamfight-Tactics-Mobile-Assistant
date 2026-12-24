package com.nekodake.tft.data

/** A validated, versioned catalog assembled from the public data sources. */
data class Catalog(
    val version: String,
    val season: Int,
    val patch: String,
    val fetchedAt: String,
    val champions: List<Champion> = emptyList(),
    val items: List<Item> = emptyList(),
    val traits: List<Trait> = emptyList(),
    val comps: List<Composition> = emptyList(),
    val augments: List<Augment> = emptyList(),
    val academy: List<AcademyRating> = emptyList(),
    val championHex: Map<String, String> = emptyMap(),
    val artifactStats: List<ArtifactStats> = emptyList(),
    val unitStats: List<UnitStats> = emptyList(),
    val recipes: Map<String, List<String>> = emptyMap(),
    val itemTiers: Map<String, String> = emptyMap(),
    val academyPatch: String = "",
    val metaUpdated: Long = 0L,
    val metaQueue: Int = 1100,
    val source: CatalogSource = CatalogSource.OFFLINE,
) {
    fun isValid(): Boolean = version.isNotBlank() && season > 0 &&
        champions.isNotEmpty() && items.isNotEmpty() &&
        champions.all { it.id.isNotBlank() } && items.all { it.id.isNotBlank() }
}

enum class CatalogSource { METATFT, ACADEMY, MERGED, OFFLINE }

data class Champion(
    val id: String,
    val nameZh: String,
    val nameEn: String = "",
    val cost: Int = 0,
    val icon: String = "",
    val traits: List<String> = emptyList(),
)

data class Item(
    val id: String,
    val nameZh: String,
    val nameEn: String = "",
    val description: String = "",
    val icon: String = "",
    val components: List<String> = emptyList(),
)

data class Trait(val id: String, val nameZh: String, val nameEn: String = "")

data class Augment(
    val id: String,
    val nameZh: String,
    val description: String = "",
    val tags: List<String> = emptyList(),
    val tiers: Map<String, String> = emptyMap(),
)

data class Composition(
    val id: String,
    val name: String,
    val source: CatalogSource = CatalogSource.METATFT,
    val nameEn: String = "",
    val guide: String = "",
    val conditions: List<String> = emptyList(),
    val champions: List<String> = emptyList(),
    val items: Map<String, List<String>> = emptyMap(),
    val choices: Map<String, List<String>> = emptyMap(),
    val positioning: List<String> = emptyList(),
    val transition: List<String> = emptyList(),
    val carousel: List<String> = emptyList(),
    val carrierRates: Map<String, Double> = emptyMap(),
    val roles: Map<String, String> = emptyMap(),
    val flex: List<String> = emptyList(),
    val threeStar: List<String> = emptyList(),
    val recommendedAugments: List<String> = emptyList(),
    val requiredAugments: List<String> = emptyList(),
    val requiredItems: List<String> = emptyList(),
    val requirementsUnknown: Boolean = false,
    val pace: String = "",
    val meta: MetaStats? = null,
)

data class MetaStats(
    val avgPlace: Double? = null,
    val pickRate: Double? = null,
    val top4Rate: Double? = null,
    val count: Int = 0,
    val winRate: Double? = null,
)
data class AcademyRating(val compositionId: String, val rating: Double? = null, val tier: String = "")
data class ArtifactStats(val itemName: String, val places: List<Int> = emptyList())
data class UnitStats(val unitId: String, val avg: Double? = null, val pick: Double? = null)

data class CatalogSnapshot(val catalog: Catalog, val savedAtMillis: Long)

/** Source adapter used by CatalogRepository. Implementations may use network or bundled assets. */
fun interface CatalogSourceClient { suspend fun fetch(): Catalog }

/** Converts source JSON/assets into a validated catalog. Kept outside repository for testability. */
fun interface CatalogDecoder { fun decode(payload: String, source: CatalogSource): Catalog }
