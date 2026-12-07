# -*- coding: utf-8 -*-
"""
生成「匠魂材料按副本三阶段重排 + 8 条新金属 + 锻造词条」的 KubeJS 脚本。

输入：实例里的 TConstruct jar（读每条的原始 stats/definition，只改数值，不丢任何部件）。
输出：
  <实例>/kubejs/startup_scripts/fluid/forge_metals.js      新金属的熔融流体
  <实例>/kubejs/server_scripts/tinkering/forge_materials.js  材料数据 + 融化/material_fluid + 词条

用法： python tools/gen_forge_materials.py
"""

import io
import json
import os
import re
import zipfile

JAR = "D:/Minecraft/异界随行诗/.minecraft/versions/otherworld_traveling_poems/mods/TConstruct-1.20.1-3.11.2.166.jar"
KUBEJS = "D:/Minecraft/异界随行诗/.minecraft/versions/otherworld_traveling_poems/kubejs"

# 阶段 -> 剑的基础攻击（head.melee_attack）；tier 在阶段内再给一点梯度
STAGE_ATTACK = {1: 20, 2: 40, 3: 100}
TIER_OFFSET = {0: 0.0, 1: 3.0, 2: 0.0, 3: 6.0, 4: 0.0}

# 阶段 -> 头部耐久（以阶段二的下界合金 800 为标准，阶段三给到 2200）
# 之前只改攻击、耐久原样保留，导致灾变那批锭做出来的工具才 350~400 耐久，比铁镐强不了多少。
STAGE_DURABILITY = {1: 150, 2: 800, 3: 2200}
DURABILITY_OFFSET = {0: -10, 1: 10, 2: -40, 3: 100, 4: 200}

# 阶段 -> 挖掘等级 / 挖掘速度 / 盔甲倍率（阶段二 = 下界合金基准 1.0）
STAGE_MINING = {
    1: ("minecraft:iron", 5.0),
    2: ("minecraft:diamond", 7.0),
    3: ("minecraft:netherite", 9.0),
}
STAGE_ARMOR = {1: 0.6, 2: 1.0, 3: 1.6}

# 阶段 -> 主材料（头/刃/甲片）的锻造词条：低级材料好锻，高级材料的回报在成品上
STAGE_PERKS = {
    1: {"successRate": 20.0, "breakRate": -15.0, "protect": 1.0},
    2: {"successRate": 10.0, "insightPerStrike": 1.0},
    3: {"breakRate": 20.0, "formedAttackPercent": 15.0},
}

# 阶段 -> 副材料（手柄/绑定/握把）的词条：阶段越高越强
# （三阶段的灾变锭做手柄给 +20 成功 / +7% 近战，一根木头做手柄只有 +5 / -2）
SECONDARY_PERKS = {
    1: {"successRate": 5.0, "breakRate": -2.0},
    2: {"successRate": 12.0, "breakRate": -4.0, "formedAttackPercent": 3.0},
    3: {"successRate": 20.0, "breakRate": -6.0, "formedAttackPercent": 7.0},
}

