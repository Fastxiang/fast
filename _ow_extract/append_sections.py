# -*- coding: utf-8 -*-
"""Append five new sections to the overview document."""
import json, re
from pathlib import Path

ROOT = Path(r"D:\Minecraft\异界随行诗\.minecraft\versions\otherworld_traveling_poems")
KJS = ROOT / "kubejs"
OUT = Path(r"D:\Minecraft\fast_mod\fast-forge-1.20.1-47.4.0\_ow_extract")
DOC = OUT / "out" / "异界随行诗_难度副本与末影饰品数值速览.md"

def read(p):
    return Path(p).read_text(encoding="utf-8-sig", errors="replace")

lang = {}
for f in (KJS / "assets").rglob("zh_cn.json"):
    try:
        lang.update(json.loads(read(f)))
    except Exception:
        pass

def tr(k):
    return lang.get(k)

# ---------- 1. mob level defs from mob_level.js ----------
src = read(KJS / "startup_scripts/entity/mob_level.js")
defs = []
for m in re.finditer(r'"([^"]+)"\s*:\s*\{\s*base:\s*\{([^}]*)\}\s*,\s*grow:\s*\{([^}]*)\}\s*,\s*levelUP:\s*(\w+)', src):
    key, base, grow, lup = m.groups()
    b = dict(re.findall(r"(\w+):\s*([\d.\-]+)", base))
    g = dict(re.findall(r"(\w+):\s*([\d.\-]+)", grow))
    defs.append({"key": key, "base": b, "grow": g, "levelUP": lup == "true"})
# also single-quoted keys
for m in re.finditer(r"'([^']+)'\s*:\s*\{\s*base:\s*\{([^}]*)\}\s*,\s*grow:\s*\{([^}]*)\}\s*,\s*levelUP:\s*(\w+)", src):
    key, base, grow, lup = m.groups()
    if any(d["key"] == key for d in defs):
        continue
    b = dict(re.findall(r"(\w+):\s*([\d.\-]+)", base))
    g = dict(re.findall(r"(\w+):\s*([\d.\-]+)", grow))
    defs.append({"key": key, "base": b, "grow": g, "levelUP": lup == "true"})

# ---------- 2. events ----------
events = json.loads((OUT / "events.json").read_text(encoding="utf-8"))

# ---------- 3. prices ----------
prices = {}
shop_src = read(KJS / "startup_scripts/shop/rigister.js")
for m in re.finditer(r'registerBuyEnderItem\(\s*["\']([^"\']+)["\']\s*,\s*(\d+)', shop_src):
    prices[m.group(1)] = int(m.group(2))

# ---------- 4. skill tree attribute nodes ----------
defs_json = json.loads(read(KJS / "data/puffish_skills/puffish_skills/categories/fast/definitions.json"))
attr_nodes = {}
for k, v in defs_json.items():
    for r in (v.get("rewards") or []):
        if r.get("type") == "puffish_skills:attribute":
            d = r["data"]
            attr_nodes.setdefault(d["attribute"], 0)
            attr_nodes[d["attribute"]] += 1

L = []
A = L.append

A("")
A("## 四、怪物等级与属性公式")
A("")
A("等级表注册于 `kubejs/startup_scripts/entity/mob_level.js`，由 fast 模组 `com.main.fast.difficulty` 在实体进世界时计算并落地。")
A("")
A("```")
A("查找顺序：entityType:variant → variant → entityType → default")
A("属性值 = base + grow × (level − 1)，结果向下取整")
A("levelUP = true 时，str/agi/int/vit 一并设为等级值（再经 Rpg() 换算战斗属性）")
A("```")
A("")
A("| 键 | 基础 hp/def/atk/matk | 每级增量 | levelUP |")
A("|---|---|---|---|")
for d in defs:
    b = "/".join(d["base"].get(k, "0") for k in ("hp", "def", "atk", "matk"))
    g = "/".join(d["grow"].get(k, "0") for k in ("hp", "def", "atk", "matk"))
    A(f"| `{d['key']}` | {b} | {g} | {d['levelUP']} |")
A("")
A("公式应用示例：`minecraft:vindicator:instance` 等级 30 → HP = 20 + 30×29 = 890，防御 = 5 + 1.3×29 ≈ 42，攻击 = 153 + 0×29 = 153。")
A("`levelUP:true` 的怪额外获得等级×0.5 的攻击（经 Rpg 换算），`levelUP:false` 的 Boss 以 base 为最终值。")
A("")

