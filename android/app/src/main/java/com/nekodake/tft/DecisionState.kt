package com.nekodake.tft

/** Small, deterministic state holder for the manual mobile controls. */
data class DecisionState(
    val shop: List<String> = listOf("霞", "奥恩", "瑟提", "莉莉娅", "亚索"),
    val gold: Int = 38,
    val level: Int = 7,
    val experience: Int = 34,
    val locked: Boolean = false,
) {
    fun toggleLock(): DecisionState = copy(locked = !locked)

    fun refresh(nextShop: List<String>): DecisionState =
        if (locked || gold < 2) this else copy(shop = nextShop, gold = gold - 2)

    fun levelUp(): DecisionState =
        if (gold < 4 || level >= 10) this else copy(gold = gold - 4, level = level + 1, experience = 0)
}
