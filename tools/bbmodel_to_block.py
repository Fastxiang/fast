#!/usr/bin/env python3
"""把展示柜的 .bbmodel 转成 Java 方块模型 + blockstate。

    python tools/bbmodel_to_block.py <in.bbmodel>

转换规则：
  1. 坐标：bbmodel 是 -8~8，Java 方块是 0~16，所以 from/to 的 X、Z 各 +8，Y 不动；
  2. UV：乘以 16/resolution。MC 1.20.1 的方块模型 UV 单位固定是「16 = 贴图宽度」，
     `texture_size` 字段 1.20.2 才有，1.20.1 的 BlockModel 里没有（写了也被忽略）。
  3. 只导 cabinet 组，display_slots（示意样品）全部丢掉；
  4. 连接规则 —— **厚板删除，接缝正中间补一条细板**：
       左右连接：两侧的厚立柱 stile 和侧板 side 都删掉，由左边那块在接缝正中（x=8，即方块边界）
                 补一条 0.55 宽的细竖板 joint_v（尺寸/UV 照 divider 那种中缝板）；
       上下连接：顶板 crown / 底板 sill 都删掉，由下面那块在接缝正中（y=16）补一条 0.7 厚的
                 薄横板 joint_h（尺寸/UV 照 shelf 中间层板）；
       侧板、背板、中缝板在连接方向上延伸到方块边界（0 / 16），接缝处不留缝。
"""
import base64
import io
import json
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
MODEL_DIR = os.path.join(ROOT, "src/main/resources/assets/fast/models/block/display_rack")
BLOCKSTATE = os.path.join(ROOT, "src/main/resources/assets/fast/blockstates/display_rack.json")
TEXTURE = os.path.join(ROOT, "src/main/resources/assets/fast/textures/block/display_rack.png")

# 连接规则：**厚板不删也不补，就地削窄**，两块各出一半，拼起来正好等于细板尺寸：
#   左右：立柱 stile / 侧板 side 的宽度 1.45 / 1 → 各削到 0.275，两块合 0.55 = 中缝板 divider 的宽
#   上下：顶板 crown / 底板 sill 的厚度 1.05 → 各削到 0.35，两块合 0.7 = 中间层板 shelf 的厚
# 这样所有分隔线（中间的 divider 和两块的接缝）粗细完全一致，视觉上连成一体；
# 外露的那一侧不削，仍然是原来的厚板。
shrink = {
    "l": {"stile_l", "side_l"},
    "r": {"stile_r", "side_r"},
    "u": {"crown"},
    "d": {"sill"},
}


def convert(element, uv_scale, link, box=None, keep=False):
    frm, to = list(element["from"]), list(element["to"])
    name = element["name"]

    # 接缝处的厚板削一半（只削被连接的那一侧，外露侧保持原厚）
    if link.get("l") and name in shrink["l"]:
        to[0] = -7.725
    if link.get("r") and name in shrink["r"]:
        frm[0] = 7.725
    if link.get("u") and name in shrink["u"]:
        frm[1] = 15.65
    if link.get("d") and name in shrink["d"]:
        to[1] = 0.35

    # 左右连接时层板延伸到块边界，接缝处的隔层才连续
    if link.get("l") and name == "shelf":
        frm[0] = -8.0
    if link.get("r") and name == "shelf":
        to[0] = 8.0
    # 顶/底板削薄后，侧板/背板/立柱要顶到块边界，否则侧面露缺口
    if link.get("u") and name in ("stile_l", "stile_r", "side_l", "side_r", "back", "divider_high"):
        to[1] = 16.0
    if link.get("d") and name in ("stile_l", "stile_r", "side_l", "side_r", "back", "divider_low"):
        frm[1] = 0.0

    faces = {}
    for face, data in element["faces"].items():
        faces[face] = {"uv": [round(v * uv_scale, 5) for v in data["uv"]], "texture": "#0"}

    out = {
        "from": [round(frm[0] + 8, 4), round(frm[1], 4), round(frm[2] + 8, 4)],
        "to": [round(to[0] + 8, 4), round(to[1], 4), round(to[2] + 8, 4)],
        "faces": faces,
    }
    rotation = element.get("rotation") or [0, 0, 0]
    if any(abs(v) > 1e-6 for v in rotation):
        out["rotation"] = {"origin": element["origin"], "xyz": rotation, "rescale": False}
    return out