# 新材料：全部只能靠熔炼获得（只给 melting + material_fluid，不给 material 物品配方）
# 颜色一律从「锭的贴图」取，规则是照匠魂官方反推的：
#   assets/tconstruct/tinkering/materials/iron.json 的 color = "FFD8D8D8"，
#   原版 iron_ingot.png 里出现次数最多的不透明色正好是 #D8D8D8；
#   gold 同理（官方 FFFDF55F / 贴图 #FDF55F）—— 逐位一致，说明官方就是「取众数」。
# 对渐变异色锭（贴图颜色种类多）取众数会得到一块死黑（腾炎众数是 #370605），
# 这类改取不透明像素的平均色，再除以 0.59 —— 实测匠魂的默认部件模板
# （textures/item/tool/parts/small_blade.png）是纯灰度、平均亮度 0.59、最亮 1.00，
# 染完是「模板 × color」，直接拿原色会整体压暗一档，补回来才和锭的观感对齐。
#   ignitium avg #8D4E13 / 0.59 → #EF8420
#   enderite avg #402045 / 0.59 → #6C3675
# 色值后面注释了取法，要换贴图重跑 tools/pick_material_color.py 即可。
NEW_METALS = [
    ("netherite", "minecraft:netherite_ingot", "下界合金", 0x31292A, 2, 40.0, "minecraft"),
    ("mithril", "irons_spellbooks:mithril_ingot", "秘银", 0xBDF3F3, 2, 43.0, "irons_spellbooks"),
    ("ignitium", "cataclysm:ignitium_ingot", "腾炎", 0xEF8420, 3, 100.0, "cataclysm"),
    ("witherite", "cataclysm:witherite_ingot", "凋灵合金", 0x505967, 3, 100.0, "cataclysm"),
    ("enderite", "cataclysm:enderite_ingot", "末影合金", 0x6C3675, 3, 100.0, "cataclysm"),
    ("ancient_metal", "cataclysm:ancient_metal_ingot", "远古金属", 0xB98A3C, 3, 100.0, "cataclysm"),
    ("black_steel", "cataclysm:black_steel_ingot", "黑钢", 0x2D313D, 3, 100.0, "cataclysm"),
    ("cursium", "cataclysm:cursium_ingot", "咒魂", 0x13584A, 3, 100.0, "cataclysm"),
]


# 粗矿 -> 熔融金属：匠魂自带的 raw 配方没覆盖新金属（秘银完全没有），
# 锌那种「条件配方」在部分包里不生效，这里显式补一遍（原版铁/铜/金匠魂自带，不用管）
RAW_MELTING = [
    {"item": "tconstruct:raw_cobalt", "fluid": "tconstruct:molten_cobalt", "temperature": 950, "time": 70},
    {"item": "create:raw_zinc", "fluid": "tconstruct:molten_zinc", "temperature": 420, "time": 70},
    {"item": "irons_spellbooks:raw_mithril", "fluid": "fast:molten_mithril", "temperature": 1000, "time": 70},
]

# 新材料的中文百科（tooltip / 匠魂书里的说明）
FLAVOR = {
    "netherite": "熔铸自远古残骸与下界之火，重得几乎能拖慢挥击。",
    "mithril": "轻而坚韧，法力的微光在金属纹理间缓缓流转。",
    "ignitium": "炎魔的余烬凝成的金属，握着它就像握着一团不会熄灭的火。",
    "witherite": "以凋灵之力淬过的黑铁，靠近时连生机都被抽走。",
    "enderite": "末地的回响封进了金属里，挥动时会短暂地不在原处。",
    "ancient_metal": "失落文明留下的合金，表面覆着一层洗不掉的铜绿。",
    "black_steel": "反复锻打、反复淬火，直到金属自己记住痛。",
    "cursium": "淬过诅咒的金属，刃口偶尔会低语。",
}


def write_lang(materials):
    """把材料名 / 流体名补进 KubeJS 的 zh_cn（那份才是真正生效的，jar 里那份会被覆盖）。"""
    path = os.path.join(KUBEJS, "assets", "fast", "lang", "zh_cn.json")
    data = {}
    if os.path.isfile(path):
        with io.open(path, encoding="utf-8") as f:
            data = json.load(f)

    for mid, item, cname, color, stage, attack, modid in materials:
        data["material.fast." + mid] = cname
        data["material.fast." + mid + ".flavor"] = FLAVOR.get(mid, "")
        data["material.fast." + mid + ".encyclopedia"] = FLAVOR.get(mid, "")

        data["fluid.fast.molten_" + mid] = "熔融" + cname
        data["block.fast.molten_" + mid] = "熔融" + cname
        data["item.fast.molten_" + mid + "_bucket"] = "熔融" + cname + "桶"

    data["modifier.fast.forge_level"] = "锻造等级"
    data["modifier.fast.forge_level.flavor"] = "锤得越深，刃就越记得自己的力量。"
    data["modifier.fast.forge_level.description"] = "每级锻造等级增加 5% 工具/武器本身的近战伤害"
    data["modifier.fast.forge_attack"] = "锻造淬炼"
    data["modifier.fast.forge_attack.description"] = "成型时材料带来的近战加成，已经直接算进武器本身的攻击力"
    data["modifier.fast.forge_attack.flavor"] = "材料把它的脾气留在了刃上。"

    with io.open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(json.dumps(data, ensure_ascii=False, indent=2) + "\n")
    return len(data)


