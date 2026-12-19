import json, zipfile
from pathlib import Path

ROOT = Path(r"D:\Minecraft\异界随行诗\.minecraft\versions\otherworld_traveling_poems")
OUT = Path(r"D:\Minecraft\fast_mod\fast-forge-1.20.1-47.4.0\_ow_extract")

pack = ROOT / "resourcepacks" / "Minecraft-Mod-Language-Modpack-Converted-1.20.1.zip"
z = zipfile.ZipFile(pack)
print("has vanilla:", "assets/minecraft/lang/zh_cn.json" in z.namelist())

lang = {}
cnt = 0
for n in z.namelist():
    if n.endswith("lang/zh_cn.json"):
        try:
            lang.update(json.loads(z.read(n).decode("utf-8-sig", "replace")))
            cnt += 1
        except Exception:
            pass
print("merged files:", cnt, "keys:", len(lang))
print("zombie:", lang.get("entity.minecraft.zombie"))
print("iron:", lang.get("item.minecraft.iron_ingot"))
(OUT / "pack_lang.json").write_text(json.dumps(lang, ensure_ascii=False), encoding="utf-8")