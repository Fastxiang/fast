import json, re
from pathlib import Path

ROOT = Path(r"D:\Minecraft\异界随行诗\.minecraft\versions\otherworld_traveling_poems")
KJS = ROOT / "kubejs"
OUT = Path(r"D:\Minecraft\fast_mod\fast-forge-1.20.1-47.4.0\_ow_extract")

def read(p):
    return Path(p).read_text(encoding="utf-8-sig", errors="replace")

lang = {}
for f in (KJS/"assets").rglob("zh_cn.json"):
    try:
        lang.update(json.loads(read(f)))
    except Exception as e:
        print("lang err", f, e)

def item_name(itemid):
    ns, _, path = itemid.partition(":")
    if not path:
        path, ns = ns, "minecraft"
    for k in (f"item.{ns}.{path}", f"block.{ns}.{path}"):
        if k in lang:
            return lang[k]
    return None

items = json.loads((OUT/"attr2.json").read_text(encoding="utf-8"))
for i in items:
    if not i["name"]:
        i["name"] = item_name(i["id"]) or i["id"]

ATTR_NAMES = {k[len("attribute."):]: v for k, v in lang.items()
              if k.startswith("attribute.") and not k.startswith("attribute.modifier.")}
FALLBACK = {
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
for i in items:
    for e in i["entries"]:
        a = e["attr"]
        e["attrName"] = (ATTR_NAMES.get(a) or ATTR_NAMES.get(a.replace(":", ".")) or FALLBACK.get(a) or a)

(OUT/"attr3.json").write_text(json.dumps(items, ensure_ascii=False, indent=1), encoding="utf-8")
print("total", len(items))
for i in items[:15]:
    print(i["id"], i["name"], [(e["attrName"], e["value"], e["op"], e["dynamic"]) for e in i["entries"]])