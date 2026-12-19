import zipfile,json
z=zipfile.ZipFile(r"D:\Minecraft\异界随行诗\.minecraft\versions\otherworld_traveling_poems\resourcepacks\Minecraft-Mod-Language-Modpack-Converted-1.20.1.zip")
d=z.read("assets/minecraft/lang/zh_cn.json").decode("utf-8-sig","replace")
print(len(d)); print(d[:400])
try:
    j=json.loads(d); print("keys",len(j)); print([k for k in j if "zombie" in k][:5])
except Exception as e: print("ERR",e)
