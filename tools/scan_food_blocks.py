"""扫描实例 mods 目录里所有带「份数」属性的方块（食物方块），输出候选清单。"""
import glob
import json
import os
import zipfile

MODS = r"D:/Minecraft/异界随行诗/.minecraft/versions/otherworld_traveling_poems/mods"
KEYS = ("servings=", "bites=", "cuts=", "slices=")


def main():
    found = {}
    for path in sorted(glob.glob(os.path.join(MODS, "*.jar"))):
        name = os.path.basename(path)
        try:
            z = zipfile.ZipFile(path)
        except Exception as exc:
            print("skip", name, exc)
            continue
        for entry in z.namelist():
            if not (entry.startswith("assets/") and "/blockstates/" in entry and entry.endswith(".json")):
                continue
            try:
                text = z.read(entry).decode("utf-8", "ignore")
            except Exception:
                continue
            if not any(k in text for k in KEYS):
                continue
            block = os.path.basename(entry)[:-5]
            namespace = entry.split("/")[1]
            found.setdefault(name, []).append(namespace + ":" + block)
    for mod, blocks in found.items():
        print(mod, "->", ", ".join(blocks))


if __name__ == "__main__":
    main()
