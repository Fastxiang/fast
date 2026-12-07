package com.main.fast.arena;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Rotation;

import java.util.List;

/**
 * 副本维度（{@code fast:boss_arena}）里各 BOSS 副本该用哪张地图。
 *
 * <p>口径：</p>
 * <ul>
 *   <li><b>第一章</b>（fast16 僵尸召唤者 / fast19 铁铸巨像）→ 只从两张 50×50 量级的小图里摇：
 *       日轮庭、潮痕晶窟；</li>
 *   <li><b>第二章起</b>（fast37 ~ fast46）→ 只从三张 100×100 的大图里摇：潮线公园、花见溪、烬环裂谷；</li>
 *   <li><b>fast47 勇者副本</b> → 折誓之庭，专属，不给别人用。</li>
 * </ul>
 *
 * <p>每开一次场地取一个随机种子，先和池里每张图自己的 {@code level.dat} 种子混合，再选图 / 选朝向：
 * 同一个副本这次可能是日轮庭、下次可能是潮痕晶窟，但永远只在本章的池子里。</p>
 */
public final class ArenaMaps {

    // 第一章（50×50 量级）
    private static final ArenaMap solarCourt = new ArenaMap("solar_court",          // 日轮庭 · 四境竞技场
            new ResourceLocation("fast", "arena/solar_court"), 0xD16181315742BAC2L, 1);
    private static final ArenaMap tideCrystal = new ArenaMap("tide_crystal",       // 潮痕晶窟
            new ResourceLocation("fast", "arena/tide_crystal"), 0x9199FAA76D8C2B09L, 1);

    // 第二章起（100×100）
    private static final ArenaMap tidePark = new ArenaMap("tide_park",             // 潮线公园 · 现代滨水副本
            new ResourceLocation("fast", "arena/tide_park"), 0x854ADCB8B3E9E966L, 2);
    private static final ArenaMap hanamiStream = new ArenaMap("hanami_stream",     // 花见溪 · 百格樱山参道
            new ResourceLocation("fast", "arena/hanami_stream"), 0x17C89211794C744DL, 2);
    private static final ArenaMap emberRift = new ArenaMap("ember_rift",           // 烬环裂谷
            new ResourceLocation("fast", "arena/ember_rift"), 0x8521F1237BE6106DL, 2);

    // 勇者副本专属
    private static final ArenaMap oathCourt = new ArenaMap("oath_court",           // 折誓之庭 · 昔日勇者的决斗场
            new ResourceLocation("fast", "arena/oath_court"), 0x07456D7C5C856B37L, 3);

    private static final List<ArenaMap> chapterOne = List.of(solarCourt, tideCrystal);
    private static final List<ArenaMap> laterChapters = List.of(tidePark, hanamiStream, emberRift);

    /** 第一章里进竞技场的两个 BOSS 本，顺序和 {@link #chapterOne} 一一对应 */
    private static final List<String> chapterOneBosses = List.of("fast16", "fast19");

    /** 勇者副本：折誓之庭只给它 */
    private static final String heroDungeon = "fast47";

    private ArenaMaps() {
    }

    /**
     * 用「一局一个」的随机种子挑图：章节池不变，池里哪张、什么朝向每局重新摇。
     *
     * <p>种子不是凭空来的：先把这一局的随机数和池里每张图自己的 {@code level.dat} 种子依次混合，
     * 再取模选图，所以 zip 里的种子仍然参与决定。同一个随机种子会得到稳定结果，日志里会打出来，方便复现。</p>
     *
     * @param seed 本局随机种子（{@link ArenaStructures} 每次开场地时从世界随机源取一个）
     */
    public static ArenaMap pick(String dungeonId, long seed) {
        if (dungeonId == null || dungeonId.isEmpty()) return null;
        if (heroDungeon.equals(dungeonId)) return oathCourt;

        List<ArenaMap> pool = chapterOneBosses.contains(dungeonId) ? chapterOne : laterChapters;
        long mixed = mixPool(pool, seed);
        return pool.get((int) Math.floorMod(mixed, pool.size()));
    }

    /**
     * 朝向：同一局随机种子决定，0° / 90° / 180° / 270° 各占一份。
     *
     * <p>结构里有南门 / 南侧入口，旋转后 {@link ArenaStructures} 会把出生点
     * 跟着转到对应的那一边，不会把人塞进墙里。</p>
     */
    public static Rotation rotationFor(long seed) {
        int index = (int) Math.floorMod(mix64(seed ^ 0xA5A5A5A5A5A5A5A5L) >>> 17, 4L);
        return switch (index) {
            case 1 -> Rotation.CLOCKWISE_90;
            case 2 -> Rotation.CLOCKWISE_180;
            case 3 -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    /** 把本局随机种子和池里每张图的种子依次混合，池子换了结果就换 */
    private static long mixPool(List<ArenaMap> pool, long seed) {
        long mixed = seed;
        for (ArenaMap map : pool) {
            mixed = mix64(mixed ^ map.seed());
        }
        return mixed;
    }

    /** SplitMix64 收尾混合：种子只在这里参与，保证同一输入永远同一结果 */
    private static long mix64(long value) {
        value = (value ^ (value >>> 30)) * 0xBF58476D1CE4E5B9L;
        value = (value ^ (value >>> 27)) * 0x94D049BB133111EBL;
        return value ^ (value >>> 31);
    }
}
