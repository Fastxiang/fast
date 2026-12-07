# -*- coding: utf-8 -*-
"""
生成帕秋莉手册《锻造材料手册》—— 按阶段列出每条材料的「主材料 / 副材料」锻造数值。

帕秋莉 1.20.1 是**两段式**加载，缺一段书就不出现（反编译 + 对照女仆书验证）：

  1. book.json —— `BookRegistry#init` 用 java.nio.file 遍历**每个 mod 容器根目录**的
     `data/<ns>/patchouli_books`，所以只能放 jar 里（`src/main/resources/data/fast/...`）。
     KubeJS 的 `kubejs/data` 不是 mod 容器根目录，放那儿永远扫不到。
  2. 内容（categories / entries）—— `BookContentResourceListenerLoader` 从 ResourceManager
     按 `patchouli_books/<book>/<lang>/<folder>/<id>.json` 正则找；
     `use_resource_pack: true` 时走 **assets**，所以放 `kubejs/assets/fast/...`，/reload 生效。

女仆那本书就是这么分的：`data/touhou_little_maid/.../book.json` +
`assets/touhou_little_maid/.../en_us/{categories,entries}`，且 `i18n: true`、`use_resource_pack: true`。

数据来源：
    kubejs/server_scripts/tinkering/forge_materials.js   （stats / 阶段表 / 词条表）
    TConstruct jar 的 zh_cn lang                          （材料中文名）
    kubejs/assets/fast/lang/zh_cn.json                    （新金属中文名）

用法：
    python tools/gen_patchouli_book.py
"""

import io
import json
import os
import re
import zipfile

KUBEJS = "D:/Minecraft/异界随行诗/.minecraft/versions/otherworld_traveling_poems/kubejs"
JAR = KUBEJS + "/../mods/TConstruct-1.20.1-3.11.2.166.jar"
SCRIPT = KUBEJS + "/server_scripts/tinkering/forge_materials.js"
FAST_LANG = KUBEJS + "/assets/fast/lang/zh_cn.json"
# book.json 必须进 jar（文件系统扫描 mod 容器根目录）
JAR_BOOK_ROOT = ("D:/Minecraft/fast_mod/fast-forge-1.20.1-47.4.0/src/main/resources"
                 "/data/fast/patchouli_books/forge_material")
# 内容走 ResourceManager 的 assets 侧（use_resource_pack），kubejs/assets 已证明可热加载
ASSET_BOOK_ROOT = KUBEJS + "/assets/fast/patchouli_books/forge_material"

PER_PAGE = 8

PERK_NAMES = {
    "successRate": "成功权重",
    "breakRate": "破碎权重",
    "damageRate": "损伤权重",
    "holdRate": "不变权重",
    "greatRate": "大成功权重",
    "breakFlat": "破碎率",
    "damageFlat": "损伤率",
    "holdFlat": "不变率",
    "successFlat": "成功率",
    "greatFlat": "大成功率",
    "protect": "保护次数",
    "strikeSpeed": "敲击速度",
    "formedAttackFlat": "成型后近战",
    "formedAttackPercent": "成型后近战",
    "insightPerStrike": "每锤入神",
    "insightRefund": "入神返还",
}

TIER_NAMES = {"iron": "铁级", "diamond": "钻石级", "netherite": "下界合金级"}

PERCENT_PERKS = {
    "successRate", "breakRate", "damageRate", "holdRate", "greatRate",
    "strikeSpeed", "formedAttackPercent",
}


def fmt_perk(name, value):
    if name not in PERK_NAMES:
        return None
    value = float(value)
    if value == 0:
        return None
    sign = "+" if value > 0 else ""
    if name in PERCENT_PERKS:
        text = "%s%.0f%%" % (sign, value)
    else:
        text = "%s%.0f" % (sign, value)
    return "%s %s" % (PERK_NAMES[name], text)


def fmt_perks(perks):
    parts = [fmt_perk(k, v) for k, v in perks.items()]
    parts = [p for p in parts if p]
    return " · ".join(parts) if parts else "无"


