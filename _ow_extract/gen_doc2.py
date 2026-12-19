# -*- coding: utf-8 -*-
import json, re, zipfile
from pathlib import Path

ROOT = Path(r"D:\Minecraft\异界随行诗\.minecraft\versions\otherworld_traveling_poems")
KJS = ROOT / "kubejs"
OUT = Path(r"D:\Minecraft\fast_mod\fast-forge-1.20.1-47.4.0\_ow_extract")
OUT.mkdir(exist_ok=True)

def read(p):
    return Path(p).read_text(encoding="utf-8-sig", errors="replace")

# ---------- lang: kubejs + mod jars ----------
lang = {}
for f in (KJS / "assets").rglob("zh_cn.json"):
    try:
        lang.update(json.loads(read(f)))
    except Exception:
        pass

jar_lang_cache = OUT / "jar_lang.json"
if jar_lang_cache.exists():
    lang.update(json.loads(jar_lang_cache.read_text(encoding="utf-8")))
else:
    added = {}
    for jar in sorted((ROOT / "mods").glob("*.jar")):
        try:
            z = zipfile.ZipFile(jar)
        except Exception:
            continue
        for n in z.namelist():
            if n.endswith("/lang/zh_cn.json") and n.startswith("assets/"):
                try:
                    added.update(json.loads(z.read(n).decode("utf-8-sig", "replace")))
                except Exception:
                    pass
    jar_lang_cache.write_text(json.dumps(added, ensure_ascii=False), encoding="utf-8")
    lang.update(added)

def tr(key, default=None):
    return lang.get(key, default)

def item_name(iid):
    ns, _, p = iid.partition(":")
    if not p:
        return tr(f"item.minecraft.{ns}") or iid
    return (tr(f"item.{ns}.{p}") or tr(f"block.{ns}.{p}") or VANILLA_ITEM.get(iid) or iid)

def entity_name(eid):
    ns, _, p = eid.partition(":")
    return tr(f"entity.{ns}.{p}") or VANILLA_ENTITY.get(eid) or eid

ATTR_NAMES = {k[len("attribute."):]: v for k, v in lang.items()
              if k.startswith("attribute.") and not k.startswith("attribute.modifier.")}
FALLBACK_ATTR = {
    "minecraft:generic.max_health": "最大生命值",
    "minecraft:generic.attack_damage": "攻击伤害",
    "minecraft:generic.attack_speed": "攻击速度",
    "minecraft:generic.movement_speed": "移动速度",
    "irons_spellbooks:max_mana": "最大法力",
    "irons_spellbooks:cooldown_reduction": "冷却缩减",
    "irons_spellbooks:cast_time_reduction": "吟唱缩减",
    "fast_irons_spellbooks_addition:magic_attack": "魔法攻击",
    "fast_irons_spellbooks_addition:basic_physical_damage": "基础物理伤害",
    "fast_irons_spellbooks_addition:basic_magic_damage": "基础魔法伤害",
}
PERCENT = {
    "fast:dodge_chance", "fast:block_chance", "fast:crit_chance", "fast:crit_damage",
    "fast:hate_value", "fast:physical_pierce", "fast:magic_pierce",
    "fast:physical_damage_bonus", "fast:magic_damage_bonus", "fast:fire_damage_bonus",
    "fast:holy_damage_bonus", "fast:evocation_damage_bonus", "fast:ender_damage_bonus",
    "fast:lightning_damage_bonus", "fast:blood_damage_bonus", "fast:ice_damage_bonus",
    "fast:nature_damage_bonus", "fast:dungeon_loot_bonus", "fast:physical_resistance",
    "irons_spellbooks:cooldown_reduction", "irons_spellbooks:cast_time_reduction",
    "minecraft:generic.movement_speed", "minecraft:generic.attack_speed",
    "fast_irons_spellbooks_addition:basic_physical_damage",
    "fast_irons_spellbooks_addition:basic_magic_damage",
}

