import json
d=json.load(open(r"D:\Minecraft\fast_mod\fast-forge-1.20.1-47.4.0\_ow_extract\attr.json",encoding="utf-8"))
for i in d["items"]:
    print(i["id"], "|", i["name"], "|", i["file"])
