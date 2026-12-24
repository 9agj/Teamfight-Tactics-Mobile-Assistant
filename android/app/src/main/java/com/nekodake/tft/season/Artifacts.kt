package com.nekodake.tft.season

import com.nekodake.tft.data.Catalog
import com.nekodake.tft.data.CatalogSource
import com.nekodake.tft.data.Composition
import com.nekodake.tft.data.Item
import kotlin.math.round
import org.json.JSONObject

data class ArtifactProfile(val role: String, val tag: String, val replaces: List<String>, val champions: List<String>, val tip: String)
data class Placement(val count: Long, val avg: Double, val top4: Double, val win: Double, val tier: String)
data class Fit(val comp: Composition, val holder: String, val replacement: String?, val score: Double)
data class Artifact(val item: Item, val profile: ArtifactProfile, val placement: Placement, val locked: Fit?,
                    val teams: List<Fit>, val notes: List<String>, val fitDelta: Double)

// season_artifacts.json: ARTIFACT_PROFILES from tft_assistant/artifacts.py @ fe4077e.
fun parseProfiles(text: String): Map<String, ArtifactProfile> {
    val root = JSONObject(text)
    return root.keys().asSequence().associateWith { id ->
        val obj = root.getJSONObject(id)
        fun ids(key: String) = obj.getJSONArray(key).let { a -> List(a.length()) { a.getString(it) } }
        ArtifactProfile(obj.getString("role"), obj.getString("tag"), ids("replaces"), ids("champions"), obj.getString("tip"))
    }
}

fun artifactPlacement(places: List<Int>): Placement {
    val n = if (places.size == 8 && places.all { it >= 0 }) places.sumOf { it.toLong() } else 0L
    if (n == 0L) return Placement(0, 4.35, .52, .13, "B")
    val avg = (places.indices.sumOf { (it + 1L) * places[it] } + 450.0) / (n + 100)
    val tier = when { avg <= 4.10 -> "S"; avg <= 4.26 -> "A"; avg <= 4.40 -> "B"; else -> "C" }
    return Placement(n, round(avg * 100) / 100, places.take(4).sumOf { it.toDouble() } / n, places[0].toDouble() / n, tier)
}

private fun ids(s: String) = s.split(' ').map { "DA_$it" }
private val ad = ids("Deathblade InfinityEdge LastWhisper KrakenSlayer Bloodthirster RunaansHurricane SteraksGage TitansResolve")
private val ap = ids("RabadonsDeathcap ArchangelsStaff JeweledGauntlet Morellonomicon VoidStaff NashorsTooth HextechGunblade AdaptiveHelm")
private val sustain = ids("Bloodthirster HandOfJustice HextechGunblade Artifact_DeathsDefiance Artifact_WitsEnd")
private val speed = ids("GuinsoosRageblade RedBuff NashorsTooth KrakensFury Artifact_GamblersBlade Artifact_RapidFirecannon")
private val synergy = mapOf(
    "BlightingJewel" to ids("GuinsoosRageblade NashorsTooth SpearOfShojin RedBuff"),
    "LightshieldCrest" to ids("GargoyleStoneplate BrambleVest DragonsClaw ProtectorsVow"),
    "TitanicHydra" to ids("WarmogsArmor SteraksGage Bloodthirster SpiritVisage"),
    "HellfireHatchet" to ids("Bloodthirster SteraksGage TitansResolve"),
    "LichBane" to ids("SpearOfShojin BlueBuff NashorsTooth"),
    "GoldCollector" to ids("InfinityEdge LastWhisper GuinsoosRageblade"),
    "GamblersBlade" to ids("GuinsoosRageblade RedBuff KrakensFury"),
    "WitsEnd" to ids("GuinsoosRageblade TitansResolve KrakensFury"),
    "TheIndomitable" to ids("WarmogsArmor SpiritVisage GargoyleStoneplate"),
    "EternalPact" to ids("RabadonsDeathcap JeweledGauntlet ArchangelsStaff WarmogsArmor"),
    "VoidGauntlet" to ids("WarmogsArmor SpiritVisage SteraksGage GargoyleStoneplate"),
    "AegisOfDawn" to ids("Artifact_AegisOfDusk BrambleVest GargoyleStoneplate"),
    "AegisOfDusk" to ids("Artifact_AegisOfDawn DragonsClaw GargoyleStoneplate"),
    "DeathsDefiance" to ids("TitansResolve SteraksGage GuinsoosRageblade"),
    "Manazane" to ids("JeweledGauntlet RabadonsDeathcap ArchangelsStaff"),
    "Fishbones" to ids("InfinityEdge GuinsoosRageblade Deathblade"),
    "RapidFirecannon" to ids("InfinityEdge GuinsoosRageblade Deathblade Bloodthirster"),
    "SnipersFocus" to ids("InfinityEdge JeweledGauntlet GuinsoosRageblade SpearOfShojin"),
    "HorizonFocus" to ids("ProtectorsVow Evenshroud AdaptiveHelm"),
    "ZhonyasParadox" to ids("JeweledGauntlet RabadonsDeathcap ArchangelsStaff"),
    "Dawncore" to ids("JeweledGauntlet RabadonsDeathcap ArchangelsStaff"),
)

