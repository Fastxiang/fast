# -*- coding: utf-8 -*-
"""旧货 / 收藏品 经济核对工具（对照《gpt6.3 整合包方向案》A-4 旧货价格设计）。

用法：
    python tools/pawnshop_junk_balance.py

读取：
    src/main/resources/data/fast/pawnshop/data.json        # basePrices（实际生效价）
    src/main/resources/data/fast/pawnshop/junk_pools.json  # 旧货产物池、referencePrice、权重
计算每条处理路线的「大量处理后的平均产出价值」，除以旧货自身价格得到倍率，
与方向案 A-4 的目标区间比较：

    直接出售        100%
    手动清洗        115% ~ 135%
    手动拆解        110% ~ 130%
    机械清洗        115% ~ 140%
    机械拆解        140% ~ 170%
    维修（扣耗材）  150% ~ 190%
    随机开箱        110% ~ 150%

抽取逻辑与 Java 的 JunkPools.roll 保持一致：
  - draws 区间均匀取件数；entries 按 weight 归一化（每次抽取独立）
  - maxPerPack 限制每包最多拿到几件（收藏品 1 件）—— 精确 DP
  - unique（麻袋）无放回 —— 蒙特卡洛（40 万次，固定种子）
  - themeDraw 先按主题 weight 抽一个主题再在主题内抽
"""
import io
import json
import os
import random
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DATA = os.path.join(ROOT, "src", "main", "resources", "data", "fast", "pawnshop", "data.json")
POOLS = os.path.join(ROOT, "src", "main", "resources", "data", "fast", "pawnshop", "junk_pools.json")

# 维修路线的耗材市场价值（方向案 A-4：维修要「扣除耗材后」再算收益）
REPAIR_MATERIAL_COST = 60

TARGET = {
    "清洗手动": (1.15, 1.35),
    "清洗机械": (1.15, 1.40),
    "拆解手动": (1.10, 1.30),
    "拆解机械": (1.40, 1.70),
    "维修": (1.50, 1.90),
    "开箱": (1.10, 1.50),
}
LABEL = {"fast:dusty_ore": "蒙尘的矿石", "fast:muddy_antique": "沾泥的古物", "fast:rusty_parts": "生锈的机械零件",
         "fast:old_furniture": "废旧家具", "fast:broken_machine": "损坏的机械设备", "fast:unclaimed_parcel": "无人认领的快递",
         "fast:junk_sack": "装满杂物的麻袋", "fast:industrial_crate": "封存的工业箱"}
KIND = {"fast:dusty_ore": "清洗", "fast:muddy_antique": "清洗", "fast:rusty_parts": "清洗",
        "fast:old_furniture": "拆解", "fast:broken_machine": "拆解"}
COLLECTIBLES = ["fast:stopped_watch", "fast:old_radio", "fast:chipped_teacup", "fast:faded_family_album",
                "fast:brass_gear_mk1", "fast:factory_nameplate", "fast:steam_pressure_gauge", "fast:retired_worker_medal",
                "fast:drift_bottle", "fast:foreign_coin", "fast:unsent_postcard", "fast:faded_travel_map"]


def load():
    data = json.load(io.open(DATA, encoding="utf-8"))
    pools = json.load(io.open(POOLS, encoding="utf-8"))["pools"]
    return data, pools


def simple_mean(entries, lo, hi, price):
    total = sum(e["weight"] for e in entries)
    per = 0.0
    for e in entries:
        c_lo, c_hi = e["count"]
        per += (e["weight"] / total) * ((c_lo + c_hi) / 2.0) * price(e["item"])
    return per * ((lo + hi) / 2.0)


def capped_dp(entries, lo, hi, price):
    """maxPerPack 上限的精确 DP：状态 = (已抽满的条目掩码, 累计价值) -> 概率。"""
    dist = {(0, 0): 1.0}
    means = {}
    for k in range(hi + 1):
        if k >= lo:
            means[k] = sum(v * p for (_, v), p in dist.items())
        if k == hi:
            break
        nxt = {}
        for (mask, val), prob in dist.items():
            avail = [i for i, e in enumerate(entries)
                     if e.get("maxPerPack", 0) == 0 or not (mask >> i) & 1]
            tot = sum(entries[i]["weight"] for i in avail)
            if tot <= 0:
                continue
            for i in avail:
                e = entries[i]
                mp = e.get("maxPerPack", 0)
                w = e["weight"] / tot
                c_lo, c_hi = e["count"]
                choices = [c for c in range(c_lo, c_hi + 1)]
                if mp:
                    choices = [min(c, mp) for c in choices if min(c, mp) > 0]
                if not choices:
                    continue
                q = 1.0 / len(choices)
                for c in choices:
                    nm = mask | ((1 << i) if mp else 0)
                    key = (nm, val + c * price(e["item"]))
                    nxt[key] = nxt.get(key, 0.0) + prob * w * q
        dist = nxt
    return sum(means[k] for k in range(lo, hi + 1)) / (hi - lo + 1)


