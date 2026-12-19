"""当铺价表生成器：农夫乐事 / 果园乐事 / 水产乐事 / 森罗物语。

规则（2026-12-14 重定价，与用户确认）：
  1) 锚点 = 采集 / 掉落 / 种植 / 不可推导的物品，人工定价，脚本永不覆盖。
     判定：不在食物集合里，或没有任何配方，或 categories.items 标了「食物原料」，
     或在 manualFoods 清单里。价一律从 data.json#basePrices 读。
  2) 成品单价 = round(原料净价 ÷ 产量 × 1.25)，不低于最贵单个原料，普通食品封顶 100。
     净价要扣容器返还：奶桶 / 水瓶 / 蜜瓶里的空桶空瓶会还回来，不能重复计成本。
  3) 12 是建议下限，不是硬下限：只在 12 ≤ 原料净价 × 2.5 ÷ 产量 时生效；
     否则按 2.5 倍定价并标 LOW —— 代表这道菜理论上能被自动化套利，等人工判断。
  4) 切片 / 盘装 = floor(整盘价 ÷ 份数)，无条件覆盖。
     Java 侧不会按份数除，所以切片价必须直接写进 data.json。
  5) 防套利（每次收敛后强制拉平）：
       · 单原料切割 / 研磨：子件 × 产量 ≤ 父价
       · 1:1 双向转换：两边同价（海带 ↔ 干海带、皮革 ↔ 腐肉、新茶 ↔ 干茶）
       · 块 ↔ 锭 / 碎片：按合成比例对齐（9 煤 = 1 煤块，4 紫水晶 = 1 块……）
  6) 主链优先级：烹饪（锅 / 灶 / 蒸 / 茶壶 / 晾晒）> 合成 > 分解（切板 / 研磨）。
     熟五花肉只走「生五花肉 → 熟五花肉」的锅，不会被「熟猪排切 3 份」拉低。
  7) 带流体的配方（Create 灌注 / 混合）跳过：游戏内 Java 公式同样算不了流体。

用法：
  python tools/pawnshop_pricechart.py             # 诊断：算出值 vs data.json 现值
  python tools/pawnshop_pricechart.py --write     # 把产物新价写回 data.json#basePrices
  python tools/pawnshop_pricechart.py --dump a.tsv
"""

import argparse
import io
import json
import math
import os
import zipfile

modsDir = r"D:/Minecraft/异界随行诗/.minecraft/versions/otherworld_traveling_poems/mods"
versionJar = r"D:/Minecraft/异界随行诗/.minecraft/versions/otherworld_traveling_poems/otherworld_traveling_poems.jar"
langPack = r"D:/Minecraft/异界随行诗/.minecraft/versions/otherworld_traveling_poems/resourcepacks/Minecraft-Mod-Language-Modpack-Converted-1.20.1.zip"
forgeJar = r"D:/Minecraft/异界随行诗/.minecraft/libraries/net/minecraftforge/forge/1.20.1-47.4.29/forge-1.20.1-47.4.29-universal.jar"
kubejsData = r"D:/Minecraft/异界随行诗/.minecraft/versions/otherworld_traveling_poems/kubejs/data"
dataJson = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
                        "src/main/resources/data/fast/pawnshop/data.json")

targetJars = {
    "farmersdelight": "farmersdelight-",
    "fruitsdelight": "fruitsdelight-",
    "aquaculturedelight": "aquaculturedelight-",
    "kaleidoscope_cookery": "kaleidoscopecookery-",
}

# 成品溢价：原料净成本 × 1.25
multiplier = 1.25
# 普通食品封顶；明确稀有 / 特殊物品走 manualFoods 单独锚定
foodCeiling = 100
# 建议下限：12 星银一份菜。只有不超过 2.5 倍成本时才允许生效
suggestedFloor = 12
# 加工料（食物原料类产物，如面团 / 面皮）的下限
ingredientFloor = 8
# 风险线：成品价 / 原料净成本 超过这个倍数就标 LOW，等人工确认是否可套利
riskRatio = 2.5

# 配方优先级：数字越小越优先。熟食走烹饪，切板/研磨只在前两者都算不出时才兜底。
recipePriority = {
    "minecraft:smelting": 1,
    "minecraft:smoking": 1,
    "minecraft:campfire_cooking": 1,
    "minecraft:blasting": 1,
    "farmersdelight:cooking": 1,
    "farmersdelight:dough": 1,
    "kaleidoscope_cookery:pot": 1,
    "kaleidoscope_cookery:flex_pot": 1,
    "kaleidoscope_cookery:stockpot": 1,
    "kaleidoscope_cookery:flex_stockpot": 1,
    "kaleidoscope_cookery:steamer": 1,
    "kaleidoscope_cookery:teapot": 1,
    "kaleidoscope_cookery:bamboo_tray": 1,
    "kaleidoscope_cookery:rice_bowl": 1,
    "minecraft:crafting_shaped": 2,
    "minecraft:crafting_shapeless": 2,
    "fruitsdelight:jelly_craft_shapeless": 2,
    "create:compacting": 2,
    "create:mixing": 2,
    "farmersdelight:cutting": 3,
    "kaleidoscope_cookery:chopping_board": 3,
    "kaleidoscope_cookery:millstone": 3,
    "create:cutting": 3,
    "create:milling": 3,
}