internal data class Slot(val id: String, val role: String, val gear: List<String>) {
    val tank get() = role == "主坦" || role == "副坦"
    val primary get() = role == "主C" || role == "主坦"
}

internal fun Composition.slots(): List<Slot> = items.filter { it.key in champions && it.value.isNotEmpty() }
    .map { (id, gear) -> Slot(id, roles[id] ?: "未标注", gear.take(3).map(::baseItem)) }
    .sortedWith(compareBy({ !it.primary }, { it.tank }))

fun artifacts(catalog: Catalog, profiles: Map<String, ArtifactProfile>, locked: String?, held: List<String>): List<Artifact> {
    val places = catalog.artifactStats.associate { it.itemName to it.places }
    val items = catalog.items.associateBy { it.id }
    val slots = catalog.comps.map { it to it.slots() }
    return profiles.mapNotNull { (id, profile) ->
        val item = items[id] ?: return@mapNotNull null
        val stats = artifactPlacement(places[id].orEmpty())
        val key = id.substringAfter("Artifact_")
        val partners = synergy[key].orEmpty()
        val partner = partners.firstOrNull { it in held }
        val notes = mutableListOf<String>()
        if (partner != null) notes += "与已有${items[partner]?.nameZh ?: partner}联动"
        val penalty = when {
            key in listOf("BlightingJewel", "StatikkShiv") && held.any { it == "DA_VoidStaff" || it == "DA_IonicSpark" } -> {
                notes += "减魔抗效果重叠"; if (key == "BlightingJewel") .25 else .40
            }
            key in listOf("DeathsDefiance", "WitsEnd") && held.count { it in sustain } >= 2 -> {
                notes += "已有两件续航装，考虑转给副C或副坦"; .35
            }
            key in listOf("GamblersBlade", "RapidFirecannon") && held.count { it in speed } >= 2 -> {
                notes += "已有两件攻速装，注意攻速溢出"; .30
            }
            else -> 0.0
        }
        val teams = mutableListOf<Fit>()
        var chosen: Fit? = null
        for ((comp, holders) in slots) {
            var best: Fit? = null
            for (slot in holders) {
                val signature = slot.id in profile.champions
                val role = profile.role == "flex" || slot.role != "未标注" && (profile.role == "tank") == slot.tank
                val reps = profile.replaces.filter { it in slot.gear }
                val rep = reps.firstOrNull()
                val points = (if (signature) if (slot.primary) 2.2 else 1.1 else 0.0) + when {
                    role && rep != null -> if (slot.primary) 1.0 else .45
                    role && slot.primary -> .35
                    else -> 0.0
                }
                if (points >= 1.5 && points > (best?.score ?: 0.0)) best = Fit(comp, slot.id, rep, points)
                if (comp.id != locked) continue
                val unbuilt = reps.firstOrNull { it !in held }
                val physical = slot.gear.any { it in ad }
                val magic = slot.gear.any { it in ap }
                val matches = role && !(profile.role == "carry_ap" && physical && !magic || profile.role == "carry_ad" && magic && !physical)
                var delta = when {
                    signature -> (if (slot.primary) 1.35 else .70) + when { unbuilt != null -> .40; rep != null -> .15; else -> 0.0 }
                    matches && unbuilt != null -> if (slot.primary) .90 else .45
                    matches && rep != null -> if (slot.primary) .55 else .25
                    matches && slot.primary -> if (profile.role == "flex") .25 else .15
                    else -> -.45
                }
                if (rep != null && unbuilt == null && !signature && rep !in partners) delta -= .25
                if (partner != null && delta > 0) delta += .30
                if (!(signature && key == "BlightingJewel")) delta -= penalty
                if (delta > (chosen?.score ?: -1.0)) chosen = Fit(comp, slot.id, unbuilt ?: rep, delta)
            }
            best?.let { teams += it.copy(score = it.score + maxOf(0.0, (4.8 - (comp.meta?.avgPlace ?: 4.6)) * .45)) }
        }
        val top = teams.sortedWith(compareBy({ -it.score }, { it.comp.meta?.avgPlace ?: 4.6 }, { it.comp.name }))
            .groupBy { it.comp.source == CatalogSource.ACADEMY }.values.flatMap { it.take(3) }
        Artifact(item, profile, stats, chosen, top, notes,
            chosen?.score ?: ((if (partner != null) .25 else 0.0) - penalty))
    }.sortedWith(compareBy({ it.placement.avg }, { -it.placement.top4 }, { it.item.nameZh }))
}

fun bestArtifacts(rows: List<Artifact>) = rows.filter { (it.locked?.score ?: 0.0) >= .45 }
    .sortedByDescending { (it.locked?.score ?: 0.0) * 1.4 + maxOf(0.0, (4.75 - it.placement.avg) * 2.5) }.take(5)
