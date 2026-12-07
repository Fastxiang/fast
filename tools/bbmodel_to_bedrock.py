#!/usr/bin/env python3
"""把 Blockbench 的 .bbmodel 转成 Bedrock 1.12 几何 JSON（simplebedrockmodel 可直接读）。

为什么需要这个脚本：
  项目里没有任何「bedrock 模型加载器」，唯一的现成实现是女仆模组自带的
  com.github.tartaricacid.simplebedrockmodel（AbstractBedrockEntityModel），
  它吃的是 Bedrock 1.12 几何 JSON（minecraft:geometry / bones / cubes / uv 对象）。
  而 .bbmodel 只是 Blockbench 的工程格式，两边字段名不一样，所以要转一道。

转换规则：
  1. bbmodel 的 group  -> bedrock 的 bone（pivot 直接用 group.origin）
  2. bbmodel 的 element -> bedrock 的 cube（origin=from，size=to-from，
     uv 用 per-face 对象：uv + uv_size，允许多边形 uv 为负）
  3. 元素自带的 rotation/origin -> cube 的 rotation/pivot
  4. 这个模型作者把左右写反了（RightArm 在 +X，与 YSM 官方模型相反），
     所以全局把 Left/Right 前缀互换，再把 6 个动画根骨重命名成
     head / body / leftArm / rightArm / leftLeg / rightLeg，
     并把它们从躯干链上摘下来当根骨 —— 因为原版 HumanoidModel 里
     头/手臂 是 root 的兄弟，不是 body 的子节点（torso 旋转不能带着头一起转）。
"""
import base64
import io
import json
import math
import os
import sys

ANIM_ROOTS = {
    "UpBody": "body",
    "Head": "head",
    "LeftArm": "leftArm",
    "RightArm": "rightArm",
    "LeftLeg": "leftLeg",
    "RightLeg": "rightLeg",
}

# 躯干链：AllBody 下面除了 UpBody 还有 DownBody（腿/裙），要单独挂到 body 上
TORSO_CHAINS = ["DownBody"]


def swap_lr(name):
    if name.startswith("Left"):
        return "Right" + name[4:]
    if name.startswith("Right"):
        return "Left" + name[5:]
    return name


def rotate_point(point, pivot, rotation):
    """元素绕自己 origin 的旋转（与女仆加载器的 rotateZYX 一致：先 X 后 Y 再 Z）。"""
    x, y, z = (point[i] - pivot[i] for i in range(3))
    rx, ry, rz = (math.radians(v) for v in rotation)
    y, z = y * math.cos(rx) - z * math.sin(rx), y * math.sin(rx) + z * math.cos(rx)
    x, z = x * math.cos(ry) + z * math.sin(ry), -x * math.sin(ry) + z * math.cos(ry)
    x, y = x * math.cos(rz) - y * math.sin(rz), x * math.sin(rz) + y * math.cos(rz)
    return (x + pivot[0], y + pivot[1], z + pivot[2])


def to_face_uv(faces):
    out = {}
    for face, data in faces.items():
        u1, v1, u2, v2 = data["uv"]
        out[face] = {
            "uv": [round(u1, 4), round(v1, 4)],
            "uv_size": [round(u2 - u1, 4), round(v2 - v1, 4)],
        }
    return out


