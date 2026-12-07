# -*- coding: utf-8 -*-
"""
给新增匠魂材料生成「部件专属贴图」，让工具颜色和锭完全一致。

背景（反编译 MaterialRenderInfo#getSprite 得出）：
    if (texture != null) { 找 <part>_<suffix(texture)>，命中就返回，vertexColor = -1（不染色） }
    for (fallback : fallbacks) { 找 <part>_<fallback>，命中就染色 }
    兜底：<part> 本体，染色
所以只要能提供 <part>_fast_<material>.png，并把材料 json 的 texture 写成 "fast:<material>"，
匠魂就会用这张图、**不再乘 color**，颜色完全由我们画。

绘制规则：**累积分布匹配**（CDF matching）。
    模板是纯灰度（pickaxe/head.png 只有 63 / 102 / 140 / 178 / 216 / 255 六档），
    每档按它在模板里的**像素占比**算出 CDF 中点，再去锭贴图的亮度分布里取同分位的那颗色。
    这样「工具 40% 的像素是这一档」和「锭 40% 的像素是那一档」对得上，明暗分布一致，
    不会出现「模板最暗档 × 众数色 = 一片死黑」（下界合金就是这么被画黑的）。

用法：
    python tools/gen_material_part_textures.py
"""

import io
import json
import os
import zipfile

from PIL import Image

TACONSTRUCT = ("D:/Minecraft/异界随行诗/.minecraft/versions/otherworld_traveling_poems"
               "/mods/TConstruct-1.20.1-3.11.2.166.jar")
MODS = "D:/Minecraft/异界随行诗/.minecraft/versions/otherworld_traveling_poems/mods"
OUT = ("D:/Minecraft/异界随行诗/.minecraft/versions/otherworld_traveling_poems"
       "/kubejs/assets/tconstruct/textures")
TMP = "D:/Minecraft/fast_mod/fast-forge-1.20.1-47.4.0/build/tmp/part_tex"

INGOTS = {
    "netherite": ("client", "assets/minecraft/textures/item/netherite_ingot.png"),
    "mithril": ("irons", "assets/irons_spellbooks/textures/item/mithril_ingot.png"),
    "ignitium": ("cataclysm", "assets/cataclysm/textures/item/ignitium_ingot.png"),
    "witherite": ("cataclysm", "assets/cataclysm/textures/item/witherite_ingot.png"),
    "enderite": ("cataclysm", "assets/cataclysm/textures/item/enderite_ingot.png"),
    "ancient_metal": ("cataclysm", "assets/cataclysm/textures/item/ancient_metal_ingot.png"),
    "black_steel": ("cataclysm", "assets/cataclysm/textures/item/black_steel_ingot.png"),
    "cursium": ("cataclysm", "assets/cataclysm/textures/item/cursium_ingot.png"),
}

JARS = {
    "client": "D:/Minecraft/异界随行诗/.minecraft/libraries/net/minecraft/client/"
              "1.20.1-20230612.114412/client-1.20.1-20230612.114412-extra.jar",
    "irons": next((os.path.join(MODS, f) for f in os.listdir(MODS)
                   if "irons_spellbooks-1.20.1" in f), None),
    "cataclysm": next((os.path.join(MODS, f) for f in os.listdir(MODS)
                       if "L_Enders_Cataclysm" in f), None),
}


def luminance(r, g, b):
    return 0.299 * r + 0.587 * g + 0.114 * b


def load_palette(ingot_path):
    """锭贴图的全部不透明像素，按亮度升序（保留重复，用来做累积分布）。"""
    image = Image.open(ingot_path).convert("RGBA")
    colors = [(r, g, b) for (r, g, b, a) in image.getdata() if a > 8]
    colors.sort(key=lambda c: luminance(*c))
    return colors