# 分解类配方：子件价必须 ≤ 父价 ÷ 产量，否则「买整只 → 切开卖」套利
splitKinds = ("farmersdelight:cutting", "create:cutting",
              "kaleidoscope_cookery:chopping_board", "kaleidoscope_cookery:millstone",
              "create:milling")

fluidKeys = ("fluid", "fluidTag")

# 会被返还的空容器：配方里的内容物按「净值」计入成本，不算整桶价
containerReturns = {
    "minecraft:milk_bucket": ("minecraft:bucket", 1),
    "minecraft:water_bucket": ("minecraft:bucket", 1),
    "minecraft:honey_bottle": ("minecraft:glass_bottle", 1),
    "minecraft:dragon_breath": ("minecraft:glass_bottle", 1),
}

# 成品容器（farmersdelight:cooking 的 container / 森罗的 carrier）：
# 碗和玻璃瓶会被汤 / 茶吃掉，算成本；桶是返还的，不算。
consumedVessels = {"minecraft:bowl", "minecraft:glass_bottle"}

# 块 ↔ 锭 / 碎片 / 原料 的合成比例：拆开卖和合成卖必须等价
ratioPairs = [
    ("minecraft:coal_block", "minecraft:coal", 9),
    ("minecraft:lapis_block", "minecraft:lapis_lazuli", 4),
    ("minecraft:redstone_block", "minecraft:redstone", 9),
    ("minecraft:quartz_block", "minecraft:quartz", 4),
    ("minecraft:amethyst_block", "minecraft:amethyst_shard", 4),
    ("minecraft:iron_block", "minecraft:iron_ingot", 9),
    ("minecraft:gold_block", "minecraft:gold_ingot", 9),
    ("minecraft:copper_block", "minecraft:copper_ingot", 9),
    ("minecraft:diamond_block", "minecraft:diamond", 9),
    ("minecraft:emerald_block", "minecraft:emerald", 9),
    ("minecraft:netherite_block", "minecraft:netherite_ingot", 9),
    ("minecraft:white_wool", "minecraft:string", 4),
    ("kaleidoscope_cookery:rice_panicle", "kaleidoscope_cookery:rice", 3),
]

# 食物判定：这些 tag 是各模组自己声明的「正餐 / 零食 / 饮品 / 果酱 / 宴席」，
# 比按物品名猜可靠。不在集合里的产物一律不写价，免得椅子、木箱混进当铺货池。
foodTags = [
    "farmersdelight:meals",
    "farmersdelight:snacks",
    "farmersdelight:drinks",
    "kaleidoscope_cookery:meals",
    "kaleidoscope_cookery:feasts",
    "kaleidoscope_cookery:tea_bags",
    "kaleidoscope_cookery:caterpillars",
    "kaleidoscope_cookery:oil",
    "fruitsdelight:jello",
    "fruitsdelight:jelly",
    "fruitsdelight:juice",
    "fruitsdelight:allow_jelly",
    "forge:jams",
]

# 原版能直接吃 / 当食材的东西（1.20.1）。mod 菜谱里当原料用，当铺也该收。
vanillaFoods = [
    "minecraft:apple", "minecraft:baked_potato", "minecraft:beetroot", "minecraft:beetroot_soup",
    "minecraft:bread", "minecraft:carrot", "minecraft:chorus_fruit", "minecraft:cooked_beef",
    "minecraft:cooked_chicken", "minecraft:cooked_cod", "minecraft:cooked_mutton",
    "minecraft:cooked_porkchop", "minecraft:cooked_rabbit", "minecraft:cooked_salmon",
    "minecraft:cookie", "minecraft:dried_kelp", "minecraft:golden_apple", "minecraft:golden_carrot",
    "minecraft:honey_bottle", "minecraft:melon_slice", "minecraft:mushroom_stew",
    "minecraft:poisonous_potato", "minecraft:potato", "minecraft:pufferfish", "minecraft:pumpkin_pie",
    "minecraft:rabbit", "minecraft:rabbit_stew", "minecraft:rotten_flesh", "minecraft:salmon",
    "minecraft:spider_eye", "minecraft:sugar", "minecraft:sweet_berries", "minecraft:tropical_fish",
    "minecraft:cake", "minecraft:cod", "minecraft:glow_berries", "minecraft:milk_bucket",
    "minecraft:egg", "minecraft:wheat", "minecraft:sugar_cane", "minecraft:cocoa_beans",
    "minecraft:pumpkin", "minecraft:melon", "minecraft:brown_mushroom", "minecraft:red_mushroom",
    "minecraft:kelp", "minecraft:suspicious_stew",
]