A("## 五、实际伤害结算顺序")
A("")
A("结算链（`entity_hurt_of_damage.js` + `armorcurve-common.toml`），自上而下依次执行：")
A("")
A("```")
A("① 伤害类型转化（LivingEntity#hurt 最开头，早于一切判定）")
A("② LivingHurt：增伤结算")
A("   amount = amount × (1 + 通用增伤 + 魔法增伤 + 学派增伤 + 物理增伤) × 独立乘区 × 暴击倍率")
A("   非魔法/非特殊类型再 + 额外伤害（fast:extra_damage 及各类固定加伤）")
A("③ 格挡（handleBlock）：掷 fast:block_chance；成功则 amount −= fast:block_value，下限 0")
A("   树皮效果下格挡率保底 50%；施法技能可触发 Perfect Guard（必挡）")
A("④ 护甲（Armor Curve 第二公式）：amount = MAX(amount − 护甲×5 − 韧性×2, 0)")
A("   原版护甲百分比减伤已被关闭（first = \"damage\"）")
A("⑤ 保护附魔：amount = MAX(amount − 保护等级×2, 0)")
A("⑥ LivingDamage：防御结算（handleDefense）amount = MAX(amount − 有效防御, 0)")
A("   有效防御 = fast:defense ×(1 − 对应穿透)；物理吃 physical_pierce，魔法吃 magic_pierce")
A("   佩戴「弃守之刃」时防御不再提供减伤")
A("⑦ 固定减伤特性（zombie_will / guardian_set）→ 护盾吸收（common.js ShieldValue）")
A("```")
A("")
A("关键口径：")
A("")
A("- **门槛公式**（不掉血所需的攻击值）：`防御 + 格挡率×格挡值 + 护甲×5 + 韧性×2`")
A("- **闪避**（fast:dodge_chance）在 LivingAttack 阶段判定，直接取消本次攻击。")
A("- **暴击**：倍率 = `fast:crit_damage`（默认 1.5）+ 饰品加成，可被 `cancelCrit` 压回 1。")
A("- **怪物之核**（fast:monster_core）：通用加成 `amount += 2×攻击`，物理法术均生效，10 tick 冷却；带核怪的面板 = atk×3 或 matk + atk×2。")
A("- **倒吊人**（tarotcards:the_hanged_man）：全部属性修饰值 ×(−1)（正负反转），`ignoreInvert` 条目与 `fast:shield_max` 除外。")
A("- **玩家侧属性换算**（Rpg()，rpg.js）：力量→攻击×0.5、生命×0.4；智力→魔攻×0.5、法力×5；敏捷→移速/攻速×0.001（乘基础）；体质→生命×2、防御×0.2、格挡值×1。")
A("")

A("## 六、末影饰品容量与费用规则")
A("")
A("- **容量**：即原版末影箱 `enderChestInventory`，**27 格**（`getContainerSize()` 动态读取）；每格放 1 件饰品，饰品按格位参与「序位」判定。")
A("- **禁用格位**：`registerEnderBonusDisableSlot(itemId, slot)`——装备「篡位之刃」禁用第 1 格；`registerEnderBonusDynamicDisableSlot`——「僭主之冠」按自身格位动态禁用。禁用格内的饰品不生效。")
A("- **获取费用（商店定价）**：`startup_scripts/shop/rigister.js` 的 `registerBuyEnderItem(id, 价格, null, 分档)`，共 %d 条；分档 ender_item_1/2/3 按章节解锁。价格口径：单一/带负收益约 200，正向复合属性 300~400，显著增益 500~700。" % len(prices))
A("- **计数型「费用」**：部分饰品消耗/累积计数（`EnderBonusCountData`）——战争计数（war）、自然计数（nature）、世界计数（world）、机械计数（mechanicTag）。例：翠意灵环每自然计数 +2 魔攻；战争之剑每战争计数 +2 攻击；世界塔罗每装备一件 +1 世界计数。")
A("")

