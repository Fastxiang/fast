"""当铺食物价表生成器：农夫乐事 / 果园乐事 / 水产乐事 / 森罗物语。

规则（2026-11-30 与用户确认）：
  熟食价 = 该菜「主链配方」的原料总价 × 1.5 ÷ 产量，四舍五入。
  · 主链优先级：烹饪（锅/灶/蒸/茶壶/晾晒）> 合成 > 分解（切板/研磨）。
    熟五花肉只走「生五花肉 → 熟五花肉」的锅，不会被「熟猪排切 3 份」的切板配方拉低。
  · 带流体的配方（Create 灌注/混合）跳过：游戏内 Java 公式同样算不了流体。
  · 容器（碗 / 玻璃瓶 / 桶）算原料。跟 Java 侧保持一致，不另造规则。
  · data.json#basePrices 已有的价是锚点，永远优先，不被覆盖。

用法：
  python tools/pawnshop_pricechart.py             # 打印诊断
  python tools/pawnshop_pricechart.py --write     # 把新价写回 data.json#basePrices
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

multiplier = 1.5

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

fluidKeys = ("fluid", "fluidTag")

# 森罗的 carrier 是「被加工/盛装的底座」：碗和玻璃瓶只算容器，苹果串这类要算原料。
carrierContainers = {"minecraft:bowl", "minecraft:glass_bottle", "minecraft:bucket"}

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

# 采集物补价（写进 data.json）：果园乐事的水果、森罗的蔬菜/油/米，锚点表里漏掉的。
# 数值参照同档已有锚点：浆果 6 / 普通水果 8 / 稀有水果 12 / 蔬菜 6 / 肉 16。
extraAnchors = {
    "fruitsdelight:bayberry": 6,
    "fruitsdelight:blueberry": 6,
    "fruitsdelight:cranberry": 6,
    "fruitsdelight:fig": 8,
    "fruitsdelight:kiwi": 8,
    "fruitsdelight:lychee": 10,
    "fruitsdelight:mango": 10,
    "fruitsdelight:mangosteen": 12,
    "fruitsdelight:peach": 8,
    "fruitsdelight:pear": 8,
    "fruitsdelight:persimmon": 8,
    "kaleidoscope_cookery:lettuce": 6,
    "kaleidoscope_cookery:tomato": 8,
    "kaleidoscope_cookery:oil": 4,
    "kaleidoscope_cookery:caterpillar": 4,
    "kaleidoscope_cookery:rice": 8,
    "kaleidoscope_cookery:rice_panicle": 4,
    "kaleidoscope_cookery:raw_dough": 13,
    "aquaculture:algae": 4,
    "aquaculturedelight:small_turtle_meat": 16,
    "farmersdelight:wild_cabbages": 4,
    "farmersdelight:wild_tomatoes": 4,
    "minecraft:poisonous_potato": 6,
}

# ---- 方块食物：方块本身不能吃，要取份/切片才得到食物物品 ----
# 份数与盘装物品全部来自模组源码（不是猜的）：
#   farmersdelight FeastBlock：public Supplier<Item> servingItem + getMaxServings()（默认 4）
#     · 六个宴席方块在 ModBlocks 里逐个 new FeastBlock/RotatedFeastBlock(..., ModItems.XXX, ...)
#     · rice_roll_medley_block 的 8 份是「鲑鱼卷 / 鳕鱼卷 / 海苔卷切片」混合（RiceRollMedleyBlock
#       按 servings 下标查 riceRollServings），没有统一单价，只给方块整盘价、不拆份
#   farmersdelight PieBlock：public Supplier<Item> pieSlice + getMaxBites()（4 片）
#   create_central_kitchen 的 PieBlock 同理（FDBlockEntries#pie 传入 slice）
#   fruitsdelight PineappleRiceBlock extends FeastBlock → bowl_of_pineapple_fried_rice，4 份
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
    # 果园乐事无花果布丁：BaseCakeBlock 本体能直接吃，但用刀切 4 片（cutting 配方），切片也要有价
    "fruitsdelight:fig_pudding": ("fruitsdelight:fig_pudding_slice", 4),
}

# 没有自己配方的方块食物：同一道菜的原版价就是它的整盘价。
servingAnchor = {
    "farmersdelight:pumpkin_pie": "minecraft:pumpkin_pie",
    "create_central_kitchen:pumpkin_pie": "minecraft:pumpkin_pie",
}

# 整块就是一份的方块食物（不可食用，但方块本身就是端上桌的那一份）：
#   森罗 StackableFoodBlock 摆盘 / 机械动力蛋糕 / 果园乐事布丁 / 植魔冰蜘蛛蛋。
# 这些不拆份，方块价 = 配方原料总价 × 1.5。
blockFoodItems = [
    "kaleidoscope_cookery:cold_cut_ham_slices",
    # 寿司拼盘 8 份是「鲑鱼卷 / 鳕鱼卷 / 海苔卷切片」三种混装，没有统一单价，只给整盘价
    "farmersdelight:rice_roll_medley_block",
    # 填馅南瓜：锅菜配方，container 是整颗南瓜（不是碗），南瓜要算进原料
    "farmersdelight:stuffed_pumpkin_block",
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

# 只在算价时临时用的价：容器/杂料本身不是食物，不进 data.json，但菜谱要用。
scratchPrices = {
    "minecraft:glass_bottle": 2,
    "minecraft:bowl": 2,
    "minecraft:bucket": 6,
    "minecraft:paper": 2,
    "minecraft:flint": 2,
    "minecraft:brick": 4,
    "minecraft:stick": 1,
    "minecraft:nautilus_shell": 20,
    "minecraft:dragon_breath": 24,
    "minecraft:pink_petals": 2,
    "minecraft:wheat_seeds": 2,
    "minecraft:ink_sac": 4,
    "minecraft:snowball": 1,
    "minecraft:cactus": 2,
    "minecraft:sea_pickle": 4,
    "minecraft:lily_pad": 2,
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
        if isinstance(carrier, dict) and carrier.get("item") not in carrierContainers:
            raws.append(carrier)
        results = resultsOf(body.get("result") if "result" in body else body.get("results"))
    elif kind == "farmersdelight:cooking":
        raws = list(body.get("ingredients", []))
        # 锅菜有两套容器字段：森罗用 carrier，农夫乐事用 container。
        # 碗 / 玻璃瓶 / 桶只当容器（不算原料），填馅南瓜的 container 是整颗南瓜，要算成本。
        for key in ("carrier", "container"):
            vessel = body.get(key)
            if isinstance(vessel, dict) and vessel.get("item") not in carrierContainers:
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


def categoryFloor(itemCats):
    if "肉" in itemCats or "水产" in itemCats:
        return 16
    if "蛋奶" in itemCats or "水果" in itemCats or "菌类" in itemCats:
        return 8
    if "蔬菜" in itemCats or "谷物" in itemCats:
        return 6
    if "调料" in itemCats or "昆虫" in itemCats:
        return 4
    return 0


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


def computePrices(prices, recipes, tags, locked):
    """锚点锁死，其余产物按「主链配方单位成本」反复松弛到稳定。

    单趟「先到先得」会让先算出来的贵价卡住：金粒先按金鱼算成 12，之后金锭路径（6）
    就不会再修正，金胡萝卜跟着涨到 153。每轮都重算并只降不升，才能收敛到最低可得成本。
    """
    byOutput = {}
    for list_ in recipes.values():
        for recipe in list_:
            byOutput.setdefault(recipe["output"], []).append(recipe)

    rounds = 0
    while rounds < 24:
        rounds += 1
        changed = False
        for output, list_ in byOutput.items():
            if output in locked:
                continue
            best = None
            for priority in sorted({recipe["priority"] for recipe in list_}):
                for recipe in [one for one in list_ if one["priority"] == priority]:
                    if any(mentionsSelf(ingredient, output) for ingredient in recipe["ingredients"]):
                        continue
                    total = 0
                    ok = True
                    for ingredient in recipe["ingredients"]:
                        value = optionPrice(ingredient, prices, tags)
                        if value is None:
                            ok = False
                            break
                        total += value
                    if not ok or total <= 0:
                        continue
                    unit = total * multiplier / recipe["count"]
                    if best is None or unit < best:
                        best = unit
                if best is not None:
                    break
            if best is None:
                continue
            # Java 侧是 Math.round（四舍五入），Python round 是银行家舍入，这里对齐
            value = max(1, math.floor(best + 0.5))
            if output not in prices or value < prices[output]:
                if prices.get(output) != value:
                    prices[output] = value
                    changed = True
        if not changed:
            break
    return byOutput, rounds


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
    # 方块食物：整盘方块 + 取份出来的食物物品都算食物，否则价算出来也不会写进 data.json
    foods.update(servingBlocks)
    foods.update(serving for serving, _count in servingBlocks.values())
    foods.update(blockFoodItems)
    # 烹饪产物一定是吃的：熟培根、熟鸡肉丁这类既不在 meals tag，也没进品类表，只能靠配方认。
    foods.update(item for item, list_ in recipes.items()
                 if item.split(":")[0] in targetJars
                 and any(one["priority"] == 1 for one in list_))
    return foods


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

    prices = dict(anchors)
    for item, value in extraAnchors.items():
        prices.setdefault(item, value)
    for item, value in scratchPrices.items():
        prices.setdefault(item, value)
    # 花茶的花瓣没有锚点，给个临时价让这道茶能算出来（花本身不进当铺货池）
    for item in expandTag("kaleidoscope_cookery:flower_tea_ingredients", tags):
        prices.setdefault(item, 2)

    locked = set(anchors) | set(extraAnchors) | set(scratchPrices)
    locked.update(expandTag("kaleidoscope_cookery:flower_tea_ingredients", tags))
    byOutput, rounds = computePrices(prices, recipes, tags, locked)

    # 方块食物：先确认整盘价，再按份数折出「盘装食物」价。
    # 方块价 = 配方原料总价 × 1.5（和普通熟食同一条公式，1 个方块就是 1 份产出）；
    # 盘装价 = 方块价 ÷ 份数，四舍五入。这样整盘和拆开卖的价值一致。
    # 注意要无条件覆盖：配方推导会把「整盘切 4 片」也按 ×1.5 算一遍（apple_pie_slice 47），
    # 4 片加起来比整盘还贵，玩家买整盘切开卖就能套利。
    derived = set()
    for block, source in servingAnchor.items():
        if prices.get(block, 0) <= 0 and prices.get(source, 0) > 0:
            prices[block] = prices[source]
    for block, (serving, count) in servingBlocks.items():
        whole = prices.get(block, 0)
        if whole > 0:
            prices[serving] = max(1, math.floor(whole / count + 0.5))
            derived.add(serving)

    for item, cats in itemsCats.items():
        if prices.get(item, 0) > 0:
            continue
        floor = categoryFloor(cats)
        if floor:
            prices[item] = floor

    foods = buildFoodSet(data, tags, recipes)
    priced = {item: value for item, value in prices.items() if item in foods and value > 0}
    fresh = {item: value for item, value in priced.items()
             if (item not in anchors or item in derived) and anchors.get(item) != value}

    print(f"配方 {len(recipes)} 种产物 / {sum(len(v) for v in recipes.values())} 条，收敛 {rounds} 轮")
    print(f"食物集合 {len(foods)} 件，可定价 {len(priced)} 件（新写 {len(fresh)} 件）")
    print("关键项：")
    for key in ("kaleidoscope_cookery:raw_pork_belly", "kaleidoscope_cookery:cooked_pork_belly",
                "minecraft:porkchop", "minecraft:cooked_porkchop", "minecraft:bread",
                "minecraft:cake", "farmersdelight:beef_stew", "farmersdelight:bacon_and_eggs"):
        print(f"  {prices.get(key, 0):>5}  {key}")

    gaps = sorted(item for item in foods if item not in prices and item in byOutput)
    print(f"食物里还没价的 {len(gaps)} 件：")
    for item in gaps:
        lack = set()
        for recipe in byOutput[item]:
            for ingredient in recipe["ingredients"]:
                if optionPrice(ingredient, prices, tags) is None:
                    lack.add(ingredient.get("item") or "#" + ingredient.get("tag", ""))
        print(f"  {item:<58} <- {sorted(lack)[:3]}")

    if args.dump:
        with io.open(args.dump, "w", encoding="utf-8") as handle:
            handle.write("id\tprice\tanchor\tkind\n")
            for item in sorted(priced):
                kinds = ",".join(sorted({one["kind"] for one in byOutput.get(item, [])}))
                handle.write(f"{item}\t{priced[item]}\t{anchors.get(item, '')}\t{kinds}\n")
        print(f"已导出 {args.dump}")

    if args.write:
        data["_comment"] = [
            "当铺唯一数据文件（2026-11-29 合并，2026-11-30 补齐食物价）。品类 + 价格都在这里，不要再建第二份 JSON。",
            "",
            "【品类】categories.items / categories.tags —— 一个物品可以多品类。",
            "  食物 = 能吃（代码按 isEdible 自动判定，不手写）；食物原料 = 做菜原料；材料 = 非食物。",
            "  细分：肉 / 水产 / 蛋奶 / 蔬菜 / 谷物 / 水果 / 菌类 / 调料 / 昆虫。",
            "",
            "【价格】basePrices —— 采集锚点 + 农夫乐事 / 果园乐事 / 水产乐事 / 森罗物语的完整食物价。",
            "  锚点：采集 / 掉落 / 种植得到的物品。常见 4~6、少见 8~10、稀有 16~20、珍贵 24 以上。",
            "  成品：一律按「主链配方原料总价 × 1.5 ÷ 产量」算好写死，所以熟食永远 = 生食 ×1.5。",
            "  主链优先级：烹饪（锅 / 蒸 / 茶壶 / 晾晒）> 合成 > 分解（切板 / 研磨），",
            "  这样熟五花肉走「生五花肉 16 → 24」，不会被「熟猪排切 3 份」的切板配方拉低。",
            "  方块食物（农夫乐事宴席 / 派、果园乐事菠萝饭）：整盘方块按同一条公式算，",
            "  盘装 / 切片物品 = 方块价 ÷ 份数，份数取自模组源码（FeastBlock#getMaxServings、PieBlock#getMaxBites）。",
            "  config/fast/pawnshop_prices.json 里的价优先级最高，玩家可自行覆盖。",
            "  改完执行 /pawnshop reloadprices 或重启生效。",
        ]
        merged = dict(data.get("basePrices", {}))
        for item, value in fresh.items():
            if item in scratchPrices:
                continue
            if item in merged and item not in derived:
                continue
            merged[item] = value
        ordered = {key: merged[key] for key in sorted(merged) if isinstance(merged[key], int)}
        data["basePrices"] = ordered
        with io.open(dataJson, "w", encoding="utf-8", newline="\n") as handle:
            json.dump(data, handle, ensure_ascii=False, indent=2)
            handle.write("\n")
        print(f"已写入 {len(fresh)} 条新价 -> {dataJson}")


if __name__ == "__main__":
    main()