# 采集物补价：只给 data.json 里还没有的新模组物品兜底，已有的锚点一律以 data.json 为准。
extraAnchors = {
    "fruitsdelight:bayberry": 3,
    "fruitsdelight:blueberry": 3,
    "fruitsdelight:cranberry": 3,
    "fruitsdelight:fig": 3,
    "fruitsdelight:kiwi": 3,
    "fruitsdelight:lychee": 3,
    "fruitsdelight:mango": 3,
    "fruitsdelight:mangosteen": 3,
    "fruitsdelight:peach": 3,
    "fruitsdelight:pear": 3,
    "fruitsdelight:persimmon": 3,
    "kaleidoscope_cookery:lettuce": 3,
    "kaleidoscope_cookery:tomato": 3,
    "kaleidoscope_cookery:oil": 4,
    "kaleidoscope_cookery:caterpillar": 3,
    "kaleidoscope_cookery:rice": 3,
    "kaleidoscope_cookery:rice_panicle": 9,
    "aquaculture:algae": 3,
    "aquaculturedelight:small_turtle_meat": 4,
    "farmersdelight:wild_cabbages": 3,
    "farmersdelight:wild_tomatoes": 3,
    "minecraft:poisonous_potato": 3,
}

# 有配方但要人工锚定的食物（茶按 1 包 = 12 杯折算；拼盘没有统一份数；两道特殊菜单独定）。
manualFoods = {
    # 茶饮：TeapotRecipe 一次投 1 包、assemble 出 12 杯，茶包不返还
    "kaleidoscope_cookery:oolong": 12,
    "kaleidoscope_cookery:biluochun": 11,
    "kaleidoscope_cookery:butter_tea": 9,
    "kaleidoscope_cookery:barley_tea": 8,
    "kaleidoscope_cookery:sakura_fubuki": 8,
    "kaleidoscope_cookery:clay_pot_milk_tea": 53,
    "kaleidoscope_cookery:tieguanyin": 8,
    "kaleidoscope_cookery:flower_tea": 12,
    # 特殊菜
    "kaleidoscope_cookery:golden_salad": 150,
    "kaleidoscope_cookery:sweet_and_sour_ender_pearls": 200,
    # 拼盘：8 份是三种卷混装，没有统一单价，只给整盘
    "farmersdelight:rice_roll_medley_block": 100,
    "aquaculturedelight:fish_roll_medley": 100,
    "kaleidoscope_cookery:cold_cut_ham_slices": 41,
}

# 方块食物：方块本身不能吃，要取份/切片才得到食物物品
# 份数与盘装物品全部来自模组源码（FeastBlock#getMaxServings / PieBlock#getMaxBites）
servingBlocks = {
    "farmersdelight:honey_glazed_ham_block": ("farmersdelight:honey_glazed_ham", 4),
    "farmersdelight:roast_chicken_block": ("farmersdelight:roast_chicken", 4),
    "farmersdelight:shepherds_pie_block": ("farmersdelight:shepherds_pie", 4),
    "farmersdelight:stuffed_pumpkin_block": ("farmersdelight:stuffed_pumpkin", 4),
    "farmersdelight:gleaming_salad_block": ("farmersdelight:gleaming_salad", 4),
    "farmersdelight:apple_pie": ("farmersdelight:apple_pie_slice", 4),
    "farmersdelight:chocolate_pie": ("farmersdelight:chocolate_pie_slice", 4),
    "farmersdelight:pumpkin_pie": ("farmersdelight:pumpkin_pie_slice", 4),
    "farmersdelight:sweet_berry_cheesecake": ("farmersdelight:sweet_berry_cheesecake_slice", 4),
    "create_central_kitchen:cherry_pie": ("create_central_kitchen:cherry_pie_slice", 4),
    "create_central_kitchen:mulberry_pie": ("create_central_kitchen:mulberry_pie_slice", 4),
    "create_central_kitchen:pumpkin_pie": ("create_central_kitchen:pumpkin_pie_slice", 4),
    "create_central_kitchen:truffle_pie": ("create_central_kitchen:truffle_pie_slice", 4),
    "fruitsdelight:pineapple_fried_rice": ("fruitsdelight:bowl_of_pineapple_fried_rice", 4),
    "fruitsdelight:fig_pudding": ("fruitsdelight:fig_pudding_slice", 4),
}