def model_name(link):
    letters = "".join(d for d in "lrud" if link[d])
    return letters or "none"


def main(src):
    model = json.load(io.open(src, encoding="utf-8"))
    res = model["resolution"]
    elements = {e["uuid"]: e for e in model["elements"]}
    by_name = {e["name"]: e for e in model["elements"]}

    cabinet = next(n for n in model["outliner"]
                   if isinstance(n, dict) and n.get("name") == "cabinet")
    picked = []

    def walk(node):
        if isinstance(node, str):
            el = elements.get(node)
            if el is not None:
                picked.append(el)
            return
        for child in node.get("children", []) or []:
            walk(child)

    walk(cabinet)
    uv_scale = 16.0 / res["width"]

    os.makedirs(MODEL_DIR, exist_ok=True)
    for bits in range(16):
        link = {d: bool(bits & (1 << i)) for i, d in enumerate("lrud")}
        body_elements = [e for e in (convert(el, uv_scale, link) for el in picked) if e]
        name = model_name(link)
        body = {
            "credit": "converted from bbmodel by tools/bbmodel_to_block.py",
            "textures": {"0": "fast:block/display_rack",
                         "particle": "fast:block/display_rack_particle"},
            "elements": body_elements,
        }
        with io.open(os.path.join(MODEL_DIR, name + ".json"), "w", encoding="utf-8") as f:
            json.dump(body, f, ensure_ascii=False, indent=2)
            f.write("\n")
        print(" ", name, len(body_elements), "elements")

    variants = {}
    for facing, y in (("north", 0), ("east", 90), ("south", 180), ("west", 270)):
        for bits in range(16):
            link = {d: bool(bits & (1 << i)) for i, d in enumerate("lrud")}
            state = f"facing={facing},link_down={'true' if link['d'] else 'false'}"
            state += f",link_left={'true' if link['l'] else 'false'}"
            state += f",link_right={'true' if link['r'] else 'false'}"
            state += f",link_up={'true' if link['u'] else 'false'}"
            entry = {"model": f"fast:block/display_rack/{model_name(link)}"}
            if y:
                entry["y"] = y
            variants[state] = entry
    with io.open(BLOCKSTATE, "w", encoding="utf-8") as f:
        json.dump({"variants": variants}, f, ensure_ascii=False, indent=2)
        f.write("\n")
    print("blockstate:", len(variants), "variants")

    png = base64.b64decode(model["textures"][0]["source"].split(",", 1)[1])
    os.makedirs(os.path.dirname(TEXTURE), exist_ok=True)
    with open(TEXTURE, "wb") as f:
        f.write(png)
    print("texture:", res["width"], "x", res["height"], len(png) // 1024, "KB")

    # 破坏粒子单独出一张 16x16 的纯木纹：整张 512 图下半部分是透明的，
    # 粒子从整张图随机取样会采到透明像素，看起来就是"粒子坏了"。
    # 这里从 side 面那块木纹里裁一块缩到 16x16，保证每颗粒子都是木色。
    from PIL import Image
    src_img = Image.open(io.BytesIO(png)).convert("RGBA")
    wood = src_img.crop((0, 64, 54, 120)).resize((16, 16), Image.LANCZOS)
    particle_path = os.path.join(os.path.dirname(TEXTURE), "display_rack_particle.png")
    wood.save(particle_path)
    print("particle:", particle_path, wood.size)


if __name__ == "__main__":
    if len(sys.argv) != 2:
        print("usage: bbmodel_to_block.py <in.bbmodel>")
        raise SystemExit(2)
    main(sys.argv[1])