VANILLA_ENTITY = {
    "minecraft:zombie": "僵尸", "minecraft:skeleton": "骷髅", "minecraft:blaze": "烈焰人",
    "minecraft:witch": "女巫", "minecraft:evoker": "唤魔者", "minecraft:vindicator": "卫道士",
    "minecraft:pillager": "掠夺者", "minecraft:creeper": "苦力怕",
}
VANILLA_ITEM = {
    "minecraft:iron_ingot": "铁锭", "minecraft:gold_ingot": "金锭", "minecraft:copper_ingot": "铜锭",
    "minecraft:quartz": "下界石英", "minecraft:amethyst_shard": "紫水晶碎片",
    "minecraft:wooden_sword": "木剑",
}

def fmt_val(attr, v, op="addition"):
    if v is None:
        return "动态"
    if op in ("multiply_base", "multiply_total") or attr in PERCENT:
        return f"{v * 100:+.4g}%"
    return f"{v:+.4g}"

# ---------- attributes ----------
blocks = []
for p in sorted(KJS.rglob("*.js")):
    sp = str(p)
    if ".trash" in sp or "probe" in sp or "generic_attributes" in sp:
        continue
    src = read(p)
    for m in re.finditer(r"registerAttribute\(\s*['\"]([^'\"]+)['\"]\s*,\s*\[", src):
        gid = m.group(1)
        i = m.end() - 1
        depth, j = 0, i
        while j < len(src):
            if src[j] == "[":
                depth += 1
            elif src[j] == "]":
                depth -= 1
                if depth == 0:
                    break
            j += 1
        body = src[i + 1:j]
        entries, depth2, start = [], 0, None
        for k, ch in enumerate(body):
            if ch == "{":
                if depth2 == 0:
                    start = k
                depth2 += 1
            elif ch == "}":
                depth2 -= 1
                if depth2 == 0 and start is not None:
                    entries.append(body[start:k + 1])
                    start = None
        parsed = []
        for e in entries:
            am = re.search(r"attr\s*:\s*['\"]([^'\"]+)['\"]", e)
            vm = re.search(r"value\s*:\s*(-?[\d.]+)", e)
            om = re.search(r"op\s*:\s*['\"]([^'\"]+)['\"]", e)
            if not am:
                continue
            expr = None
            cm = re.search(r"calculate\s*:\s*\([^)]*\)\s*=>\s*(.*)", e, re.S)
            if cm:
                expr = " ".join(cm.group(1).split())
                expr = expr.split("calculateToBase")[0].strip()
                if expr.startswith("{"):
                    expr = expr[1:]
                while expr.endswith("}") or expr.endswith(","):
                    expr = expr[:-1].strip()
            parsed.append({"attr": am.group(1),
                           "value": float(vm.group(1)) if vm else None,
                           "op": om.group(1) if om else "addition",
                           "expr": expr,
                           "toBase": "calculateToBase" in e})
        blocks.append({"id": gid, "file": str(p.relative_to(KJS)).replace("\\", "/"), "entries": parsed})

by_id = {}
for b in blocks:
    by_id.setdefault(b["id"], []).append(b)

CATEGORY = [
    ("ender_accessories.js", "核心末影饰品"),
    ("tarotcards/", "塔罗牌"),
    ("position/", "序位系列"),
    ("mechanic/", "机械系列"),
    ("generic_items.js", "通用遗物"),
    ("hero/", "勇者系列"),
    ("maid/", "女仆系列"),
    ("war/", "战争系列"),
    ("magic/", "魔法系列"),
    ("physical/", "物理系列"),
    ("tinker/", "工匠系列"),
    ("scam/", "欺诈系列"),
    ("crossover/", "联动系列"),
    ("fishing/", "钓鱼系列"),
    ("cataclysm/", "灾变之眼"),
    ("magic_shard/", "魔法碎片"),
    ("dragon_items.js", "龙蛋"),
    ("sword_soul/", "剑魂"),
    ("blood/", "血系"),
    ("fate/", "命石"),
    ("flame/", "火焰"),
    ("usable_items/", "消耗品"),
]

def category(files):
    for f in files:
        for key, label in CATEGORY:
            if key in f:
                return label
    return Path(files[0]).stem

OP_LABEL = {"addition": "加算", "multiply_base": "乘算(基础)", "multiply_total": "乘算(总)"}