def build_mapping(template, palette):
    """
    模板灰阶 -> 锭颜色，累积分布匹配。

    之前直接拿「灰阶 / 255」当分位是错的：模板 40% 的像素是灰阶 63，只有 0.25 分位，
    乘出来一片死黑；可锭上占同样大头的颜色（下界合金 #31292A）亮得多。
    改成按像素占比算 CDF 中点，再去锭的亮度分布里取同分位色。
    """
    source = template.load()
    counts = {}
    for y in range(template.height):
        for x in range(template.width):
            r, g, b, a = source[x, y]
            if a == 0:
                continue
            value = int(round(luminance(r, g, b)))
            if value < 5:
                continue
            counts[value] = counts.get(value, 0) + 1

    total = sum(counts.values())
    last = len(palette) - 1
    values = sorted(counts)
    mapping = {}
    seen = 0
    for value in values:
        count = counts[value]
        middle = (seen + count / 2.0) / total
        mapping[value] = palette[min(last, int(middle * last + 0.5))]
        seen += count

    # 首尾两档做极值锚定：纯 CDF 是按像素占比对齐的，模板最高档往往只占百分之几，
    # 只能取到锭的 97% 分位，摸不到真正的亮色（黑钢就差了 50 点亮度）。
    # 模板最暗档 → 锭最暗色，最亮档 → 锭最亮色，中间仍是 CDF。
    if len(values) >= 2:
        mapping[values[0]] = palette[0]
        mapping[values[-1]] = palette[last]
    return mapping


def recolor(template, mapping, palette):
    """按映射表重绘；纯黑轮廓保持黑。"""
    source = template.load()
    out = Image.new("RGBA", template.size, (0, 0, 0, 0))
    target = out.load()
    fallback = palette[-1]
    for y in range(template.height):
        for x in range(template.width):
            r, g, b, a = source[x, y]
            if a == 0:
                continue
            value = int(round(luminance(r, g, b)))
            if value < 5:
                target[x, y] = (0, 0, 0, a)
                continue
            pr, pg, pb = mapping.get(value, fallback)
            target[x, y] = (pr, pg, pb, a)
    return out


def base_templates():
    """
    真正会被 tool 模型当 base 用到的贴图。

    从 models/item/**.json 的 "textures" 里收（都是 tconstruct:item/tool/xxx），
    再对回 textures/<path>.png。匠魂给每张这样的 base 找 <base>_<suffix>，
    所以只要把这些都画一遍，成品工具/盔甲/弹药/部件就全覆盖了。
    """
    z = zipfile.ZipFile(TACONSTRUCT)
    names = set(z.namelist())
    paths = set()
    for name in names:
        if not (name.startswith("assets/tconstruct/models/item/") and name.endswith(".json")):
            continue
        try:
            data = json.loads(z.read(name).decode("utf-8"))
        except Exception:
            continue
        textures = data.get("textures")
        if not isinstance(textures, dict):
            continue
        for value in textures.values():
            if isinstance(value, str) and value.startswith("tconstruct:item/tool/"):
                paths.add(value.split(":", 1)[1])

    out = []
    for path in sorted(paths):
        png = "assets/tconstruct/textures/%s.png" % path
        if png in names:
            out.append(png)
    return out


def extract(zf, name, folder):
    if not os.path.isdir(folder):
        os.makedirs(folder)
    path = os.path.join(folder, os.path.basename(name))
    with io.open(path, "wb") as f:
        f.write(zf.read(name))
    return path


def main():
    if not os.path.isdir(TMP):
        os.makedirs(TMP)
    if not os.path.isdir(OUT):
        os.makedirs(OUT)

    templates = base_templates()
    print("基础模板 %d 个" % len(templates))
    tcon = zipfile.ZipFile(TACONSTRUCT)

    total = 0
    for material, (jar_key, ingot_name) in INGOTS.items():
        ingot_jar = zipfile.ZipFile(JARS[jar_key])
        ingot_path = extract(ingot_jar, ingot_name, os.path.join(TMP, "ingot"))
        palette = load_palette(ingot_path)

        for name in templates:
            template_path = extract(tcon, name, os.path.join(TMP, "template"))
            template = Image.open(template_path).convert("RGBA")
            mapping = build_mapping(template, palette)
            colored = recolor(template, mapping, palette)

            rel = name[len("assets/tconstruct/textures/"):-4]
            out_path = os.path.join(OUT, rel + "_fast_" + material + ".png")
            out_dir = os.path.dirname(out_path)
            if not os.path.isdir(out_dir):
                os.makedirs(out_dir)
            colored.save(out_path)
            total += 1
        print("  %-14s 调色板 %3d 像素 -> %d 张" % (material, len(palette), len(templates)))

    print("共写出 %d 张到 %s" % (total, OUT))


if __name__ == "__main__":
    main()