A("## 七、玩家基础成长公式")
A("")
A("- **属性基础值**（startup_scripts/attribute/register.js）：str/agi/int/vit/tec/defense/extra_damage 默认 **0**；攻击回复法力默认 **10**；仇恨值默认 **1.0**；暴击伤害默认 **1.5**；护盾上限默认 **0**。")
A("- **属性来源**：技能树（puffish_skills）节点以 `addition` 给点——每点节点 +1 对应属性；经验曲线（experience.json）：")
A("")
A("```")
A("升级所需经验 = (level×6 + 25)          当 level ≤ 30")
A("            = (level×32 − 400)        当 30 < level ≤ 60")
A("            = (level×85 − 2900)       当 level > 60")
A("```")
A("")
A("- **属性→战斗面板**（Rpg 换算，见第五节末条）；怪物侧同一套 Rpg 也在生效（levelUP 怪）。")
A("- **经验获取**：副本结算 `addXpPlayers` 对 50 格内玩家发放，单怪经验 = `mob.xp × xpup`；难度不影响经验。")
A("")

# ---------- 8. event effects ----------
A("## 八、末影饰品事件效果一览")
A("")
A("共 **%d** 条事件注册（server 端 `EnderBonusOn*.addBonus(物品, 回调, 优先级)`），覆盖 %d 件饰品。事件含义见 `末影饰品生成提示词.md` §事件表。" % (len(events), len({e['item'] for e in events})))
A("")
A("| 饰品 | ID | 事件 | 优先级 | 文件 |")
A("|---|---|---|---|---|")

EVENT_CN = {
    "EnderBonusOnBasicAttackHit": "普攻命中",
    "EnderBonusOnBlockSuccess": "格挡成功",
    "EnderBonusOnCriticalSuccess": "暴击成功",
    "EnderBonusOnDamageConversion": "伤害类型转化",
    "EnderBonusOnEntityHurtByGunPre": "枪械伤害前",
    "EnderBonusOnEntityRandomTeleportSuccess": "随机传送成功",
    "EnderBonusOnEntitySpawnByEntity": "实体生成",
    "EnderBonusOnEntityTick": "实体 tick",
    "EnderBonusOnInstanceCompleted": "副本通关",
    "EnderBonusOnLivingAttackByEntity": "攻击判定(主动)",
    "EnderBonusOnLivingDamageByEntity": "最终伤害(主动)",
    "EnderBonusOnLivingGetProjectile": "获取投射物",
    "EnderBonusOnLivingHurtByEntity": "受伤结算(主动)",
    "EnderBonusOnLivingHurtByOthers": "受伤结算(被动)",
    "EnderBonusOnLivingRollDiceRoll": "掷骰",
    "EnderBonusOnLivingSacrificeHealthBefore": "献祭生命前",
    "EnderBonusOnMaidPickUp": "女仆拾取",
    "EnderBonusOnPlayerLeftClickTick": "左键按住",
    "EnderBonusOnPlayerMouseLeftClick": "鼠标左键",
    "EnderBonusOnPlayerPickUp": "玩家拾取",
    "EnderBonusOnPlayerSpellCastRestrictEvent": "施法限制",
    "EnderBonusOnPlayerSpellCooldownAddedPre": "技能冷却前",
    "EnderBonusOnPlayerSpellHeal": "技能治疗",
    "EnderBonusOnPlayerSpellOnCast": "施法中",
    "EnderBonusOnPlayerSpellPreCast": "施法前",
}

def cat_of(f):
    if "ender_accessories" in f: return "核心"
    if "tarotcards" in f: return "塔罗"
    if "position" in f: return "序位"
    if "mechanic" in f: return "机械"
    if "hero" in f: return "勇者"
    if "war" in f: return "战争"
    if "magic_shard" in f: return "碎片"
    if "magic/" in f: return "魔法"
    return "其他"

ev_sorted = sorted(events, key=lambda e: (cat_of(e["file"]), e["itemName"]))
cur = None
for e in ev_sorted:
    c = cat_of(e["file"])
    if c != cur:
        cur = c
        A(f"| **{c}** | | | | |")
    ns, _, p = e["item"].partition(":")
    nm = tr(f"item.{ns}.{p}") or e["item"]
    A(f"| {nm} | `{e['item']}` | {EVENT_CN.get(e['event'], e['event'])} | {e['priority']} | {e['file'].split('/')[-1]} |")

text = "\n".join(L) + "\n"
with DOC.open("a", encoding="utf-8") as f:
    f.write(text)
print("appended", text.count("\n"), "lines; defs:", len(defs), "events:", len(events), "prices:", len(prices))