items = []
for gid, bs in by_id.items():
    ents = [e for b in bs for e in b["entries"]]
    files = sorted({b["file"] for b in bs})
    items.append({"id": gid, "name": item_name(gid), "cat": category(files), "entries": ents})

# ---------- dungeons ----------
dungeons = json.loads((OUT / "dungeons.json").read_text(encoding="utf-8"))
CHAPTERS = [(1, "第一章"), (2, "第二章"), (3, "第三章")]

def chapter(n):
    if 1 <= n <= 19:
        return "第一章"
    if 21 <= n <= 42:
        return "第二章"
    if 43 <= n <= 47:
        return "第三章"
    return "其他"

# ---------- markdown ----------
L = []
A = L.append
A("# 异界随行诗 · 难度副本与末影饰品数值速览")
A("")
A("> 由遍历实例 `otherworld_traveling_poems` 的 KubeJS 脚本、`fast` 模组字节码与语言文件汇总而成，**只记录代码当前的实际数值**，不作平衡评价、不设改动建议。")
A("> 数据来源：`kubejs/startup_scripts/Instance/1_50.js`（45 个副本）、`mods/fast-1.20.1-forge-0.0.1.jar` 的 `DungeonDifficulty` / `DungeonEconomy` / `DungeonSpawner`（难度、钱币）、`kubejs/startup_scripts/ender_chest/**/*.js`（饰品属性）。")
A("")
A("## 一、难度体系")
A("")
A("每把副本钥匙各带难度，**左键手里的钥匙**循环：普通 → 困难 → 地狱 → 普通。难度写在钥匙 NBT 里，只影响这一把/这一叠。")
A("")
A("| 难度 | 怪物 生命/防御/物攻/魔攻 | 奖励倍率 | 首通钱币倍率 |")
A("|---|---|---|---|")
A("| 普通 normal | ×1（100%） | ×1.00 | ×1.00 |")
A("| 困难 hard | ×2（200%） | ×1.50 | ×1.25 |")
A("| 地狱 hell | ×4（400%） | ×2.25 | ×1.5625 |")
A("")
A("- 倍率以 `MULTIPLY_TOTAL` 修饰符挂在 4 个属性：`generic.max_health`、`fast:defense`、`generic.attack_damage`、`magic_attack`；加成量 = 倍率 − 1，挂完补满血。")
A("- **经验不受难度影响**。")
A("")
A("### 奖励与钱币")
A("")
A("```")
A("掉落加成 = 玩家 fast:dungeon_loot_bonus × 难度奖励倍率")
A("期望份数 = 原概率 × 掉落加成（通关凭证 instance_pass 不缩放）")
A("必掉 = floor(期望份数)；小数部分 = 额外掉 1 份的概率")
A("钱币 = floor(基础钱币 × 掉落加成) + 首通额外 × 首通倍率（仅该难度首次通关）")
A("```")
A("")
A("| 钱币表 | 一章 | 二章 | 三章 |")
A("|---|---|---|---|")
A("| Boss 本 · 基础 | 40 | 200 | 600 |")
A("| Boss 本 · 首通额外 | 200 | 1000 | 3000 |")
A("| 常规本 · 基础 | 2 | 8 | 0 |")
A("| 常规本 · 首通额外 | 50 | 150 | 0 |")
A("")
A("面额：下界合金币 100000 / 绿宝石币 10000 / 钻石币 1000 / 金币 100 / 铁币 10 / 铜币 1。章节按编号判定：1–19 一章，21–42 二章，43–47 三章。")
A("")
A("## 二、副本清单")
A("")
A("共 **45 个**；编号缺 `fast18`、`fast20`。表中奖励为**基础概率**（通关凭证已省略），实际会再乘掉落加成与难度倍率。")
A("")

by_ch = {}
for d in dungeons:
    n = int(d["name"].replace("fast", ""))
    by_ch.setdefault(chapter(n), []).append((n, d))

