import zipfile, sys, struct

zf = zipfile.ZipFile(sys.argv[1])
names = sys.argv[2:] or ["com/main/fast/dungeon/DungeonDifficulty.class",
                         "com/main/fast/dungeon/DungeonEconomy.class"]

for name in names:
    d = zf.read(name)
    print("=====", name, len(d))
    p = 8
    cnt = struct.unpack(">H", d[p:p+2])[0]; p += 2
    cp = {}; i = 1
    while i < cnt:
        tag = d[p]; p += 1
        if tag == 1:
            l = struct.unpack(">H", d[p:p+2])[0]; p += 2
            cp[i] = ("utf8", d[p:p+l].decode("utf-8", "replace")); p += l
        elif tag == 3: cp[i] = ("int", struct.unpack(">i", d[p:p+4])[0]); p += 4
        elif tag == 4: cp[i] = ("float", struct.unpack(">f", d[p:p+4])[0]); p += 4
        elif tag == 5: cp[i] = ("long", struct.unpack(">q", d[p:p+8])[0]); p += 8; i += 1
        elif tag == 6: cp[i] = ("double", struct.unpack(">d", d[p:p+8])[0]); p += 8; i += 1
        elif tag == 7: cp[i] = ("class", struct.unpack(">H", d[p:p+2])[0]); p += 2
        elif tag == 8: cp[i] = ("str", struct.unpack(">H", d[p:p+2])[0]); p += 2
        elif tag in (9, 10, 11, 12, 17, 18):
            a, b = struct.unpack(">HH", d[p:p+4]); cp[i] = ("pair", a, b); p += 4
        elif tag == 15: cp[i] = ("mh", d[p]); p += 3
        elif tag == 16: cp[i] = ("mtype", struct.unpack(">H", d[p:p+2])[0]); p += 2
        elif tag == 19: cp[i] = ("mod", struct.unpack(">H", d[p:p+2])[0]); p += 2
        elif tag == 20: cp[i] = ("pkg", struct.unpack(">H", d[p:p+2])[0]); p += 2
        else: raise Exception("tag %d" % tag)
        i += 1

    p += 2  # access flags
    p += 4  # this, super
    ic = struct.unpack(">H", d[p:p+2])[0]; p += 2
    p += 2 * ic
    fc = struct.unpack(">H", d[p:p+2])[0]; p += 2
    for _ in range(fc):
        p += 6
        ac = struct.unpack(">H", d[p:p+2])[0]; p += 2
        for _ in range(ac):
            p += 2
            ln = struct.unpack(">I", d[p:p+4])[0]; p += 4 + ln
    mc = struct.unpack(">H", d[p:p+2])[0]; p += 2
    for _ in range(mc):
        a, n, desc = struct.unpack(">HHH", d[p:p+6]); p += 6
        ac = struct.unpack(">H", d[p:p+2])[0]; p += 2
        attrs = {}
        for _ in range(ac):
            an, al = struct.unpack(">HI", d[p:p+6]); p += 6
            attrs[cp[an][1]] = d[p:p+al]; p += al
        if cp[n][1] not in ("<init>", "<clinit>"):
            continue
        code = attrs.get("Code")
        if not code:
            continue
        clen = struct.unpack(">I", code[4:8])[0]
        b = code[8:8+clen]
        k = 0
        out = []
        while k < len(b):
            op = b[k]; start = k; k += 1
            def cpv(idx):
                v = cp[idx]
                if v[0] == "utf8": return ("STR", v[1])
                if v[0] == "double": return ("DBL", v[1])
                if v[0] == "float": return ("FLT", v[1])
                if v[0] == "int": return ("INT", v[1])
                if v[0] == "long": return ("LNG", v[1])
                if v[0] == "class": return ("CLS", cp[v[1]][1] if isinstance(cp[v[1]], tuple) else v[1])
                return (v[0], v[1] if len(v) < 3 else v[2])
            if op == 0x12: out.append((start, "bipush_ldc", cpv(b[k]))); k += 1
            elif op in (0x13, 0x14): out.append((start, "ldc2/ldc_w", cpv(struct.unpack(">H", b[k:k+2])[0]))); k += 2
            elif op in (0x10,): out.append((start, "bipush", b[k])); k += 1
            elif op == 0x11: out.append((start, "sipush", struct.unpack(">h", b[k:k+2])[0])); k += 2
            elif op == 0xbc: out.append((start, "newarray", b[k])); k += 1
            elif op == 0x0f: out.append((start, "dconst_1", 1.0))
            elif op == 0x0e: out.append((start, "dconst_0", 0.0))
            elif op == 0x03: out.append((start, "iconst_0", 0))
            elif op == 0x04: out.append((start, "iconst_1", 1))
            elif op == 0x05: out.append((start, "iconst_2", 2))
            elif op == 0x06: out.append((start, "iconst_3", 3))
            elif op == 0x07: out.append((start, "iconst_4", 4))
            elif op == 0x08: out.append((start, "iconst_5", 5))
            elif op in (0xb2, 0xb3, 0xb4, 0xb5, 0xb6, 0xb7, 0xb8, 0x83, 0x84, 0xb0, 0xb1, 0xa7, 0xc2, 0xc3, 0x00):
                pass  # loads/stores/returns with no payload we need
            elif op in (0x99, 0x9a, 0x9b, 0x9e, 0x9f, 0xa0, 0xa1, 0xa2, 0xa3, 0xc6):
                k += 2
            elif op in (0xc7,):
                k += 4
            elif op in (0x84,):
                k += 2
            elif op == 0xaa: k += 3 + 4 * 0  # tableswitch; skip below
            elif op == 0xab: pass  # lookupswitch
            elif op in (0x57, 0x58, 0x59, 0x4b, 0x4c, 0x4d, 0x4e, 0x2a, 0x2b, 0x1a, 0x1b, 0x1c, 0x1d, 0x3b, 0x3c, 0xbe, 0xbf, 0x00, 0x01, 0xac, 0xad, 0xae, 0xaf, 0xb0, 0xb1):
                pass
            elif 0x1a <= op <= 0x35 or 0x3b <= op <= 0x56 or 0x60 <= op <= 0x96 or op in (0x97, 0x98, 0x9c, 0x9d, 0xa4, 0xa5, 0xc0, 0xc1):
                pass
            elif op == 0xc6: k += 2
            else:
                out.append((start, "UNKNOWN_OP_%02x" % op, None))
                break
        # special handling: tableswitch/lookupswitch need padding; crude: skip to end (only used in byId likely)
        print("--- method", cp[n][1], "---")
        for s, o, v in out:
            print(s, o, v)