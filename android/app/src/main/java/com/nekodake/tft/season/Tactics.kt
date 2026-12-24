package com.nekodake.tft.season

private val casters = setOf("DA_19_Ahri", "DA_Mel19", SONA, "DA_Malzahar19", "DA_Karthus19", "DA_Vladimir19",
    "DA_TwistedFate19", "DA_Syndra19", "DA_Aurora19", "DA_Alune19", "DA_Yuumi19", "DA_Lux19", "DA_Lulu19",
    "DA_Annie19", "DA_Teemo19", "DA_Zoe19", "DA_Seraphine19_Indie", "DA_Gwen19", "DA_Evelynn19", "DA_Kennen19",
    "DA_Kayle19", "DA_Taliyah19", "DA_Thresh19")

fun SeasonTools.tips(ids: List<String>, primary: String? = null, tank: String? = null, limit: Int = 3): List<String> {
    val state = evaluate(ids)
    val units = state.units
    if (units.isEmpty()) return emptyList()
    val carry = champs[primary]?.name ?: champs.getValue(units.first()).name
    val front = champs[tank]?.name?.takeUnless { tank == primary }
    fun has(trait: String, min: Int = 2) = (state.counts["DA_${trait}19"] ?: 0) >= min
    return buildList {
        if (has("Illbeats")) {
            val stat = if (primary in casters || has("Arcanist")) "法强" else "物攻"
            add("大触打击乐：前期选击杀掉金币，决战切生命值和$stat，强化${carry}与前排。")
        }
        if ("DA_DrMundo19" in units) {
            val signer = if (primary == "DA_DrMundo19") front ?: "主力输出" else carry
            add("蒙多签约：首份合约给${signer}增伤并叠永久血量，下场或卖掉可返还合约。")
        }
        if (has("Heartsteel", 3)) {
            val order = listOf("Aphelios", "Yone", "Alune", "KSante", "Ezreal", "Kayn", "Sett")
                .map { "DA_${it}19" }.filter { it in units }.sortedBy { it != primary }.map { champs.getValue(it).name }
            if (order.isNotEmpty()) add("心之钢：3 钢优先给${order.first()}心选升级技能" +
                if (has("Heartsteel", 5) && order.size > 1) "，5 钢补给${order[1]}。" else "。")
        }
        if (has("RnB")) add("R&B：梅尔 70% 受伤转给芮尔，芮尔获得梅尔 25% 吸血。芮尔堆双抗，梅尔带输出装。")
        if ("DA_TwistedFate19" in units) add("探戈舞伴：崔斯特紧挨${if (primary == "DA_TwistedFate19") "副C" else carry}，共享攻速并自带重伤。")
        if ("DA_Malzahar19" in units && (primary == "DA_Malzahar19" || has("Prodigy")))
            add("玛尔扎哈：自带群体 30% 魔抗击碎，省下虚空之杖或离子火花。累计 60,000 伤害解锁纳什男爵，预留 2 人口。")
        if (SONA in units) add("琴女：优先蓝霸符，不普攻，避免青龙刀。羊刀和物理装转法强，客串 K/DA 或补主羁绊。")
        if (has("OceanSong", 3)) add("海之歌：乐器放在前后排交界，同时覆盖${carry}和${front ?: "前排"}。")
        if (has("TrueDamage", 3)) add("真实伤害：能赢切 A 面，连败切 B 面。B 面赢一场清空层数。")
        if (has("Heavenscale", 4)) add("4 国风：稳血给${carry}战力绘卷，经济血量都好再选通往 11 级。")
        if ("DA_Garen19" in units) add("盖伦：残血护盾按累计治疗与护盾结算，配狂徒、吸血或护盾辅助。")
        if (has("GlitterBomb")) add("高能流行：高星产热更快，前期优先追 2 至 3 星。")
        if ("DA_Seraphine19_Indie" in units) add("萨勒芬妮：2 阶段选秀前刷新 4 次解锁，追出 1 个三星升明日新星。")
        if (has("Virtuosos", 4)) add("古典乐：拖长战斗可叠增伤，累计 275 秒沉醉解锁锤石。")
        if (SMEECH in units) add("史密奇：9 级激活 9 个非单人羁绊，下回合必刷。")
    }.take(limit.coerceAtLeast(0))
}