# 没有自己配方的方块食物：同一道菜的原版价就是它的整盘价
servingAnchor = {
    "farmersdelight:pumpkin_pie": "minecraft:pumpkin_pie",
    "create_central_kitchen:pumpkin_pie": "minecraft:pumpkin_pie",
}

# 整块就是一份的方块食物（不可食用，但方块本身就是端上桌的那一份），不拆份
blockFoodItems = [
    "createaddition:chocolate_cake",
    "createaddition:honey_cake",
    "tconstruct:blood_cake",
    "tconstruct:earth_cake",
    "tconstruct:ender_cake",
    "tconstruct:ichor_cake",
    "tconstruct:magma_cake",
    "tconstruct:sky_cake",
    "irons_spellbooks:cooked_ice_spider_egg",
]

# 只在算价时临时用的价：容器 / 杂料本身不进 data.json，但菜谱要用。
# 有真锚点的一律以 data.json 为准（这里只是 setdefault 兜底）。
scratchPrices = {
    "minecraft:glass_bottle": 1,
    "minecraft:bowl": 1,
    "minecraft:bucket": 4,
    "minecraft:paper": 1,
    "minecraft:flint": 1,
    "minecraft:brick": 1,
    "minecraft:stick": 1,
    "minecraft:nautilus_shell": 12,
    "minecraft:dragon_breath": 30,
    "minecraft:pink_petals": 1,
    "minecraft:wheat_seeds": 1,
    "minecraft:ink_sac": 2,
    "minecraft:snowball": 1,
    "minecraft:cactus": 1,
    "minecraft:sea_pickle": 2,
    "minecraft:lily_pad": 1,
}


def findJars():
    jars = {}
    for name in os.listdir(modsDir):
        if not name.lower().endswith(".jar"):
            continue
        low = name.lower()
        for mod, keyword in targetJars.items():
            if keyword in low:
                jars[mod] = os.path.join(modsDir, name)
    missing = set(targetJars) - set(jars)
    if missing:
        raise SystemExit(f"找不到模组 jar：{sorted(missing)}")
    return jars


def recipeIdOf(entry):
    if "/recipes/" not in entry:
        return entry
    head, tail = entry.split("/recipes/", 1)
    namespace = head.rstrip("/").split("/")[-1].split("!")[-1]
    return namespace + ":" + tail[:-5]


def ingredientOf(raw):
    if not isinstance(raw, dict):
        return None
    if any(key in raw for key in fluidKeys):
        return "fluid"
    if "item" in raw:
        return {"item": raw["item"]}
    if "tag" in raw:
        return {"tag": raw["tag"]}
    if "items" in raw:
        return {"items": list(raw["items"])}
    if "children" in raw:
        return {"children": list(raw["children"])}
    return None


def resultOf(raw):
    if isinstance(raw, str):
        return {"item": raw, "count": 1}
    if not isinstance(raw, dict):
        return None
    if "item" in raw:
        return {"item": raw["item"], "count": int(raw.get("count", 1))}
    return None


def resultsOf(raw):
    if isinstance(raw, list):
        return [resultOf(item) for item in raw]
    one = resultOf(raw)
    return [one] if one else []


def parseRecipe(kind, body, entry):
    priority = recipePriority.get(kind)
    if priority is None:
        return None

    raws = []
    results = []
    if kind == "minecraft:crafting_shaped":
        key = body.get("key", {})
        for line in body.get("pattern", []):
            for char in line:
                if char != " " and char in key:
                    raws.append(key[char])
        results = resultsOf(body.get("result"))
    elif kind in ("minecraft:crafting_shapeless", "fruitsdelight:jelly_craft_shapeless",
                  "kaleidoscope_cookery:pot",
                  "kaleidoscope_cookery:flex_pot", "kaleidoscope_cookery:stockpot",
                  "kaleidoscope_cookery:flex_stockpot", "create:mixing",
                  "create:compacting"):
        raws = list(body.get("ingredients", []))
        carrier = body.get("carrier")
        if isinstance(carrier, dict) and carrier.get("item") not in containerReturns:
            raws.append(carrier)
        results = resultsOf(body.get("result") if "result" in body else body.get("results"))
    elif kind == "farmersdelight:cooking":
        raws = list(body.get("ingredients", []))
        # 锅菜有两套容器字段：森罗用 carrier，农夫乐事用 container。
        # 碗 / 玻璃瓶会被成品吃掉，算成本；桶里的东西用完桶还回来，不算。
        for key in ("carrier", "container"):
            vessel = body.get(key)
            if not isinstance(vessel, dict):
                continue
            if vessel.get("item") in containerReturns:
                continue
            raws.append(vessel)
        results = resultsOf(body.get("result") if "result" in body else body.get("results"))
    elif kind in ("minecraft:smelting", "minecraft:smoking", "minecraft:campfire_cooking",
                  "minecraft:blasting", "farmersdelight:dough",
                  "kaleidoscope_cookery:steamer", "kaleidoscope_cookery:teapot",
                  "kaleidoscope_cookery:bamboo_tray", "kaleidoscope_cookery:rice_bowl"):
        raws = [body.get("ingredient")]
        results = resultsOf(body.get("result"))
    elif kind == "farmersdelight:cutting":
        raws = list(body.get("ingredients", []))
        results = resultsOf(body.get("result"))
    elif kind in ("kaleidoscope_cookery:chopping_board", "kaleidoscope_cookery:millstone",
                  "create:cutting", "create:milling"):
        raws = [body.get("ingredient")] if "ingredient" in body else list(body.get("ingredients", []))
        results = resultsOf(body.get("result") if "result" in body else body.get("results"))
    else:
        return None

    ingredients = []
    for raw in raws:
        parsed = ingredientOf(raw)
        if parsed == "fluid":
            return None
        if parsed is None:
            return None
        ingredients.append(parsed)

    out = next((item for item in results if item), None)
    if not out or not ingredients:
        return None

    return {
        "id": recipeIdOf(entry),
        "kind": kind,
        "priority": priority,
        "ingredients": ingredients,
        "output": out["item"],
        "count": max(1, out["count"]),
    }


