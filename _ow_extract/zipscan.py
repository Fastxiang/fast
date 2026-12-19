import zipfile,sys
for path in sys.argv[1:]:
    try:
        z=zipfile.ZipFile(path)
    except Exception as e:
        print(path,"ERR",e); continue
    hits=[n for n in z.namelist() if n.endswith("lang/zh_cn.json")]
    print(path, "entries", len(z.namelist()), "zh_cn:", len(hits))
    for h in hits[:10]: print("   ",h)