def main(src, out_json, out_png):
    model = json.load(io.open(src, encoding="utf-8"))
    groups = {g["uuid"]: g for g in model["groups"]}
    elements = {e["uuid"]: e for e in model["elements"]}

    # bbmodel 的层级只存在 outliner 里，groups[].children 永远是空的
    nodes = {}

    def index(node):
        if isinstance(node, dict):
            nodes[node["uuid"]] = node
            for child in node.get("children", []) or []:
                index(child)

    for root in model["outliner"]:
        index(root)

    def children_of(uuid):
        return (nodes.get(uuid) or {}).get("children", []) or []

    bones = []
    emitted = set()

    def emit(group, parent_name, force_name=None):
        uuid = group["uuid"]
        if uuid in emitted:
            return
        emitted.add(uuid)

        name = force_name or swap_lr(group.get("name") or "bone")
        parent = None if name in ANIM_ROOTS.values() else parent_name

        cubes = []
        for child in children_of(uuid):
            if not isinstance(child, str):
                continue
            el = elements.get(child)
            if el is None:
                continue
            cube = {
                "origin": [round(v, 4) for v in el["from"]],
                "size": [round(el["to"][i] - el["from"][i], 4) for i in range(3)],
                "uv": {
                    k: v for k, v in to_face_uv(el["faces"]).items()
                },
            }
            rot = el.get("rotation")
            if rot and any(abs(v) > 1e-6 for v in rot):
                # 女仆的加载器把 y 翻成向下（24 - y），但旋转只做角度转弧度，
                # x / z 没跟着翻。所以这里先把 x / z 取反，渲染结果才和 Blockbench 一致，
                # 否则手臂会往身体里面摆。
                cube["rotation"] = [round(-rot[0], 4), round(rot[1], 4), round(-rot[2], 4)]
                cube["pivot"] = [round(v, 4) for v in el["origin"]]
            cubes.append(cube)

        bone = {"name": name, "pivot": [round(v, 4) for v in group["origin"]]}
        if parent:
            bone["parent"] = parent
        if cubes:
            bone["cubes"] = cubes
        bones.append(bone)

        for child in children_of(uuid):
            if isinstance(child, str):
                continue
            sub = groups.get(child["uuid"])
            if sub is None:
                continue
            sub_name = swap_lr(sub.get("name") or "")
            emit(sub, name, ANIM_ROOTS.get(sub_name))

    # 从 UpBody 起把整条躯干链走一遍（头/手臂会在里面被摘成根骨）
    up_body = next(g for g in model["groups"] if g.get("name") == "UpBody")
    emit(up_body, None, "body")

    # DownBody（腿 + 裙）挂在 body 下面，两条腿同样被摘成根骨
    all_body = next(g for g in model["groups"] if g.get("name") == "AllBody")
    for child in children_of(all_body["uuid"]):
        if isinstance(child, str):
            continue
        sub = groups.get(child["uuid"])
        if sub and swap_lr(sub.get("name") or "") in TORSO_CHAINS:
            emit(sub, "body")

    # 兜底：还有没走到的动画根骨（比如作者把手臂挪到别处），直接补上
    for g in model["groups"]:
        name = swap_lr(g.get("name") or "")
        if name in ANIM_ROOTS and g["uuid"] not in emitted:
            emit(g, None, ANIM_ROOTS[name])

    # 手持物品的挂点：手掌网格中心。
    # 注意两点：
    #   1. cube 的 from/to 是「旋转前」的，必须连 rotation 一起算；
    #   2. 要按「渲染空间」算 —— 女仆的加载器把 y 翻成向下，旋转却原样用，
    #      所以这里也用导出后的 rotation，在 y 向下的空间里旋转，再把 y 翻回去。
    for hand_name, grip_name in (("RightHand", "RightGrip"), ("LeftHand", "LeftGrip")):
        hand = next((b for b in bones if b["name"] == hand_name), None)
        if not hand or not hand.get("cubes"):
            continue
        low = [1e9] * 3
        high = [-1e9] * 3
        for cube in hand["cubes"]:
            origin = cube["origin"]
            size = cube["size"]
            pivot = cube.get("pivot")
            for mask in range(8):
                point = [
                    origin[i] + (size[i] if mask & (1 << i) else 0)
                    for i in range(3)
                ]
                # 转到渲染空间（y 向下）
                point = [point[0], -point[1], point[2]]
                if pivot is not None:
                    rotated_pivot = [pivot[0], -pivot[1], pivot[2]]
                    point = rotate_point(point, rotated_pivot, cube["rotation"])
                for i in range(3):
                    low[i] = min(low[i], point[i])
                    high[i] = max(high[i], point[i])
        center = [(low[i] + high[i]) / 2 for i in range(3)]
        bones.append({
            "name": grip_name,
            "parent": hand_name,
            "pivot": [round(center[0], 4), round(-center[1], 4), round(center[2], 4)],
        })

    # 只保留有 cube、作为父节点、或者是物品挂点的骨骼
    keep = {b["name"] for b in bones if b.get("cubes")}
    keep.update({"RightGrip", "LeftGrip"})
    changed = True
    while changed:
        changed = False
        for b in bones:
            if b.get("parent") and b["parent"] not in keep:
                keep.add(b["parent"])
                changed = True
    bones = [b for b in bones if b["name"] in keep]

    # 可见包围盒（只用于 getRenderBoundingBox，不必精确）
    lo = [1e9] * 3
    hi = [-1e9] * 3
    for el in model["elements"]:
        for i in range(3):
            lo[i] = min(lo[i], el["from"][i])
            hi[i] = max(hi[i], el["to"][i])

    tex_w = model["resolution"]["width"]
    tex_h = model["resolution"]["height"]

    geometry = {
        "format_version": "1.12.0",
        "minecraft:geometry": [
            {
                "description": {
                    "identifier": "geometry.phantom_sakura",
                    "texture_width": tex_w,
                    "texture_height": tex_h,
                    "visible_bounds_width": round(hi[0] - lo[0], 2),
                    "visible_bounds_height": round(hi[1] - lo[1], 2),
                    "visible_bounds_offset": [
                        round((hi[0] + lo[0]) / 2, 2),
                        round((hi[1] + lo[1]) / 2, 2),
                        round((hi[2] + lo[2]) / 2, 2),
                    ],
                },
                "bones": bones,
            }
        ],
    }

    os.makedirs(os.path.dirname(out_json), exist_ok=True)
    with io.open(out_json, "w", encoding="utf-8") as f:
        json.dump(geometry, f, ensure_ascii=False, separators=(",", ":"))

    tex = model["textures"][0]["source"]
    png = base64.b64decode(tex.split(",", 1)[1])
    os.makedirs(os.path.dirname(out_png), exist_ok=True)
    with open(out_png, "wb") as f:
        f.write(png)

    print("bones:", len(bones))
    print("cubes:", sum(len(b.get("cubes", [])) for b in bones))
    print("json:", out_json, os.path.getsize(out_json) // 1024, "KB")
    print("png :", out_png, len(png) // 1024, "KB")


if __name__ == "__main__":
    if len(sys.argv) != 4:
        print("usage: bbmodel_to_bedrock.py <in.bbmodel> <out.json> <out.png>")
        raise SystemExit(2)
    main(sys.argv[1], sys.argv[2], sys.argv[3])