def collect(body, entry, recipes):
    if isinstance(body, list):
        for item in body:
            collect(item, entry, recipes)
        return
    if not isinstance(body, dict):
        return
    if body.get("type") == "forge:conditional":
        for wrapper in body.get("recipes", []):
            collect(wrapper.get("recipe", {}), entry, recipes)
        return
    parsed = parseRecipe(body.get("type", ""), body, entry)
    if parsed is not None:
        recipes.setdefault(parsed["output"], []).append(parsed)


def loadRecipes():
    """全量配方：所有模组 + 原版 + KubeJS 覆写，同 id 后者覆盖前者。"""
    sources = []
    for name in sorted(os.listdir(modsDir)):
        if name.lower().endswith(".jar"):
            sources.append(os.path.join(modsDir, name))
    sources.append(versionJar)

    recipes = {}
    for path in sources:
        try:
            archive = zipfile.ZipFile(path)
        except Exception:
            continue
        with archive:
            for entry in archive.namelist():
                if not entry.endswith(".json") or "/recipes/" not in entry:
                    continue
                if "/advancements/" in entry:
                    continue
                try:
                    body = json.loads(archive.read(entry))
                except Exception:
                    continue
                collect(body, path + "!" + entry, recipes)

    for root, _dirs, files in os.walk(kubejsData):
        for name in files:
            if not name.endswith(".json"):
                continue
            path = os.path.join(root, name)
            if "/recipes/" not in path.replace(os.sep, "/"):
                continue
            try:
                with io.open(path, encoding="utf-8") as handle:
                    body = json.load(handle)
            except Exception:
                continue
            collect(body, path.replace(os.sep, "/"), recipes)

    merged = {}
    for output, list_ in recipes.items():
        byId = {one["id"]: one for one in list_}
        merged[output] = list(byId.values())
    return merged


def tagValues(body):
    out = []
    for value in body.get("values", []):
        if isinstance(value, dict):
            value = value.get("id", "")
        if value:
            out.append(value)
    return out


def loadTags(wanted):
    tags = {}

    def take(entry, body):
        if "/tags/items/" not in entry:
            return
        head, tail = entry.split("/tags/items/", 1)
        namespace = head.rstrip("/").split("/")[-1]
        tag = namespace + ":" + tail[:-5]
        if tag in wanted:
            tags.setdefault(tag, set()).update(tagValues(body))

    for name in os.listdir(modsDir):
        if not name.lower().endswith(".jar"):
            continue
        try:
            archive = zipfile.ZipFile(os.path.join(modsDir, name))
        except Exception:
            continue
        with archive:
            for entry in archive.namelist():
                if not entry.endswith(".json") or "/tags/items/" not in entry:
                    continue
                try:
                    body = json.loads(archive.read(entry))
                except Exception:
                    continue
                take(entry, body)

    for path in (forgeJar, versionJar):
        try:
            archive = zipfile.ZipFile(path)
        except Exception:
            continue
        with archive:
            for entry in archive.namelist():
                if not entry.endswith(".json") or "/tags/items/" not in entry:
                    continue
                try:
                    body = json.loads(archive.read(entry))
                except Exception:
                    continue
                take(entry, body)

    for root, _dirs, files in os.walk(kubejsData):
        for name in files:
            if not name.endswith(".json"):
                continue
            path = os.path.join(root, name)
            normalized = path.replace(os.sep, "/")
            if "/tags/items/" not in normalized:
                continue
            try:
                with io.open(path, encoding="utf-8") as handle:
                    body = json.load(handle)
            except Exception:
                continue
            take(normalized, body)
    return tags


