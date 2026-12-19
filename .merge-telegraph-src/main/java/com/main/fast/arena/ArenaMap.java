package com.main.fast.arena;

import net.minecraft.resources.ResourceLocation;

/**
 * 一张 BOSS 战场地地图（AI 建筑师导出的原版结构模板）。
 *
 * <p>{@code seed} 是这张图导出时存档里带的世界种子。模板本身只有一个固定形态，
 * 所以这份种子在这里当「指纹」用：</p>
 * <ul>
 *   <li>同一章有多张图时，用它和图 id 混出一个稳定分数，决定这个副本落在哪张图上；</li>
 *   <li>再用它混出朝向，让同一个副本每次开场的朝向不总是正面朝南。</li>
 * </ul>
 *
 * <p>换图 / 重新用别的种子生成一张图时，只要把这里的种子换成新的，
 * 分配和朝向会跟着一起变，不需要动 {@link ArenaMaps} 的选择逻辑。</p>
 *
 * @param id        内部 id（日志用）
 * @param structure 结构模板 id，对应 {@code data/fast/structures/arena/<name>.nbt}
 * @param seed      这张图导出时的世界种子
 * @param chapter   章节：1 = 50×50 量级，2 = 100×100，3 = 勇者副本专属
 */
public record ArenaMap(String id, ResourceLocation structure, long seed, int chapter) {
}
