import json,collections
d=json.load(open(r"D:\Minecraft\异界随行诗\.minecraft\versions\otherworld_traveling_poems\kubejs\data\puffish_skills\puffish_skills\categories\fast\definitions.json",encoding="utf-8"))
agg=collections.OrderedDict()
for k,v in d.items():
    for r in v.get("rewards") or []:
        if r.get("type")=="puffish_skills:attribute":
            dd=r["data"]; a=dd["attribute"]
            agg.setdefault(a,collections.Counter())[dd["value"]]+=1
out=collections.OrderedDict()
for a,c in agg.items():
    out[a]={"nodes":sum(c.values()),"values":dict(sorted(c.items()))}
print(json.dumps(out,ensure_ascii=False))
