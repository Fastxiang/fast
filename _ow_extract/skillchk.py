import json
d=json.load(open(r"D:\Minecraft\异界随行诗\.minecraft\versions\otherworld_traveling_poems\kubejs\data\puffish_skills\puffish_skills\categories\fast\definitions.json",encoding="utf-8"))
vals={}
for k,v in d.items():
    for r in v.get("rewards") or []:
        if r.get("type")=="puffish_skills:attribute":
            dd=r["data"]; vals.setdefault(dd["attribute"],[]).append(dd["value"])
for k,v in vals.items(): print(k,len(v),sorted(set(v)))