def write_mantle_colors(materials):
    """Mantle 的颜色表（黄铜那份也有，部件渲染会读）。"""
    path = os.path.join(KUBEJS, "assets", "fast", "mantle", "colors.json")
    folder = os.path.dirname(path)
    if not os.path.isdir(folder):
        os.makedirs(folder)
    data = {}
    if os.path.isfile(path):
        with io.open(path, encoding="utf-8") as f:
            data = json.load(f)
    section = data.setdefault("material.fast", {})
    for mid, item, cname, color, stage, attack, modid in materials:
        section[mid] = "#%06X" % color
    with io.open(path, "w", encoding="utf-8", newline="\n") as f:
        f.write(json.dumps(data, ensure_ascii=False, indent=2) + "\n")


def stage_of(tier):
    if tier <= 1:
        return 1
    if tier <= 3:
        return 2
    return 3


def load_jar():
    z = zipfile.ZipFile(JAR)
    stats, defs = {}, {}
    for name in z.namelist():
        m = re.match(r"data/tconstruct/tinkering/materials/stats/([a-z_0-9]+)\.json$", name)
        if m:
            stats[m.group(1)] = json.loads(z.read(name).decode("utf-8"))
        m = re.match(r"data/tconstruct/tinkering/materials/definition/([a-z_0-9]+)\.json$", name)
        if m:
            defs[m.group(1)] = json.loads(z.read(name).decode("utf-8"))
    return stats, defs


def retune(stats_obj, stage, attack, head_durability):
    """
    按阶段重排一条材料：攻击、耐久、挖掘、盔甲一起改。

    耐久不是逐部件写死，而是「头部定到阶段目标，其余部件按同一比例缩放」——
    这样手柄/绑定/护甲的相对关系还是材料本来的手感，只是整体抬到该阶段的量级。
    """
    stats = stats_obj.get("stats", {})
    head = stats.get("tconstruct:head")
    if not isinstance(head, dict):
        return stats_obj

    old_durability = head.get("durability") or head_durability
    ratio = head_durability / float(old_durability) if old_durability else 1.0
    tier_name, speed = STAGE_MINING[stage]

    head["melee_attack"] = attack
    head["durability"] = head_durability
    head["mining_tier"] = tier_name
    if "mining_speed" in head:
        head["mining_speed"] = speed

    for key, part in stats.items():
        if key == "tconstruct:head" or not isinstance(part, dict):
            continue
        if "durability" in part:
            part["durability"] = max(1, int(round(part["durability"] * ratio)))
        if key.startswith("tconstruct:plating") or key in ("tconstruct:skull", "tconstruct:shield_core"):
            if "armor" in part:
                part["armor"] = round(part["armor"] * STAGE_ARMOR[stage], 1)
    return stats_obj


def new_metal_stats(template, stage, attack):
    """新金属照抄铁的部件结构，再按阶段重排（与旧材料同一套规则）。"""
    obj = json.loads(json.dumps(template))
    return retune(obj, stage, attack, STAGE_DURABILITY[stage])


