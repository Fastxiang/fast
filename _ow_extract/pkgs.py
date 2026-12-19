import zipfile,sys,collections
z=zipfile.ZipFile(sys.argv[1])
names=[n for n in z.namelist() if n.startswith("com/main/fast/") and n.endswith(".class")]
pkgs=collections.Counter(n.split("/")[3] for n in names)
for k,v in pkgs.most_common(40): print(v,k)
print("--- bauble/ender ---")
for n in names:
    ln=n.lower()
    if "bauble" in ln or "ender" in ln: print(n)
