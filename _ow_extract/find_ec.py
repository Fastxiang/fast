import zipfile,sys
z=zipfile.ZipFile(sys.argv[1])
names=[n for n in z.namelist() if n.endswith(".class")]
for kw in ["enderchest","ender_chest","EnderChest","EnderBonus","Slot","Cost"]:
    hit=[n for n in names if kw in n]
    if hit:
        print("==",kw,len(hit))
        for n in hit[:20]: print("  ",n)