def main():
    stats, defs = load_jar()
    template = json.loads(json.dumps(stats["iron"]))

    lines = []
    lines.append("// priority: 900")
    lines.append("// 由 tools/gen_forge_materials.py 生成，别手改；要调数值改脚本再跑一遍。")
    lines.append("// 匠魂材料按副本三阶段重排 + 8 条只能熔炼得到的新金属 + 锻造词条注册。")
    lines.append("")

    # 已有材料：完整 stats 覆盖
    lines.append("let forgeStats = {")
    for mid in sorted(stats):
        tier = int(defs.get(mid, {}).get("tier", 0))
        stage = stage_of(tier)
        attack = STAGE_ATTACK[stage] + TIER_OFFSET.get(tier, 0)
        head_durability = STAGE_DURABILITY[stage] + DURABILITY_OFFSET.get(tier, 0)
        payload = retune(json.loads(json.dumps(stats[mid])), stage, attack, head_durability)
        lines.append('  "%s": %s,' % (mid, json.dumps(payload, ensure_ascii=False, separators=(",", ":"))))
    lines.append("};")
    lines.append("")

    # 新材料
    lines.append("let forgeNewMetals = [")
    for mid, item, cname, color, stage, attack, modid in NEW_METALS:
        payload = new_metal_stats(template, stage, attack)
        definition = {
            "craftable": False,
            "hidden": False,
            "sortOrder": 100,
            "tier": {2: 3, 3: 4}[stage],
        }
        lines.append("  {")
        lines.append('    id: "fast:%s",' % mid)
        lines.append('    name: "%s",' % cname)
        lines.append('    item: "%s",' % item)
        lines.append('    fluid: "fast:molten_%s",' % mid)
        lines.append('    color: %d,' % color)
        lines.append('    stage: %d,' % stage)
        lines.append('    stats: %s,' % json.dumps(payload, ensure_ascii=False, separators=(",", ":")))
        lines.append('    definition: %s' % json.dumps(definition, ensure_ascii=False, separators=(",", ":")))
        lines.append("  },")
    lines.append("];")
    lines.append("")

    # 粗矿熔炼表（脚本里循环用）
    lines.append("let forgeRawOres = %s;" % json.dumps(RAW_MELTING, separators=(",", ":")))
    lines.append("")

    # 阶段表（给词条用）：一律 "材料 id": 阶段号，不要再塞数组（数组当 key 取不到东西）
    lines.append("let forgeStageOf = {")
    by_stage = {1: [], 2: [], 3: []}
    for mid in sorted(stats):
        tier = int(defs.get(mid, {}).get("tier", 0))
        stage = stage_of(tier)
        by_stage[stage].append(mid)
        lines.append('  "tconstruct:%s": %d,' % (mid, stage))
    for mid, item, cname, color, stage, attack, modid in NEW_METALS:
        lines.append('  "fast:%s": %d,' % (mid, stage))
    lines.append("};")
    lines.append("")

    lines.append("let forgeStagePerks = %s;" % json.dumps(STAGE_PERKS, separators=(",", ":")))
    lines.append("let forgeSecondaryPerks = %s;" % json.dumps(SECONDARY_PERKS, separators=(",", ":")))
    lines.append("")

    lines.append("""// 全部用 let；循环体里不重复声明变量（Rhino 对块作用域不靠谱，重声明整段不加载）
let forgeKey
let forgeMetal
let forgePath
let forgeStage
let forgePerks
let forgePerkName

ServerEvents.highPriorityData(event => {
  // 已有材料：整份 stats 覆盖（只动了头部攻击，耐久/盔甲/弓那些原样）
  for (let id in forgeStats) {
    event.addJson("tconstruct:tinkering/materials/stats/" + id + ".json", forgeStats[id])
  }

  // 新金属：定义 + 属性（不给 traits，工艺全走熔炼）
  for (let i = 0; i < forgeNewMetals.length; i++) {
    forgeMetal = forgeNewMetals[i]
    forgePath = forgeMetal.id.split(":")[1]
    event.addJson("fast:tinkering/materials/definition/" + forgePath + ".json", forgeMetal.definition)
    event.addJson("fast:tinkering/materials/stats/" + forgePath + ".json", forgeMetal.stats)
  }

  // 锻造等级词条：只管显示「锻造等级 +N」。
  // 效果不放在这里 —— stat_boost 的 multiply_base 会把加成塞进攻击力乘区，
  // 连带改面板攻击力和别的模组对攻击力的读数；这里保持空 modules，
  // 每级 5% 由 FastForge.Combat 在这一次伤害上按固定值补。
  event.addJson("fast:tinkering/modifiers/forge_level.json", {
    "level_display": "tconstruct:pluses",
    "tooltip_display": "always"
  })

  // 材料词条的「成型后 +?近战 / +?% 近战」：同样只改武器攻击力，由 ForgeAttackModifier 算
  event.addJson("fast:tinkering/modifiers/forge_attack.json", {
    "level_display": "tconstruct:no_levels",
    "tooltip_display": "always"
  })
})

ServerEvents.recipes(event => {
  for (let i = 0; i < forgeNewMetals.length; i++) {
    forgeMetal = forgeNewMetals[i]
    forgePath = forgeMetal.id.split(":")[1]

    // 锭 -> 熔融金属
    event.custom({
      type: "tconstruct:melting",
      ingredient: { item: forgeMetal.item },
      result: { fluid: forgeMetal.fluid, amount: 90 },
      temperature: 1000,
      time: 40
    }).id("fast:melting/" + forgePath)

    // 熔融金属就是这条材料本身（只能靠炉子拿到）
    event.custom({
      type: "tconstruct:material_fluid",
      fluid: { fluid: forgeMetal.fluid, amount: 90 },
      temperature: 1000,
      output: forgeMetal.id
    }).id("fast:material_fluid/" + forgePath)

    // 熔融金属 -> 锭（金铸模，可反复用）
    event.custom({
      type: "tconstruct:casting_table",
      cast: { tag: "tconstruct:casts/multi_use/ingot" },
      cooling_time: 50,
      fluid: { fluid: forgeMetal.fluid, amount: 90 },
      result: { item: forgeMetal.item }
    }).id("fast:casting/" + forgePath + "_ingot_gold_cast")

    // 熔融金属 -> 锭（沙铸模，一次性）
    event.custom({
      type: "tconstruct:casting_table",
      cast: { tag: "tconstruct:casts/single_use/ingot" },
      cast_consumed: true,
      cooling_time: 50,
      fluid: { fluid: forgeMetal.fluid, amount: 90 },
      result: { item: forgeMetal.item }
    }).id("fast:casting/" + forgePath + "_ingot_sand_cast")
  }

  // 粗矿 -> 熔融金属（匠魂自带的 raw 配方没覆盖这些）
  for (let i = 0; i < forgeRawOres.length; i++) {
    forgeMetal = forgeRawOres[i]
    event.custom({
      type: "tconstruct:melting",
      ingredient: { item: forgeMetal.item },
      result: { fluid: forgeMetal.fluid, amount: 90 },
      temperature: forgeMetal.temperature,
      time: forgeMetal.time
    }).id("fast:melting/raw/" + forgeMetal.item.split(":")[1])
  }
})

// 锻造词条：低级材料好锻，高级材料的回报落在成品上
let FastForge = Java.loadClass("com.main.fast.tconstruct.forge.FastForge")
let ForgePerk = Java.loadClass("com.main.fast.tconstruct.forge.ForgePerk")

FastForge.clear()
let forgeCount = 0
for (forgeKey in forgeStageOf) {
  forgeStage = forgeStageOf[forgeKey]
  forgePerks = forgeStagePerks[forgeStage]
  if (!forgePerks) {
    console.warn("[fast] 材料 " + forgeKey + " 没有阶段词条表（阶段=" + forgeStage + "）")
    continue
  }
  // 主材料（第一个部件：头/刃/弓臂/甲片）
  for (forgePerkName in forgePerks) {
    FastForge.register(String(forgeKey), ForgePerk.valueOf(String(forgePerkName)), Number(forgePerks[forgePerkName]))
    forgeCount++
  }
  // 副材料（手柄/绑定/握把）：同一块材料另一套弱词条，阶段越高越强
  forgePerks = forgeSecondaryPerks[forgeStage]
  if (forgePerks) {
    for (forgePerkName in forgePerks) {
      FastForge.registerSecondary(String(forgeKey), ForgePerk.valueOf(String(forgePerkName)), Number(forgePerks[forgePerkName]))
      forgeCount++
    }
  }
}
console.info("[fast] 锻造词条已注册：" + forgeCount + " 条，覆盖材料 " + Object.keys(forgeStageOf).length + " 种")

// 材料阶段推给当铺：锻造材料商人按 1~2 阶段筛货（Java 读不到这份 forgeStageOf）
let FastPawnshopApi = Java.loadClass("com.main.fast.pawnshop.api.FastPawnshop")
for (forgeKey in forgeStageOf) {
  FastPawnshopApi.registerTinkerStage(String(forgeKey), Number(forgeStageOf[forgeKey]))
}
console.info("[fast] 匠魂材料阶段已推送：" + Object.keys(forgeStageOf).length + " 种")""")

    out_srv = os.path.join(KUBEJS, "server_scripts", "tinkering", "forge_materials.js")
    with io.open(out_srv, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(lines))

    # assets 侧：颜色 + fallbacks + generator（照 kubejs:brass_ingot 那份写，不能漏）
    asset_dir = os.path.join(KUBEJS, "assets", "fast", "tinkering", "materials")
    if not os.path.isdir(asset_dir):
        os.makedirs(asset_dir)
    for mid, item, cname, color, stage, attack, modid in NEW_METALS:
        asset = {
            "color": "FF%06X" % color,
            # 指向 <part>_fast_<id>.png（tools/gen_material_part_textures.py 生成）：
            # MaterialRenderInfo#getSprite 命中 texture 时 vertexColor = -1，**不染色**，
            # 所以工具颜色完全由那张贴图决定，和锭的调色板逐像素一致。
            "texture": "fast:" + mid,
            "fallbacks": ["metal"],
            "generator": {"supported_stats": [
                "tconstruct:head", "tconstruct:handle", "tconstruct:binding",
                "tconstruct:repair_kit", "tconstruct:armor_plating",
                "tconstruct:plating_helmet", "tconstruct:plating_chestplate",
                "tconstruct:plating_leggings", "tconstruct:plating_boots",
                "tconstruct:plating_shield", "tconstruct:maille",
                "tconstruct:armor_maille", "tconstruct:limb", "tconstruct:grip"
            ]}
        }
        with io.open(os.path.join(asset_dir, mid + ".json"), "w", encoding="utf-8", newline="\n") as f:
            f.write(json.dumps(asset, ensure_ascii=False, indent=2))

    # 流体（启动期）
    fl = ["StartupEvents.registry(\"fluid\", event => {"]
    for mid, item, cname, color, stage, attack, modid in NEW_METALS:
        light = ((color >> 16 & 255) + 40, (color >> 8 & 255) + 40, (color & 255) + 40)
        bucket = (min(255, light[0]) << 16) | (min(255, light[1]) << 8) | min(255, light[2])
        fl.append("    event.create(\"fast:molten_%s\")" % mid)
        fl.append("        .thickTexture(0x%06X)" % color)
        fl.append("        .bucketColor(0x%06X)" % bucket)
    fl.append("})")
    out_fl = os.path.join(KUBEJS, "startup_scripts", "fluid", "forge_metals.js")
    with io.open(out_fl, "w", encoding="utf-8", newline="\n") as f:
        f.write("\n".join(fl) + "\n")

    keys = write_lang(NEW_METALS)
    write_mantle_colors(NEW_METALS)

    print("materials:", len(stats), "stages:", {k: len(v) for k, v in by_stage.items()})
    print("lang entries total:", keys)
    print("wrote:", out_srv, os.path.getsize(out_srv), "bytes")
    print("wrote:", out_fl, os.path.getsize(out_fl), "bytes")


if __name__ == "__main__":
    main()
