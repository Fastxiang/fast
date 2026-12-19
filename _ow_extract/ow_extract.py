import json, re, sys
from pathlib import Path

ROOT = Path(r"D:\Minecraft\异界随行诗\.minecraft\versions\otherworld_traveling_poems")
KJS = ROOT / "kubejs"
OUT = Path(r"D:\Minecraft\fast_mod\fast-forge-1.20.1-47.4.0\_ow_extract")
OUT.mkdir(exist_ok=True)

def read(p):
    return Path(p).read_text(encoding="utf-8-sig", errors="replace")

# ---------- lang ----------
lang = {}
try:
    lang.update(json.loads(read(KJS/"assets/fast/lang/zh_cn.json")))
except Exception as e:
    print("lang err", e, file=sys.stderr)

def item_name(itemid):
    ns, _, path = itemid.partition(":")
    if not path:
        path, ns = ns, "minecraft"
    for k in (f"item.{ns}.{path}", f"block.{ns}.{path}"):
        if k in lang:
            return lang[k]
    return None

ATTR_NAMES = {}
for k, v in lang.items():
    if k.startswith("attribute.") and not k.startswith("attribute.modifier."):
        ATTR_NAMES[k[len("attribute."):]] = v

def attr_name(a):
    if a in ATTR_NAMES:
        return ATTR_NAMES[a]
    ns, _, p = a.partition(":")
    if f"{ns}.{p}" in ATTR_NAMES:
        return ATTR_NAMES[f"{ns}.{p}"]
    return a

# ---------- generic attribute definitions ----------
def attr_map_from(src):
    m = {}
    for mm in re.finditer(r"registerAttribute\(\s*['\"]([^'\"]+)['\"]\s*,\s*\[(.*?)\]\s*\)", src, re.S):
        gid, body = mm.group(1), mm.group(2)
        entries = re.findall(r"\{\s*attr\s*:\s*['\"]([^'\"]+)['\"]\s*,\s*value\s*:\s*(-?[\d.]+)\s*,\s*op\s*:\s*['\"]([^'\"]+)['\"]", body)
        m[gid] = [{"attr": a, "value": float(v), "op": op} for a, v, op in entries]
    return m

generic_path = KJS/"startup_scripts/ender_chest/ender_items/generic_attributes.js"
GENERIC = attr_map_from(read(generic_path))

# ---------- collect every registerAttribute block ----------
records = []
for p in sorted(KJS.rglob("*.js")):
    if ".trash" in str(p) or "probe" in str(p):
        continue
    src = read(p)
    for mm in re.finditer(r"registerAttribute\(\s*['\"]([^'\"]+)['\"]\s*,\s*\[(.*?)\]\s*\)", src, re.S):
        gid, body = mm.group(1), mm.group(2)
        entries = re.findall(r"\{\s*attr\s*:\s*['\"]([^'\"]+)['\"]\s*,\s*value\s*:\s*(-?[\d.]+)\s*,\s*op\s*:\s*['\"]([^'\"]+)['\"]", body)
        if not entries:
            continue
        records.append({
            "id": gid,
            "file": str(p.relative_to(KJS)).replace("\\", "/"),
            "entries": [{"attr": a, "value": float(v), "op": op} for a, v, op in entries],
        })

by_id, dups = {}, []
for r in records:
    if r["id"] in by_id:
        dups.append(r["file"])
        continue
    by_id[r["id"]] = r

registered = {}
for p in sorted((KJS/"startup_scripts/ender_chest").rglob("*.js")):
    for mm in re.finditer(r"registerItemAndToolTips\(\s*['\"]([^'\"]+)['\"]", read(p)):
        registered.setdefault(mm.group(1), str(p.relative_to(KJS)).replace("\\", "/"))

items = []
for gid, r in by_id.items():
    items.append({
        "id": gid,
        "name": item_name(gid) or next((v for k, v in lang.items() if k.endswith("." + gid.split(":")[-1])), None),
        "file": r["file"],
        "entries": r["entries"],
        "registered": registered.get(gid),
        "generic_alias": gid in GENERIC,
    })

# expose which ids are only generic aliases (used by dungeon rewards, not real accessories)
out = {"items": items, "generic": GENERIC, "dup_files": dups, "registered_count": len(registered)}
(OUT/"attr.json").write_text(json.dumps(out, ensure_ascii=False, indent=1), encoding="utf-8")
print("ids:", len(items), "| generic defs:", len(GENERIC), "| registered items:", len(registered), "| dups:", len(dups))
for i in items[:10]:
    print(i["id"], i["name"], len(i["entries"]), i["file"])