def expandTag(tag, tags, depth=0):
    if depth > 8:
        return []
    out = []
    for value in tags.get(tag, ()):
        if value.startswith("#"):
            out.extend(expandTag(value[1:], tags, depth + 1))
        elif not value.startswith("!"):
            out.append(value)
    return out


def resolveAllTags(recipes):
    wanted = set()
    for list_ in recipes.values():
        for recipe in list_:
            for ingredient in recipe["ingredients"]:
                if "tag" in ingredient:
                    wanted.add(ingredient["tag"])
    for tag in foodTags:
        wanted.add(tag)

    tags = {}
    for _round in range(6):
        tags = loadTags(wanted)
        grown = False
        for values in tags.values():
            for value in values:
                if value.startswith("#") and value[1:] not in wanted:
                    wanted.add(value[1:])
                    grown = True
        if not grown:
            break
    return tags


def loadData():
    with io.open(dataJson, encoding="utf-8") as handle:
        return json.load(handle)


def loadCategories(data):
    cats = data.get("categories", {})
    return cats.get("items", {}), cats.get("tags", {})


def optionPrice(option, prices, tags):
    if "item" in option:
        return prices.get(option["item"])
    if "items" in option:
        values = [prices.get(i) for i in option["items"]]
        values = [v for v in values if v]
        return min(values) if values else None
    if "children" in option:
        values = []
        for child in option["children"]:
            parsed = ingredientOf(child)
            if parsed and parsed != "fluid":
                values.append(optionPrice(parsed, prices, tags))
        values = [v for v in values if v]
        return min(values) if values else None
    if "tag" in option:
        values = [prices.get(i) for i in expandTag(option["tag"], tags)]
        values = [v for v in values if v]
        return min(values) if values else None
    return None


def ingredientNetPrice(option, prices, tags):
    """原料净价：容器里的东西扣掉会返还的空容器（奶桶 → 桶）。"""
    value = optionPrice(option, prices, tags)
    if value is None:
        return None
    if "item" in option and option["item"] in containerReturns:
        vessel, count = containerReturns[option["item"]]
        back = prices.get(vessel)
        if back:
            value = max(1, value - back * count)
    return value


def mentionsSelf(ingredient, output):
    """配方里出现产物自己就是循环配方（果冻块 ↔ 果冻），算价时跳过。"""
    if "item" in ingredient:
        return ingredient["item"] == output
    if "items" in ingredient:
        return output in ingredient["items"]
    if "children" in ingredient:
        return any(mentionsSelf(child, output) for child in ingredient["children"]
                   if isinstance(child, dict))
    return False


def unitPrices(output, list_, prices, tags):
    """同一产物的所有配方，按优先级取最便宜的一档。返回 [(单价, 产量, 最贵原料, 配方)]。"""
    out = []
    for priority in sorted({recipe["priority"] for recipe in list_}):
        tier = []
        for recipe in list_:
            if recipe["priority"] != priority:
                continue
            if any(mentionsSelf(ingredient, output) for ingredient in recipe["ingredients"]):
                continue
            total = 0
            worst = 0
            ok = True
            for ingredient in recipe["ingredients"]:
                value = ingredientNetPrice(ingredient, prices, tags)
                if value is None:
                    ok = False
                    break
                total += value
                worst = max(worst, value)
            if not ok or total <= 0:
                continue
            yield_ = max(1, recipe["count"])
            tier.append((total / yield_, yield_, worst, recipe))
        if tier:
            out = tier
            break
    return out


def shapePrice(net, yield_, worst, isIngredient):
    """按确认过的规则算成品单价。返回 (价格, 是否触发 LOW 风险标记)。"""
    base = max(net * multiplier, worst)
    # 12 / 8 是建议下限：12 超过 2.5 倍成本时不强推，直接按风险线定价
    cap = net * riskRatio
    floor = min(ingredientFloor if isIngredient else suggestedFloor, cap)
    value = max(base, floor)
    value = min(value, foodCeiling)
    price = max(1, int(math.floor(value + 0.5)))
    low = price > net * riskRatio + 1e-6
    return price, low


