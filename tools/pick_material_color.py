# -*- coding: utf-8 -*-
"""
从锭的贴图里取一个材料色（给匠魂的 tinkering/materials/<id>.json 用）。

取色规则是照匠魂官方反推的：
  assets/tconstruct/tinkering/materials/iron.json 的 color = "FFD8D8D8"
  原版 iron_ingot.png 里出现次数最多的不透明色 = #D8D8D8       ← 逐位相同
  gold 同理（官方 FFFDF55F / 贴图 #FDF55F）
所以「单色块风格」的锭直接取众数；「渐变异色」的锭（贴图颜色种类多）取众数会得到一块死黑，
这类改取不透明像素的平均色，再按模板平均亮度 0.59 补回来。

用法：
    python tools/pick_material_color.py <贴图.png> [更多.png ...]
    给出行:  路径  取法  #RRGGBB
"""

import collections
import sys

from PIL import Image


def pick(path):
    image = Image.open(path).convert("RGBA")
    opaque = [(r, g, b) for (r, g, b, a) in image.getdata() if a > 8]
    if not opaque:
        return None, "透明图", 0

    uniq = len(set(opaque))
    if uniq <= 12:
        # 单色块：官方就是取众数
        return collections.Counter(opaque).most_common(1)[0][0], "mode", uniq

    # 模板平均亮度实测 0.59（small_blade.png 纯灰度、最亮 1.00），补回来才和锭的观感对齐
    avg = tuple(min(255, round(sum(c[i] for c in opaque) / len(opaque) / 0.59)) for i in range(3))
    return avg, "avg/0.59", uniq


def main(argv):
    if len(argv) < 2:
        print(__doc__)
        return 1
    for path in argv[1:]:
        color, method, uniq = pick(path)
        if color is None:
            print("%s  跳过（%s）" % (path, method))
            continue
        print("%s  %s(uniq=%d)  #%02X%02X%02X" % (path, method, uniq, color[0], color[1], color[2]))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
