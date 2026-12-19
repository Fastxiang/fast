import json, re
from pathlib import Path

ROOT = Path(r"D:\Minecraft\异界随行诗\.minecraft\versions\otherworld_traveling_poems")
KJS = ROOT / "kubejs"
OUT = Path(r"D:\Minecraft\fast_mod\fast-forge-1.20.1-47.4.0\_ow_extract")

def read(p):
    return Path(p).read_text(encoding="utf-8-sig", errors="replace")

lang = json.loads(read(KJS/"assets/fast/lang/zh_cn.json"))

def item_name(itemid):
    ns, _, path = itemid.partition(":")
    if not path:
        path, ns = ns, "minecraft"
    for k in (f"item.{ns}.{path}", f"block.{ns}.{path}"):
        if k in lang:
            return lang[k]
    # fallback: last path segment matched in any key
    for k, v in lang.items():
        if k.startswith("item.") and k.endswith("." + path) and not any(ch.isdigit() for ch in v):
            return v
    return None

ATTR_NAMES = {k[len("attribute."):]: v for k, v in lang.items()
              if k.startswith("attribute.") and not k.startswith("attribute.modifier.")}

def attr_name(a):
    if a in ATTR_NAMES:
        return ATTR_NAMES[a]
    ns, _, p = a.partition(":")
    if f"{ns}.{p}" in ATTR_NAMES:
        return ATTR_NAMES[f"{ns}.{p}"]
    # common vanilla/mod names
    fallback = {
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
    return fallback.get(a, a)

OP_NAMES = {
    "addition": "加算",
    "multiply_base": "乘算(基础)",
    "multiply_total": "乘算(总)",
}

# ---- find every registerAttribute call and its span ----
blocks = []
for p in sorted(KJS.rglob("*.js")):
    if ".trash" in str(p) or "probe" in str(p) or "generic_attributes" in str(p):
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
        body = src[i+1:j]
        # split top-level entries by balancing braces
        entries, depth2, start = [], 0, None
        for k, ch in enumerate(body):
            if ch == "{":
                if depth2 == 0:
                    start = k
                depth2 += 1
            elif ch == "}":
                depth2 -= 1
                if depth2 == 0 and start is not None:
                    entries.append(body[start:k+1])
                    start = None
        parsed = []
        for e in entries:
            am = re.search(r"attr\s*:\s*['\"]([^'\"]+)['\"]", e)
            vm = re.search(r"value\s*:\s*(-?[\d.]+)", e)
            om = re.search(r"op\s*:\s*['\"]([^'\"]+)['\"]", e)
            calc = "calculate" in e
            if am:
                parsed.append({
                    "attr": am.group(1),
                    "value": float(vm.group(1)) if vm else None,
                    "op": om.group(1) if om else "addition",
                    "dynamic": calc,
                    "raw": " ".join(e.split())[:200],
                })
        blocks.append({"id": gid, "file": str(p.relative_to(KJS)).replace("\\", "/"), "entries": parsed})

# group by id (an id may have both a static style and a dynamic style block in different files)
by_id = {}
for b in blocks:
    by_id.setdefault(b["id"], []).append(b)

items = []
for gid, bs in by_id.items():
    entries = [e for b in bs for e in b["entries"]]
    items.append({
        "id": gid,
        "name": item_name(gid),
        "files": sorted({b["file"] for b in bs}),
        "entries": entries,
    })
items.sort(key=lambda x: (x["name"] or "zzz", x["id"]))

(OUT/"attr2.json").write_text(json.dumps(items, ensure_ascii=False, indent=1), encoding="utf-8")
print("ids:", len(items), "entries:", sum(len(i["entries"]) for i in items))
print("no-name:", sum(1 for i in items if not i["name"]))
for i in items[:8]:
    print(i["id"], i["name"], len(i["entries"]))