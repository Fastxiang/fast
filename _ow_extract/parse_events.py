# -*- coding: utf-8 -*-
"""Extract artifact event-effect registrations: EnderBonusOnX.addBonus(id, fn, priority)."""
import json, re
from pathlib import Path

ROOT = Path(r"D:\Minecraft\异界随行诗\.minecraft\versions\otherworld_traveling_poems")
KJS = ROOT / "kubejs"
OUT = Path(r"D:\Minecraft\fast_mod\fast-forge-1.20.1-47.4.0\_ow_extract")

lang = {}
for f in (KJS / "assets").rglob("zh_cn.json"):
    try:
        lang.update(json.loads(f.read_text(encoding="utf-8-sig", errors="replace")))
    except Exception:
        pass

def item_name(iid):
    ns, _, p = iid.partition(":")
    return lang.get(f"item.{ns}.{p}") or lang.get(f"block.{ns}.{p}") or iid

rows = []
for p in sorted((KJS / "server_scripts/ender_chest/ender_items").rglob("*.js")):
    src = p.read_text(encoding="utf-8-sig", errors="replace")
    for m in re.finditer(r"(EnderBonusOn\w+)\.addBonus\(", src):
        # balanced-paren argument capture
        i = m.end()
        depth, j = 1, i
        while j < len(src) and depth:
            if src[j] == "(":
                depth += 1
            elif src[j] == ")":
                depth -= 1
            j += 1
        args = src[i:j-1]
        parts = []
        d, last = 0, 0
        for k, ch in enumerate(args):
            if ch in "([{":
                d += 1
            elif ch in ")]}":
                d -= 1
            elif ch == "," and d == 0:
                parts.append(args[last:k].strip())
                last = k + 1
        parts.append(args[last:].strip())
        item = parts[0].strip().strip('"\'')
        fn = parts[1] if len(parts) > 1 else ""
        pri = parts[2] if len(parts) > 2 else ""
        rows.append({
            "event": m.group(1),
            "item": item,
            "itemName": item_name(item),
            "fn": fn,
            "priority": pri,
            "file": str(p.relative_to(KJS)).replace("\\", "/"),
        })

(OUT / "events.json").write_text(json.dumps(rows, ensure_ascii=False, indent=1), encoding="utf-8")
print("events:", len(rows), "unique items:", len({r['item'] for r in rows}))
print("event kinds:", sorted({r['event'] for r in rows}))