CH_ORDER = ["第一章", "第二章", "第三章", "其他"]
for ch in CH_ORDER:
    rows = sorted(by_ch.get(ch, []), key=lambda x: x[0])
    if not rows:
        continue
    A(f"### {ch}（{len(rows)} 个）")
    A("")
    A("| 编号 | 副本名 | 波数 | 限时 | 怪物（名称 等级×数量） | 奖励（基础概率） |")
    A("|---|---|---|---|---|---|")
    for n, d in rows:
        name = d.get("instanceName") or d.get("nameCn") or d["name"]
        mobs_txt = []
        for w in d["waves"]:
            segs = []
            for m in w["mobs"]:
                t = m["type"]
                if t == "list":
                    segs.append(f"随机池({len(m['list'] or [])}选1) Lv{m['level']}×{m['count']}")
                else:
                    segs.append(f"{entity_name(t)} Lv{m['level']}×{m['count']}")
                if m.get("enderBonus"):
                    segs[-1] += "〔携饰品〕"
            mobs_txt.append(f"W{w['wave']}: " + "、".join(segs))
        rew = []
        for r in d["rewards"]:
            if "instance_pass" in r["item"]:
                continue
            if r["item"].startswith("fast:key"):
                kid = r["item"].split("key")[1]
                rew.append(f"钥匙 {kid}（本副本自身）" if r["item"] == d["keyItem"] else f"钥匙 {kid}")
                continue
            nm = item_name(r["item"])
            s = f"{nm}×{r.get('count', 1)}"
            if r.get("chance") is not None:
                s += f"({round(r['chance'] * 100, 1)}%)"
            nbt = r.get("nbt") or {}
            if nbt.get("enderbonus"):
                s += "〔末影词条〕"
            if isinstance(nbt.get("LootData"), dict) and nbt["LootData"].get("type"):
                s += f"〔{nbt['LootData']['type']}〕"
            rew.append(s)
        A(f"| {d['name']} | {name} | {d['totalWaves']} | {d['time']}s | {'<br>'.join(mobs_txt)} | {'；'.join(rew) if rew else '—'} |")
    A("")

A("## 三、末影饰品属性数值")
A("")
A(f"共 **{len(items)}** 件（只含代码里注册了属性条目的）；纯效果型（仅在 server 端写事件）没有数值条目，不在此表。")
A("数值为单件原始修饰值，`%` 类已换算；`动态` 表示由代码按条件/计数实时计算，公式见备注。")
A("")
A("| 名称 | ID | 属性 | 数值 | 运算 | 备注 |")
A("|---|---|---|---|---|---|")

order = {label: i for i, (_, label) in enumerate(CATEGORY)}
items.sort(key=lambda x: (order.get(x["cat"], 99), x["name"]))
cur = None
for it in items:
    if it["cat"] != cur:
        cur = it["cat"]
        A(f"| **{cur}** | | | | | |")
    first = True
    for e in it["entries"]:
        a = e["attr"]
        an = (ATTR_NAMES.get(a) or ATTR_NAMES.get(a.replace(":", ".")) or FALLBACK_ATTR.get(a) or a)
        val = fmt_val(a, e["value"], e["op"])
        note = e["expr"] or ""
        if e["toBase"]:
            note = ("计入基础；" + note) if note else "计入基础"
        nm = it["name"] if first else ""
        iid = f"`{it['id']}`" if first else ""
        A(f"| {nm} | {iid} | {an} | {val} | {OP_LABEL.get(e['op'], e['op'])} | {note} |")
        first = False
    if not it["entries"]:
        A(f"| {it['name']} | `{it['id']}` | — | — | — | |")

A("")
A("## 附：口径")
A("")
A("- 副本中 `variant:'instance'` 的怪，实际血/攻/防来自 `kubejs/server_scripts/entity/spawn.js` 的 `MobLevelDef` 等级公式，本表只反映副本配置的等级与数量。")
A("- 抽奖券的实际产物由 `kubejs/server_scripts/loot_bag/loot.js` 的池子决定，表里只标池名。")
A("- 名称优先取语言文件，缺失时回退为物品 ID。")

text = "\n".join(L) + "\n"
outdir = OUT / "out"
outdir.mkdir(exist_ok=True)
(outdir / "异界随行诗_难度副本与末影饰品数值速览.md").write_text(text, encoding="utf-8")
print("chars", len(text), "lines", text.count("\n"), "items", len(items), "dungeons", len(dungeons))
print("lang entries", len(lang))