def load_materials():
    """从生成好的 forge_materials.js 里把数据读回来。"""
    text = io.open(SCRIPT, encoding="utf-8").read()

    stats_block = text[text.find("let forgeStats = {"):text.find("let forgeNewMetals")]
    stats = {}
    for m in re.finditer(r'"([a-z_0-9]+)": \{"stats":(\{.*?\})\},?\n', stats_block):
        mid = m.group(1)
        try:
            stats["tconstruct:" + mid] = json.loads('{"stats":' + m.group(2) + "}")["stats"]
        except Exception:
            pass

    new_block = text[text.find("let forgeNewMetals"):text.find("let forgeStageOf")]
    for m in re.finditer(r'id: "(fast:[a-z_]+)".*?stats: \{"stats":(\{.*?\})\},', new_block, re.S):
        try:
            stats[m.group(1)] = json.loads('{"stats":' + m.group(2) + "}")["stats"]
        except Exception:
            pass

    stage_block = text[text.find("let forgeStageOf = {"):text.find("};", text.find("let forgeStageOf = {"))]
    stages = {k: int(v) for k, v in re.findall(r'"([a-z_:]+)": ([123]),', stage_block)}

    def perks_of(name):
        m = re.search(r"let %s = (\{.*?\});" % name, text, re.S)
        return json.loads(m.group(1)) if m else {}

    return stats, stages, perks_of("forgeStagePerks"), perks_of("forgeSecondaryPerks")


def load_names():
    names = {}
    z = zipfile.ZipFile(JAR)
    lang = json.loads(z.read("assets/tconstruct/lang/zh_cn.json").decode("utf-8"))
    for key, value in lang.items():
        if key.startswith("material.tconstruct.") and key.count(".") == 2:
            names["tconstruct:" + key[len("material.tconstruct."):]] = value

    fast = json.loads(io.open(FAST_LANG, encoding="utf-8").read())
    for key, value in fast.items():
        if key.startswith("material.fast.") and key.count(".") == 2:
            names["fast:" + key[len("material.fast."):]] = value
    return names


def text_page(body):
    return {"type": "patchouli:text", "text": body}


def write_book_lang():
    """书的标题/扉页文案走语言键（i18n: true 时 Patchouli 会去查 lang）。"""
    patch = {
        "patchouli.fast.forge_material.name": "锻造材料手册",
        "patchouli.fast.forge_material.landing_text":
            "铸剑纳贡的账本。$(br2)每一块材料在炉里是什么脾气、在砧上又肯让几分，都记在这里。",
    }
    targets = [
        "D:/Minecraft/fast_mod/fast-forge-1.20.1-47.4.0/src/main/resources/assets/fast/lang/zh_cn.json",
        FAST_LANG,
    ]
    for path in targets:
        data = json.loads(io.open(path, encoding="utf-8").read())
        data.update(patch)
        io.open(path, "w", encoding="utf-8", newline="\n").write(
            json.dumps(data, ensure_ascii=False, indent=2) + "\n")


