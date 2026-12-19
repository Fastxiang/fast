import zipfile,sys,struct
z=zipfile.ZipFile(sys.argv[1])
d=z.read("com/main/fast/dungeon/DungeonDifficulty.class")
p=8
cnt=struct.unpack(">H",d[p:p+2])[0]; p+=2
cp={}; i=1
while i<cnt:
    tag=d[p]; p+=1
    if tag==1:
        l=struct.unpack(">H",d[p:p+2])[0]; p+=2
        cp[i]=("utf8",d[p:p+l].decode("utf-8","replace")); p+=l
    elif tag==3: cp[i]=("int",struct.unpack(">i",d[p:p+4])[0]); p+=4
    elif tag==4: cp[i]=("float",struct.unpack(">f",d[p:p+4])[0]); p+=4
    elif tag==5: cp[i]=("long",struct.unpack(">q",d[p:p+8])[0]); p+=8; i+=1
    elif tag==6: cp[i]=("double",struct.unpack(">d",d[p:p+8])[0]); p+=8; i+=1
    elif tag in (7,8,16,19,20): cp[i]=("ref",struct.unpack(">H",d[p:p+2])[0]); p+=2
    elif tag==15: cp[i]=("mh",d[p]); p+=3
    elif tag in (9,10,11,12,17,18):
        a,b=struct.unpack(">HH",d[p:p+4]); cp[i]=("pair",a,b); p+=4
    else: raise Exception(tag)
    i+=1

# find <clinit>
acc,p=struct.unpack(">H",d[p:p+2])[0],p+2
this,sup=struct.unpack(">HH",d[p:p+4]); p+=4
ic,fc,mc=struct.unpack(">HHH",d[p:p+6]); p+=6
p+=2*ic
for _ in range(fc):
    p+=6
    ac=struct.unpack(">H",d[p:p+2])[0]; p+=2
    for _ in range(ac):
        p+=2
        ln=struct.unpack(">I",d[p:p+4])[0]; p+=4+ln
for _ in range(mc):
    a,n,desc,ac=struct.unpack(">HHHH",d[p:p+8]); p+=8
    name=cp[n][1]
    attrs={}
    for _ in range(ac):
        an,al=struct.unpack(">HI",d[p:p+6]); p+=6
        attrs[cp[an][1]]=d[p:p+al]; p+=al
    if name=="<clinit>":
        code=attrs["Code"]
        clen=struct.unpack(">I",code[4:8])[0]
        b=code[8:8+clen]
        print("clinit len",clen)
        # minimal disasm for relevant opcodes
        k=0
        while k<len(b):
            op=b[k]; start=k; k+=1
            if op==0x12: idx=b[k]; k+=1
            elif op==0x13: idx=struct.unpack(">H",b[k:k+2])[0]; k+=2
            elif op==0x14: idx=struct.unpack(">H",b[k:k+2])[0]; k+=2
            elif op in (0x0e,0x0f,0x10,0x11,0x08,0x09,0x0a,0x0b,0x0c,0x0d,0x03,0x04,0x05,0x06,0x07,0x02):
                idx=None
            elif op in (0x0,0x01,0x1a,0x1b,0x1c,0x1d,0x2a,0x2b,0x2c,0x2d,0x3b,0x3c,0x3d,0x3e,0x4b,0x4c,0x4d,0x4e,0x57,0x58,0x59,0x5a,0x5b,0x5c,0x5d,0x5e,0x5f,0x60,0x61,0x62,0x63,0x64,0x65,0x66,0x67,0x68,0x69,0x6a,0x6b,0x6c,0x6d,0x6e,0x6f,0x70,0x71,0x72,0x73,0x74,0x75,0x76,0x77,0x78,0x79,0x7a,0x7b,0x7c,0x7d,0x7e,0x7f,0x80,0x81,0x82,0x83,0x84,0x85,0x86,0x87,0x88,0x89,0x8a,0x8b,0x8c,0x8d,0x8e,0x8f,0x90,0x91,0x92,0x93,0x94,0x95,0x96,0x97,0x98,0xac,0xad,0xae,0xaf,0xb0,0xb1,0xbe,0xbf,0xc2,0xc3,0x00):
                idx=None
            else:
                print("stop op %02x at %d"%(op,start)); break
            if idx is not None:
                v=cp[idx]
                if v[0]=="utf8": print(start,"op%02x"%op,"STR",v[1])
                elif v[0]=="double": print(start,"op%02x"%op,"DBL",v[1])
                elif v[0]=="int": print(start,"op%02x"%op,"INT",v[1])
                elif v[0]=="ref": print(start,"op%02x"%op,"REF",cp[v[1]][1])
            else:
                if op in (0x0f,): print(start,"dconst_1")
                if op==0x08: print(start,"iconst_5")