def solve(prices, recipes, tags, anchorIds, foodSet, itemsCats):
    """锚点锁死，其余食物产物按主链配方反复松弛到稳定（只降不升）。"""
    targets = [item for item in recipes
               if item in foodSet and item not in anchorIds
               and item not in servingBlocks and item not in servingAnchor]
    for item in targets:
        prices[item] = 10 ** 6

    lowRisk = set()
    rounds = 0
    while rounds < 48:
        rounds += 1
        changed = False
        for output in targets:
            isIngredient = "食物原料" in itemsCats.get(output, [])
            for net, yield_, worst, _recipe in unitPrices(output, recipes[output], prices, tags):
                value, low = shapePrice(net, yield_, worst, isIngredient)
                if value < prices[output]:
                    prices[output] = value
                    changed = True
                    if low:
                        lowRisk.add(output)
                    else:
                        lowRisk.discard(output)
        changed |= enforceArbitrage(prices, recipes, tags)
        if not changed:
            break
    return targets, lowRisk, rounds


def enforceArbitrage(prices, recipes, tags):
    """切割封顶 + 1:1 双向同价 + 块锭比例对齐。返回是否有改动。"""
    changed = False

    for child, list_ in recipes.items():
        for recipe in list_:
            if recipe["kind"] not in splitKinds:
                continue
            if len(recipe["ingredients"]) != 1 or recipe["count"] <= 1:
                continue
            ingredient = recipe["ingredients"][0]
            parents = []
            if "item" in ingredient:
                parents = [ingredient["item"]]
            elif "tag" in ingredient:
                parents = expandTag(ingredient["tag"], tags)
            elif "items" in ingredient:
                parents = ingredient["items"]
            if len(parents) != 1:
                continue
            parent = parents[0]
            if parent not in prices or child not in prices:
                continue
            cap = max(1, prices[parent] // recipe["count"])
            if prices[child] > cap:
                prices[child] = cap
                changed = True

    edges = {}
    for child, list_ in recipes.items():
        for recipe in list_:
            if recipe["count"] != 1 or len(recipe["ingredients"]) != 1:
                continue
            ingredient = recipe["ingredients"][0]
            parents = []
            if "item" in ingredient:
                parents = [ingredient["item"]]
            elif "tag" in ingredient:
                parents = expandTag(ingredient["tag"], tags)
            elif "items" in ingredient:
                parents = ingredient["items"]
            if len(parents) == 1:
                edges.setdefault(parents[0], set()).add(child)
    for a, targets in edges.items():
        for b in targets:
            if a in edges.get(b, ()) and a < b:
                if a in prices and b in prices:
                    low = min(prices[a], prices[b])
                    if prices[a] != low:
                        prices[a] = low
                        changed = True
                    if prices[b] != low:
                        prices[b] = low
                        changed = True

    for block, unit, count in ratioPairs:
        if block not in prices or unit not in prices:
            continue
        want = prices[unit] * count
        if prices[block] != want:
            prices[block] = want
            changed = True

    return changed


def applyServing(prices):
    """整盘价 → 切片价，floor 除法，无条件覆盖（Java 不会除）。"""
    derived = {}
    for block, source in servingAnchor.items():
        if prices.get(block, 0) <= 0 and prices.get(source, 0) > 0:
            prices[block] = prices[source]
    for block, (serving, count) in servingBlocks.items():
        whole = prices.get(block, 0)
        if whole > 0:
            prices[serving] = max(1, whole // count)
            derived[serving] = block
    return derived


def buildFoodSet(data, tags, recipes):
    foods = set()
    for tag in foodTags:
        foods.update(expandTag(tag, tags))
    foods.update(item for item in recipes if item.startswith("aquaculturedelight:"))
    foods.discard("aquaculturedelight:neptunium_knife")
    foods.update(vanillaFoods)
    itemsCats, _tagCats = loadCategories(data)
    foods.update(item for item, cats in itemsCats.items() if "食物原料" in cats)
    foods.update(extraAnchors)
    foods.update(servingBlocks)
    foods.update(serving for serving, _count in servingBlocks.values())
    foods.update(blockFoodItems)
    foods.update(manualFoods)
    # 烹饪产物一定是吃的：熟培根、熟鸡肉丁这类既不在 meals tag，也没进品类表，只能靠配方认。
    foods.update(item for item, list_ in recipes.items()
                 if item.split(":")[0] in targetJars
                 and any(one["priority"] == 1 for one in list_))
    return foods


def anchorSet(data, prices, recipes, foodSet, itemsCats):
    """锚点：data.json#anchorItems 显式列出的（人工定价），加上 manualFoods。

    早期 data.json 没有 anchorItems，退回规则判定：非食物 / 无配方 / 品类标了食物原料 /
    在 manualFoods 里。规则只够兜底 —— categories.items 只覆盖了一百多条，靠它认锚点会漏。
    """
    listed = set(data.get("anchorItems") or ())
    if listed:
        return {item for item in prices if item in listed or item in manualFoods}
    anchors = set()
    for item in prices:
        if item not in foodSet:
            anchors.add(item)
        elif item not in recipes:
            anchors.add(item)
        elif "食物原料" in itemsCats.get(item, []):
            anchors.add(item)
        elif item in manualFoods:
            anchors.add(item)
    return anchors


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--write", action="store_true")
    parser.add_argument("--dump", default="")
    args = parser.parse_args()

    recipes = loadRecipes()
    tags = resolveAllTags(recipes)
    data = loadData()
    anchors = {k: int(v) for k, v in data.get("basePrices", {}).items() if not k.startswith("_")}
    itemsCats, _tagCats = loadCategories(data)
    foodSet = buildFoodSet(data, tags, recipes)

    prices = dict(anchors)
    for item, value in extraAnchors.items():
        prices.setdefault(item, value)
    for item, value in scratchPrices.items():
        prices.setdefault(item, value)
    for item, value in manualFoods.items():
        prices[item] = value
    # 花茶的花瓣没有锚点，给个临时价让这道茶能算出来（花本身不进当铺货池）
    for item in expandTag("kaleidoscope_cookery:flower_tea_ingredients", tags):
        prices.setdefault(item, 1)

    anchorIds = anchorSet(data, anchors, recipes, foodSet, itemsCats)
    targets, lowRisk, rounds = solve(prices, recipes, tags, anchorIds, foodSet, itemsCats)
    derived = applyServing(prices)

    fresh = {}
    for item in targets:
        if item in derived:
            continue
        value = prices[item]
        if value >= 10 ** 6:
            continue
        if anchors.get(item) != value:
            fresh[item] = value
    for item, block in derived.items():
        if anchors.get(item) != prices[item]:
            fresh[item] = prices[item]

    print(f"配方 {len(recipes)} 种产物 / {sum(len(v) for v in recipes.values())} 条，收敛 {rounds} 轮")
    print(f"锚点 {len(anchorIds)} 条，按公式重算 {len(targets)} 条，其中待改 {len(fresh)} 条")
    print("关键项：")
    for key in ("minecraft:porkchop", "minecraft:cooked_porkchop", "minecraft:bread",
                "minecraft:cake", "farmersdelight:beef_stew", "farmersdelight:bacon_and_eggs",
                "kaleidoscope_cookery:raw_noodles", "kaleidoscope_cookery:oolong"):
        print(f"  {prices.get(key, 0):>5}  {key}")
    if lowRisk:
        print(f"LOW 风险（成品价 > {riskRatio} 倍原料净成本，需人工确认能否自动化套利）：")
        for item in sorted(lowRisk, key=lambda k: prices[k]):
            print(f"  {prices[item]:>4}  {item}")
    gaps = sorted(item for item in foodSet
                  if item in recipes and prices.get(item, 0) >= 10 ** 6)
    if gaps:
        print(f"算不出价的食物 {len(gaps)} 件：")
        for item in gaps:
            lack = set()
            for recipe in recipes[item]:
                for ingredient in recipe["ingredients"]:
                    if optionPrice(ingredient, prices, tags) is None:
                        lack.add(ingredient.get("item") or "#" + ingredient.get("tag", ""))
            print(f"  {item:<58} <- {sorted(lack)[:3]}")

    if args.dump:
        with io.open(args.dump, "w", encoding="utf-8") as handle:
            handle.write("id\tprice\told\tkind\n")
            for item in sorted(prices):
                if item in scratchPrices or prices[item] >= 10 ** 6:
                    continue
                if item not in anchors and item not in targets and item not in derived:
                    continue
                kinds = ",".join(sorted({one["kind"] for one in recipes.get(item, [])}))
                handle.write(f"{item}\t{prices[item]}\t{anchors.get(item, '')}\t{kinds}\n")
        print(f"已导出 {args.dump}")

    if args.write:
        merged = dict(data.get("basePrices", {}))
        for item, value in fresh.items():
            if item in scratchPrices:
                continue
            merged[item] = value
        # 值为 0 的（明确的装饰杂物）直接删掉，别留一个「有价但不收」的空条目
        merged = {k: v for k, v in merged.items() if isinstance(v, int) and v > 0}
        data["basePrices"] = {k: merged[k] for k in sorted(merged)}
        # 算不出配方原料的（板条箱取物、果冻块拆包这类）就冻结成锚点，别每次重跑都报警
        listed = set(data.get("anchorItems") or ())
        listed.update(manualFoods)
        for item in gaps:
            if merged.get(item, 0) > 0:
                listed.add(item)
        data["anchorItems"] = sorted(item for item in listed if item in merged)
        with io.open(dataJson, "w", encoding="utf-8", newline="\n") as handle:
            json.dump(data, handle, ensure_ascii=False, indent=2)
            handle.write("\n")
        print(f"已写入 {len(fresh)} 条 -> {dataJson}")


if __name__ == "__main__":
    main()