def build():
    stats, stages, main_perks, sub_perks = load_materials()
    names = load_names()

    stage_materials = {1: [], 2: [], 3: []}
    for mid, stage in stages.items():
        if mid in stats:
            stage_materials[stage].append(mid)

    # 按同一阶段内的攻击力降序，强材料在前
    for stage in stage_materials:
        stage_materials[stage].sort(key=lambda mid: -float(stats[mid].get("tconstruct:head", {}).get("melee_attack", 0)))

    if not os.path.isdir(JAR_BOOK_ROOT):
        os.makedirs(JAR_BOOK_ROOT)

    book = {
        "name": "patchouli.fast.forge_material.name",
        "landing_text": "patchouli.fast.forge_material.landing_text",
        "version": 1,
        "creative_tab": "fast:maid_travel_camera",
        "model": "patchouli:book_brown",
        "show_progress": False,
        # i18n: 内容按 <lang>/ 分目录；use_resource_pack: 从 assets 读而不是 jar 内的 data
        "i18n": True,
        "use_resource_pack": True,
    }
    io.open(os.path.join(JAR_BOOK_ROOT, "book.json"), "w", encoding="utf-8", newline="\n").write(
        json.dumps(book, ensure_ascii=False, indent=2) + "\n")

    lang_root = os.path.join(ASSET_BOOK_ROOT, "zh_cn")
    for sub in ("categories", "entries/materials"):
        folder = os.path.join(lang_root, sub)
        if not os.path.isdir(folder):
            os.makedirs(folder)

    category = {
        "name": "材料图鉴",
        "description": "按副本阶段划分的全部匠魂材料：主材料（头/刃/甲片）与副材料（手柄/绑定/握把）各自的锻造数值。",
        "icon": "tconstruct:seared_melter",
        "sortnum": 0,
    }
    io.open(os.path.join(lang_root, "categories/materials.json"), "w", encoding="utf-8", newline="\n").write(
        json.dumps(category, ensure_ascii=False, indent=2) + "\n")

    overview_pages = [
        text_page("$(l)锻造等级$()$(br)"
                  "胚在铁砧上每挨一锤，都可能涨一级。等级直接换算成武器自己的攻击力："
                  "$(br)$(li)每级 $(l)+5%$() 武器本身的近战伤害"
                  "$(br)$(li)成型后落成匠魂词条「锻造等级」，显示为 $(l)+N$()"
                  "$(br2)也就是说：50 攻的武器锻到 13 级，面板就是 82.5。"),
        text_page("$(l)五种结果$()$(br)"
                  "$(li)$(c)$(l)破碎$()：胚当场碎掉"
                  "$(br)$(li)$(6)损伤$()：等级 −1"
                  "$(br)$(li)$(8)不变$()：什么都没发生"
                  "$(br)$(li)$(a)成功$()：等级 +1"
                  "$(br)$(li)$(6)$(l)大成功$()：等级 +2"
                  "$(br2)等级越高，破碎的风险越高。想稳，就得挑「好锻」的材料。"),
        text_page("$(l)入神$()$(br)"
                  "每锤攒 1 点充能，满 10 点由下一锤进入入神。$(br)"
                  "入神 4 秒内：破碎率清零、敲击速度翻倍。$(br2)"
                  "$(l)主材料 vs 副材料$()$(br)"
                  "同一块材料，装在「头/刃/甲片」上是主材料词条，"
                  "装在手柄/绑定/握把上是副材料词条 —— 后者通常弱一些，"
                  "但阶段越高差距越小，灾变锭做手柄也能给到 +20% 成功。"),
    ]
    overview = {
        "name": "锻造是怎么算的",
        "icon": "fast:blank",
        "category": "fast:materials",
        "sortnum": 0,
        "pages": overview_pages,
    }
    io.open(os.path.join(lang_root, "entries/materials/overview.json"), "w", encoding="utf-8", newline="\n").write(
        json.dumps(overview, ensure_ascii=False, indent=2) + "\n")

    icons = {1: "minecraft:stone_pickaxe", 2: "minecraft:iron_pickaxe", 3: "cataclysm:ignitium_ingot"}
    titles = {1: "一阶段材料", 2: "二阶段材料", 3: "三阶段材料"}

    total = 0
    for stage in (1, 2, 3):
        chunk = stage_materials[stage]
        # 同一条材料只要阶段相同，主/副词条就完全一样 —— 每页开头写一次，别每条重复一遍
        header = ("$(l)%s$()$(br)$(2)主材料（头/刃/甲片）：%s$()$(br)"
                  "$(3)副材料（手柄/绑定/握把）：%s$()$(br2)"
                  % (titles[stage], fmt_perks(main_perks.get(str(stage), {})),
                     fmt_perks(sub_perks.get(str(stage), {}))))
        pages = []
        for start in range(0, len(chunk), PER_PAGE):
            lines = []
            for mid in chunk[start:start + PER_PAGE]:
                head = stats[mid].get("tconstruct:head", {})
                name = names.get(mid, mid)
                if not head or "durability" not in head:
                    # 竹/仙人掌这类只有绑定/手柄 stat，做不了头
                    lines.append("$(l)%s$()  $(8)只能做副件$()" % name)
                    continue
                attack = head.get("melee_attack", 0)
                durability = head.get("durability", 0)
                tier = str(head.get("mining_tier", "")).replace("minecraft:", "")
                lines.append("$(l)%s$()  攻 %.0f · 耐 %s · %s"
                             % (name, float(attack), durability, TIER_NAMES.get(tier, tier)))
            pages.append(text_page(header + "$(br)".join(lines)))

        entry = {
            "name": titles[stage],
            "icon": icons[stage],
            "category": "fast:materials",
            "sortnum": stage,
            "pages": pages,
        }
        path = os.path.join(lang_root, "entries/materials/stage%d.json" % stage)
        io.open(path, "w", encoding="utf-8", newline="\n").write(
            json.dumps(entry, ensure_ascii=False, indent=2) + "\n")
        total += len(pages)
        print("  %s: %d 条材料 / %d 页" % (titles[stage], len(chunk), len(pages)))

    write_book_lang()
    print("book.json -> %s" % JAR_BOOK_ROOT)
    print("内容     -> %s（%d 页）" % (ASSET_BOOK_ROOT, total + len(overview_pages)))


if __name__ == "__main__":
    build()
