package com.nekodake.tft.library

// overlay_model.py: strict and secondary alternatives by functional slot.
private class Rule(strict: String, secondary: String = "", val protected: Boolean = false) {
    val first = strict.split(' ').filter(String::isNotEmpty)
    val second = secondary.split(' ').filter(String::isNotEmpty)
}

private val rules = mapOf(
    "InfinityEdge" to Rule("", "HandOfJustice StrikersFlail", true),
    "JeweledGauntlet" to Rule("", "HandOfJustice StrikersFlail", true),
    "GuinsoosRageblade" to Rule("RedBuff", "KrakensFury NashorsTooth RunaansHurricane", true),
    "SpearOfShojin" to Rule("BlueBuff AdaptiveHelm NashorsTooth", protected = true),
    "BlueBuff" to Rule("SpearOfShojin AdaptiveHelm", "NashorsTooth", true),
    "GargoyleStoneplate" to Rule("BrambleVest DragonsClaw SteadfastHeart", "ProtectorsVow", true),
    "LastWhisper" to Rule("Evenshroud", "Deathblade GiantSlayer StrikersFlail InfinityEdge KrakensFury"),
    "VoidStaff" to Rule("IonicSpark", "ArchangelsStaff RabadonsDeathcap GiantSlayer StrikersFlail Morellonomicon"),
    "Morellonomicon" to Rule("RedBuff SunfireCape", "ArchangelsStaff RabadonsDeathcap GiantSlayer HextechGunblade"),
    "Deathblade" to Rule("GiantSlayer StrikersFlail KrakensFury RunaansHurricane RedBuff", "GuinsoosRageblade HandOfJustice Bloodthirster EdgeOfNight InfinityEdge"),
    "RabadonsDeathcap" to Rule("ArchangelsStaff GiantSlayer StrikersFlail", "HextechGunblade HandOfJustice NashorsTooth Morellonomicon"),
    "StrikersFlail" to Rule("GiantSlayer Deathblade RabadonsDeathcap ArchangelsStaff HandOfJustice", "HextechGunblade NashorsTooth KrakensFury Bloodthirster EdgeOfNight"),
    "GiantSlayer" to Rule("StrikersFlail Deathblade RabadonsDeathcap ArchangelsStaff", "KrakensFury HextechGunblade HandOfJustice RedBuff"),
    "KrakensFury" to Rule("GiantSlayer Deathblade StrikersFlail RedBuff RunaansHurricane", "InfinityEdge LastWhisper Bloodthirster"),
    "Bloodthirster" to Rule("HandOfJustice HextechGunblade", "EdgeOfNight SteraksGage Quicksilver"),
    "HandOfJustice" to Rule("Bloodthirster HextechGunblade", "StrikersFlail GiantSlayer EdgeOfNight"),
    "TitansResolve" to Rule("SteraksGage EdgeOfNight Quicksilver", "Crownguard ProtectorsVow Bloodthirster"),
    "SteraksGage" to Rule("TitansResolve EdgeOfNight Bloodthirster WarmogsArmor", "ProtectorsVow SteadfastHeart SpiritVisage"),
    "EdgeOfNight" to Rule("Quicksilver SteraksGage Bloodthirster HandOfJustice", "TitansResolve Deathblade GiantSlayer"),
    "SpiritVisage" to Rule("WarmogsArmor SteadfastHeart", "SunfireCape Crownguard ProtectorsVow DragonsClaw"),
    "WarmogsArmor" to Rule("SpiritVisage SteadfastHeart SunfireCape", "Crownguard ProtectorsVow BrambleVest DragonsClaw"),
    "Crownguard" to Rule("ProtectorsVow WarmogsArmor SpiritVisage SunfireCape", "SteadfastHeart IonicSpark BrambleVest DragonsClaw"),
    "ProtectorsVow" to Rule("Crownguard SteadfastHeart SpiritVisage", "WarmogsArmor SunfireCape BrambleVest DragonsClaw"),
    "SunfireCape" to Rule("Morellonomicon RedBuff WarmogsArmor SpiritVisage", "BrambleVest Crownguard SteadfastHeart"),
)

private val utility = listOf(
    setOf("LastWhisper", "Evenshroud"),
    setOf("VoidStaff", "IonicSpark", "Artifact_BlightingJewel", "Artifact_StatikkShiv"),
    setOf("Morellonomicon", "RedBuff", "SunfireCape"),
)

internal fun matchScore(target: String, candidate: String, pairs: Map<String, List<String>>): Int {
    val base = target.removePrefix("DA_")
    val alt = candidate.removePrefix("DA_")
    val rule = rules[base]
    val score = when {
        utility.any { base in it && alt in it } -> 100
        rule == null -> return 0
        alt in rule.first -> 80
        alt in rule.second -> if (rule.protected) 22 else 50
        else -> return 0
    }
    return score + 6 * pairs[target].orEmpty().intersect(pairs[candidate].orEmpty().toSet()).size
}

internal data class Swap(val target: String, val candidate: String, val degraded: Boolean)

internal fun swaps(core: List<String>, choices: List<String>, pairs: Map<String, List<String>>): List<Swap> {
    val covered = mutableSetOf<String>()
    val valid = core.flatMap { id ->
        val rule = rules[id.removePrefix("DA_")] ?: return@flatMap emptyList()
        (rule.first + rule.second).map { "DA_$it" }
    }.filter { pairs[it]?.size == 2 && it !in core }.distinct()
    return (choices.filter { it in valid } + valid).distinct().mapNotNull { candidate ->
        val target = core.maxByOrNull {
            val score = matchScore(it, candidate, pairs)
            if (it !in covered && score >= 50) score + 5 else score
        } ?: return@mapNotNull null
        covered.add(target)
        Swap(target, candidate, matchScore(target, candidate, pairs) < 50)
    }.take(3)
}
