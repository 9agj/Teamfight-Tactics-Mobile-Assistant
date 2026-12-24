package com.nekodake.tft.library

data class GearPlan(
    val options: List<String>,
    val crafts: List<String>,
    val remaining: List<String>,
    val missing: Map<String, Int>,
    val priority: List<String>,
    val unknown: List<String>,
    val outstanding: List<String>,
    val instant: Map<String, String>,
    val credited: List<Pair<String, String>>,
) {
    val craftableCount get() = crafts.size
}

enum class GearMode(val label: String, val carry: Double, val tank: Double, val secondary: Double) {
    CARRY("主C优先", 2.2, 1.0, 0.95), BALANCED("前排与主C", 1.9, 1.8, 1.25), TANK("主坦优先", 1.4, 2.1, 1.35)
}

class Gear(recipes: Map<String, List<String>>) {
    private val pairs = recipes.filterValues { it.size == 2 && it.none(String::isBlank) }

    fun alternatives(items: List<String>, parts: List<String>): List<String> {
        val stock = parts.groupingBy { it }.eachCount()
        return items.distinct().filter { item ->
            val (a, b) = pairs[item] ?: return@filter false
            stock.getOrDefault(a, 0) >= (if (a == b) 2 else 1) && stock.getOrDefault(b, 0) > 0
        }
    }

    fun plan(
        targets: List<String>, parts: List<String>, owned: List<String> = emptyList(),
        roles: List<String> = emptyList(), carousel: List<String> = emptyList(),
        mode: GearMode = GearMode.CARRY,
    ): GearPlan {
        val inventory = owned.toMutableList()
        val pending = targets.indices.filterNot { inventory.remove(targets[it]) }.toMutableList()
        val credited = mutableListOf<Pair<String, String>>()
        for (item in inventory) {
            val slot = pending.maxByOrNull { matchScore(targets[it], item, pairs) } ?: break
            if (matchScore(targets[slot], item, pairs) > 0) {
                pending.remove(slot)
                credited += targets[slot] to item
            }
        }
        val needed = pending.map(targets::get)
        val options = alternatives(needed, parts)
        val candidates = pending.filter { targets[it] in options }
        // A recipe can be an option on its own without being usable alongside another.
        // Each branch spends both parts atomically. Equal yields keep the first carrier.
        val stock = parts.toMutableList()
        val chosen = mutableListOf<Int>()
        var best = emptyList<Int>()
        fun allocate(start: Int) {
            if (chosen.size > best.size) best = chosen.toList()
            for (i in start until candidates.size) {
                if (chosen.size + minOf(stock.size / 2, candidates.size - i) <= best.size) return
                val slot = candidates[i]
                val (a, b) = pairs.getValue(targets[slot])
                if (!stock.remove(a)) continue
                if (stock.remove(b)) {
                    chosen.add(slot)
                    allocate(i + 1)
                    chosen.removeAt(chosen.lastIndex)
                    stock.add(b)
                }
                stock.add(a)
            }
        }
        allocate(0)
        val crafts = best.map(targets::get)
        val remaining = parts.toMutableList()
        crafts.forEach { pairs.getValue(it).forEach(remaining::remove) }
        val available = remaining.toMutableList()
        val missing = mutableMapOf<String, Int>()
        val scores = mutableMapOf<String, Double>()
        val instant = mutableMapOf<String, String>()
        val carry = mutableMapOf<String, Int>()
        val outstanding = pending - best.toSet()
        for (slot in outstanding) {
            val recipe = pairs[targets[slot]] ?: continue
            val deficit = recipe.filterNot(available::remove)
            val role = roles.getOrNull(slot)
            val (weight, bonus) = when (role) {
                "主C" -> mode.carry to 1.85
                "主坦" -> mode.tank to 1.1
                "副C" -> mode.secondary to 0.75
                else -> 1.0 to 0.65
            }
            for (part in deficit) {
                if (role == "主C") carry[part] = carry.getOrDefault(part, 0) + 1
                if (deficit.size == 1) instant.putIfAbsent(part, targets[slot])
                missing[part] = missing.getOrDefault(part, 0) + 1
                scores[part] = scores.getOrDefault(part, 0.0) + weight + if (deficit.size == 1) bonus else 0.0
            }
        }
        val priority = missing.keys.sortedWith(compareByDescending<String> { part ->
            val scarcity = if (mode == GearMode.TANK && part !in instant) 0.0 else
                (carry.getOrDefault(part, 0) - 1).coerceIn(0, 2) * 0.55
            scores.getValue(part) + scarcity + carousel.take(2).mapIndexed { i, id ->
                if (part == id || part in pairs[id].orEmpty()) (if (i == 0) 0.45 else 0.2) else 0.0
            }.sum()
        }.thenByDescending { missing[it] })
        return GearPlan(options, crafts, remaining, missing, priority, needed.filterNot(pairs::containsKey),
            outstanding.map(targets::get), instant, credited)
    }
}
