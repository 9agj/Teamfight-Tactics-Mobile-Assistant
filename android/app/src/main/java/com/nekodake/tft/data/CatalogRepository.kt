package com.nekodake.tft.data

import kotlin.coroutines.cancellation.CancellationException

/** Persistence boundary for the last known-good catalog. */
interface CatalogSnapshotStore {
    suspend fun read(): CatalogSnapshot?
    suspend fun write(snapshot: CatalogSnapshot)
}

class InMemoryCatalogSnapshotStore(initial: CatalogSnapshot? = null) : CatalogSnapshotStore {
    private var snapshot: CatalogSnapshot? = initial
    override suspend fun read(): CatalogSnapshot? = snapshot
    override suspend fun write(snapshot: CatalogSnapshot) { this.snapshot = snapshot }
}

/**
 * Loads MetaTFT and TFT Academy independently and commits only a complete, valid merge.
 * A failed source therefore never destroys the previous offline snapshot.
 */
class CatalogRepository(
    private val metaTft: CatalogSourceClient,
    private val academy: CatalogSourceClient,
    private val snapshots: CatalogSnapshotStore,
    private val nowMillis: () -> Long = { System.currentTimeMillis() },
) {
    suspend fun current(): Catalog? = snapshots.read()?.catalog

    companion object {
        fun create(context: android.content.Context): CatalogRepository {
            val app = context.applicationContext
            val store = SharedPrefsCatalogSnapshotStore(app)
            suspend fun base(): Catalog = store.read()?.catalog ?: CatalogAssetDecoder(app).readBundled()
            return CatalogRepository(MetaClient(::base), AcademyClient(::base), store)
        }
    }

    suspend fun refresh(): Result<Catalog> {
        val previous = snapshots.read()
        return try {
            val meta = metaTft.fetch()
            val expert = academy.fetch()
            val merged = merge(meta, expert)
            require(merged.isValid()) { "Catalog validation failed" }
            snapshots.write(CatalogSnapshot(merged, nowMillis()))
            Result.success(merged)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            // Keep the last known-good version available for offline use, while retaining
            // the error in Result for callers to show a retry/status affordance.
            Result.failure(CatalogRefreshException(previous?.catalog, error))
        }
    }

    private fun merge(meta: Catalog, expert: Catalog): Catalog {
        val championMap = (meta.champions + expert.champions).associateBy { it.id }
        val itemMap = (meta.items + expert.items).associateBy { it.id }
        val traitMap = (meta.traits + expert.traits).associateBy { it.id }
        val academyRatings = expert.academy
        require(meta.season == expert.season) { "Catalog seasons differ" }
        return meta.copy(
            champions = championMap.values.toList(),
            items = itemMap.values.toList(),
            traits = traitMap.values.toList(),
            academy = academyRatings,
            augments = expert.augments.ifEmpty { meta.augments },
            comps = (meta.comps + expert.comps).distinctBy { it.source.name + ":" + it.id },
            championHex = meta.championHex + expert.championHex,
            artifactStats = (meta.artifactStats + expert.artifactStats).distinctBy { it.itemName },
            unitStats = (meta.unitStats + expert.unitStats).distinctBy { it.unitId },
            recipes = if (expert.recipes.isNotEmpty()) expert.recipes else meta.recipes,
            itemTiers = meta.itemTiers + expert.itemTiers,
            academyPatch = expert.academyPatch.ifBlank { meta.academyPatch },
            source = CatalogSource.MERGED,
            // MetaTFT is the catalog identity; Academy remains an independent overlay.
            version = meta.version,
            fetchedAt = maxOf(meta.fetchedAt, expert.fetchedAt),
        )
    }
}

class CatalogRefreshException(
    val previous: Catalog?,
    cause: Throwable,
) : RuntimeException("Catalog refresh failed; previous snapshot retained", cause)
