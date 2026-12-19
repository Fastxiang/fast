# -*- coding: utf-8 -*-
import json, re
from pathlib import Path

ROOT = Path(r"D:\Minecraft\异界随行诗\.minecraft\versions\otherworld_traveling_poems")
KJS = ROOT / "kubejs"
OUT = Path(r"D:\Minecraft\fast_mod\fast-forge-1.20.1-47.4.0\_ow_extract")

def read(p):
    return Path(p).read_text(encoding="utf-8-sig", errors="replace")

# ---------------- lang ----------------
lang = {}
for f in (KJS / "assets").rglob("zh_cn.json"):
    try:
        lang.update(json.loads(read(f)))
    except Exception:
        pass

def tr(key, default=None):
    return lang.get(key, default)

def item_name(iid):
    ns, _, p = iid.partition(":")
    if not p:
        return tr(f"item.minecraft.{ns}") or iid
    return (tr(f"item.{ns}.{p}") or tr(f"block.{ns}.{p}")
            or tr(f"item.{ns}.{p}.name") or iid)

def entity_name(eid):
    ns, _, p = eid.partition(":")
    return tr(f"entity.{ns}.{p}") or eid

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
    "irons_spellbooks:spell_power": "法术强度",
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
    "fast:block_value",
}

def fmt_val(attr, v):
    if v is None:
        return "动态"
    if attr in PERCENT:
        pct = v * 100
        s = f"{pct:+.4g}%".replace("+", "+").replace("-", "-")
        return s
    s = f"{v:+.4g}"
    return s

# ---------------- attributes ----------------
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
                expr = expr.rstrip("}").strip().rstrip(",").strip()
            parsed.append({
                "attr": am.group(1),
                "value": float(vm.group(1)) if vm else None,
                "op": om.group(1) if om else "addition",
                "expr": expr,
                "toBase": "calculateToBase: true" in e or "calculateToBase:true" in e.replace(" ", ""),
            })
        blocks.append({"id": gid, "file": str(p.relative_to(KJS)).replace("\\", "/"), "entries": parsed})

by_id = {}
for b in blocks:
    by_id.setdefault(b["id"], []).append(b)

OP_LABEL = {"addition": "加算", "multiply_base": "乘算(基础)", "multiply_total": "乘算(总)"}

items = []
for gid, bs in by_id.items():
    ents = [e for b in bs for e in b["entries"]]
    items.append({
        "id": gid,
        "name": item_name(gid),
        "group": sorted({b["file"].split("/")[-1] for b in bs})[0],
        "entries": ents,
    })

# ---------------- dungeons ----------------
dungeons = json.loads((OUT / "dungeons.json").read_text(encoding="utf-8"))

def chapter(n):
    if 1 <= n <= 19:
        return "第一章"
    if 21 <= n <= 42:
        return "第二章"
    if 43 <= n <= 47:
        return "第三章"
    return "未定"

# ---------------- build markdown ----------------
L = []
A = L.append

A("# 异界随行诗 · 难度副本与末影饰品数值速览")
A("")
A("> 本文由遍历实例 `otherworld_traveling_poems` 的 KubeJS 脚本与语言文件自动汇总，**只如实记录当前代码里的数值**，不做平衡评价、不设限制。")
A("> 数据来源：`kubejs/startup_scripts/Instance/1_50.js`（副本）、`mods/fast-1.20.1-forge-0.0.1.jar` 内 `DungeonDifficulty` / `DungeonEconomy` / `DungeonSpawner`（难度与钱币）、`kubejs/startup_scripts/ender_chest/**/*.js`（饰品属性）、`kubejs/assets/**/zh_cn.json`（名称）。")
A("")

# --- 一、难度 ---
A("## 一、难度体系（副本通用）")
A("")
A("每把副本钥匙自带难度，**左键手里的钥匙**循环切换：普通 → 困难 → 地狱 → 普通（存在钥匙 NBT，只影响这一把/这一叠）。")
A("")
A("| 难度 | 怪物 生命/防御/攻击/魔攻 | 奖励倍率 | 首通钱币倍率 | 显示色 |")
A("|---|---|---|---|---|")
A("| 普通 normal | ×1（100%） | ×1.00 | ×1.00 | 白 |")
A("| 困难 hard | ×2（200%） | ×1.50 | ×1.25 | 金 |")
A("| 地狱 hell | ×4（400%） | ×2.25 | ×1.5625 | 红 |")
A("")
A("实现细节（`DungeonSpawner.applyDifficultyScaling`）：")
A("")
A("- 倍率以 `MULTIPLY_TOTAL` 修饰符挂在 4 个属性上：`minecraft:generic.max_health`、`fast:defense`、`minecraft:generic.attack_damage`、`fast_irons_spellbooks_addition:magic_attack`；加成量 = 倍率 − 1（困难 +100%、地狱 +300%），挂完再把血补满。")
A("- **经验值不受难度影响**；只有上述 4 项。")
A("- `DungeonDifficulty` 枚举常量：NORMAL(1.0/1.0/1.0)、HARD(2.0/1.5/1.25)、HELL(4.0/2.25/1.5625)（顺序：属性/奖励/首通）。")
A("")
A("### 奖励与钱币算法")
A("")
A("```")
A("掉落加成 = 玩家属性 fast:dungeon_loot_bonus × 难度奖励倍率")
A("期望份数 = 原概率 × 掉落加成（通关凭证 instance_pass 不缩放）")
A("必掉份数 = floor(期望份数)；小数部分 = 额外掉 1 份的概率")
A("钱币 = floor(基础钱币 × 掉落加成) + 首通额外钱币×首通倍率（仅首次通关该难度）")
A("```")
A("")
A("钱币表（`DungeonEconomy`，按章节，索引 0/1/2/3 = 无/一章/二章/三章）：")
A("")
A("| 类型 | 一章 | 二章 | 三章 |")
A("|---|---|---|---|")
A("| Boss 本 · 基础钱币 | 40 | 200 | 600 |")
A("| Boss 本 · 首通额外 | 200 | 1000 | 3000 |")
A("| 常规本 · 基础钱币 | 2 | 8 | 0 |")
A("| 常规本 · 首通额外 | 50 | 150 | 0 |")
A("")
A("钱币面额：下界合金币 100000 / 绿宝石币 10000 / 钻石币 1000 / 金币 100 / 铁币 10 / 铜币 1。")
A("章节判定：`fast1~19` = 一章，`fast21~42` = 二章，`fast43~47` = 三章。")
A("")