def unique_monte(entries, lo, hi, price, trials=400000, seed=20261214):
    rng = random.Random(seed)
    total = 0.0
    for _ in range(trials):
        k = rng.randint(lo, hi)
        avail = list(range(len(entries)))
        v = 0
        for _ in range(k):
            s = sum(entries[i]["weight"] for i in avail)
            r = rng.random() * s
            acc = 0.0
            pick = avail[-1]
            for i in avail:
                acc += entries[i]["weight"]
                if acc >= r:
                    pick = i
                    break
            e = entries[pick]
            c_lo, c_hi = e["count"]
            v += rng.randint(c_lo, c_hi) * price(e["item"])
            avail.remove(pick)
        total += v
    return total / trials


def route_mean(route, price):
    lo, hi = route["draws"]
    if route.get("themeDraw"):
        tot = sum(t["weight"] for t in route["themes"])
        return sum(t["weight"] / tot * route_mean({"draws": route["draws"], "entries": t["entries"]}, price)
                   for t in route["themes"])
    entries = route["entries"]
    if route.get("unique"):
        return unique_monte(entries, lo, hi, price)
    if any(e.get("maxPerPack", 0) > 0 for e in entries):
        return capped_dp(entries, lo, hi, price)
    return simple_mean(entries, lo, hi, price)


def route_base(route, price):
    """去掉收藏品条目后的期望（用来衡量收藏品在期望里占多少）。"""
    clone = json.loads(json.dumps(route))
    if clone.get("themeDraw"):
        for t in clone["themes"]:
            t["entries"] = [e for e in t["entries"] if e["item"] not in COLLECTIBLES]
    else:
        clone["entries"] = [e for e in clone["entries"] if e["item"] not in COLLECTIBLES]
    return route_mean(clone, price)


def classify(item, route):
    if route == "repair":
        return "维修"
    kind = KIND.get(item, "开箱")
    if kind == "开箱":
        return "开箱"
    return kind + ("手动" if route == "manual" else "机械")


def main():
    data, pools = load()
    P = data["basePrices"]
    price = lambda i: P.get(i, 0)

    problems = []
    print("旧货         路线     类别     价格    期望值   倍率     目标区间   判定  收藏贡献")
    print("-" * 86)
    for item, pool in pools.items():
        ref = pool["referencePrice"]
        if price(item) != ref:
            problems.append(f"{item}: junk_pools.referencePrice={ref} 与 data.json basePrices={price(item)} 不一致")
        for rname, route in pool["routes"].items():
            mean = route_mean(route, price)
            base = route_base(route, price)
            if rname == "repair":
                mean -= REPAIR_MATERIAL_COST
                base -= REPAIR_MATERIAL_COST
            cat = classify(item, rname)
            t = TARGET[cat]
            ratio = mean / ref
            ok = t[0] <= ratio <= t[1]
            if not ok:
                problems.append(f"{LABEL[item]}·{rname}: 倍率 {ratio*100:.1f}% 不在 {t[0]*100:.0f}~{t[1]*100:.0f}%")
            print(f"{LABEL[item]:<10}{rname:<8}{cat:<7}{ref:>5}{mean:>9.1f}{ratio*100:>7.1f}%  "
                  f"{t[0]*100:>3.0f}~{t[1]*100:<3.0f}% {('OK' if ok else '越界'):<4}  "
                  f"{max(0.0, mean - base):>6.1f}")

    # 同一件旧货：机械应不低于手动（清洗类允许小幅差，拆解类必须明显更高）
    for item, pool in pools.items():
        rs = pool["routes"]
        if "manual" in rs and "machine" in rs:
            man = route_mean(rs["manual"], price)
            mac = route_mean(rs["machine"], price)
            kind = KIND.get(item, "")
            if kind == "拆解" and mac <= man:
                problems.append(f"{LABEL[item]}: 机械拆解 {mac:.1f} 不高于手动拆解 {man:.1f}")

    print("\n收藏品价格（应为稀有档，且高于任何旧货本身价格）：")
    for c in COLLECTIBLES:
        print(f"  {c:<34}{price(c)}")
    for c in COLLECTIBLES:
        if price(c) < 200:
            problems.append(f"{c}: 收藏品价 {price(c)} 低于稀有档下限 200")

    if problems:
        print("\n⚠ 不符合方向案：")
        for p in problems:
            print("  - " + p)
    else:
        print("\n✓ 全部旧货路线倍率都在方向案 A-4 区间内，收藏品价格在稀有档内。")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