# --- 二、副本清单 ---
A("## 二、当前副本清单（45 个）")
A("")
A("编号缺 `fast18`、`fast20`（代码中不存在）。`fast42`（艾莉克斯）为第二章收尾 Boss，`fast43` 起为第三章。")
A("")

by_ch = {}
for d in dungeons:
    n = int(d["name"].replace("fast", ""))
    by_ch.setdefault(chapter(n), []).append((n, d))

for ch in ["第一章", "第二章", "第三章"]:
    rows = sorted(by_ch.get(ch, []), key=lambda x: x[0])
    A(f"### {ch}（{len(rows)} 个）")
    A("")
    A("| 编号 | 副本名 | 波数 | 限时 | 怪物（等级 × 数量） | 通关奖励（概率/数量） |")
    A("|---|---|---|---|---|---|")
    for n, d in rows:
        name = d.get("instanceName") or d.get("nameCn") or d["name"]
        mobs_txt = []
        for w in d["waves"]:
            segs = []
            for m in w["mobs"]:
                t = m["type"]
                tname = entity_name(t) if t != "list" else f"随机池({len(m['list'] or [])}选1)"
                segs.append(f"{tname} Lv{m['level']}×{m['count']}")
            mobs_txt.append(f"W{w['wave']}: " + "、".join(segs))
        rew = []
        for r in d["rewards"]:
            if "instance_pass" in r["item"]:
                continue
            nm = item_name(r["item"])
            cnt = r.get("count", 1)
            ch_ = r.get("chance")
            s = f"{nm}×{cnt}"
            if ch_ is not None:
                s += f"({round(ch_ * 100, 1)}%)"
            if r.get("nbt", {}).get("enderbonus"):
                s += "〔带末影词条〕"
            if r.get("nbt", {}).get("LootData", {}).get("type"):
                s += f"〔{r['nbt']['LootData']['type']}〕"
            if r["item"] == "fast:raffle_ticket":
                s += "〔抽奖券〕"
            rew.append(s)
        A(f"| {d['name']} | {name} | {d['totalWaves']} | {d['time']}s | {'<br>'.join(mobs_txt)} | {'；'.join(rew) if rew else '—'} |")
    A("")

# --- 三、饰品数值 ---
A("## 三、末影饰品属性数值（带属性条目的 112 件）")
A("")
A("只列**代码里注册了属性**的末影饰品/遗物；纯效果型（只在 server 端写事件）没有数值条目，不在本表。")
A("数值为**单件满层**的原始修饰值；`%` 类属性已换算成百分比（原始值为 0.xx）。`动态` 表示由代码按条件/计数实时计算。")
A("")
A("| 名称 | ID | 属性 | 数值 | 运算 | 备注 |")
A("|---|---|---|---|---|---|")

def entry_text(e):
    a = e["attr"]
    an = (ATTR_NAMES.get(a) or ATTR_NAMES.get(a.replace(":", ".")) or FALLBACK_ATTR.get(a) or a)
    if e["value"] is not None:
        val = fmt_val(a, e["value"])
    else:
        val = "动态"
    note = e["expr"] or ""
    if e["toBase"]:
        note = ("计入基础；" + note) if note else "计入基础"
    return an, val, OP_LABEL.get(e["op"], e["op"]), note

items_sorted = sorted(items, key=lambda x: (x["group"], x["name"]))
cur_group = None
for it in items_sorted:
    if it["group"] != cur_group:
        cur_group = it["group"]
        A(f"| **{cur_group}** | | | | | |")
    first = True
    for e in it["entries"]:
        an, val, op, note = entry_text(e)
        nm = it["name"] if first else ""
        iid = it["id"] if first else ""
        A(f"| {nm} | `{iid}` | {an} | {val} | {op} | {note} |")
        first = False
    if not it["entries"]:
        A(f"| {it['name']} | `{it['id']}` | — | — | — | |")

A("")
A("---")
A("")
A("## 附：口径说明")
A("")
A("- 副本里 `variant: 'instance'` 的怪，实际数值来自 `MobLevelDef`（`kubejs/server_scripts/entity/spawn.js`）的等级公式；本文只记录副本配置里的等级与数量。")
A("- 奖励概率会再乘以玩家掉落加成与难度奖励倍率，本文列的是**基础概率**。")
A("- `fast:raffle_ticket` 的实际奖品由 `loot_bag/loot.js` 的池子决定，表中只标池名。")
A("- 名称取 `zh_cn.json`；查不到时回退为物品 ID。")

text = "\n".join(L) + "\n"
outdir = OUT / "out"
outdir.mkdir(exist_ok=True)
(outdir / "异界随行诗_难度副本与末影饰品数值速览.md").write_text(text, encoding="utf-8")
print("written", len(text), "chars,", text.count("\n"), "lines")
print("items:", len(items), "dungeons:", len(dungeons))