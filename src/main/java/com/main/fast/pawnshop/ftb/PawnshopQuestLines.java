package com.main.fast.pawnshop.ftb;

import dev.ftb.mods.ftbquests.quest.BaseQuestFile;
import dev.ftb.mods.ftbquests.quest.Chapter;
import dev.ftb.mods.ftbquests.quest.ChapterGroup;
import dev.ftb.mods.ftbquests.quest.QuestObjectBase;
import dev.ftb.mods.ftbquests.quest.TeamData;

/**
 * 当铺任务线与主世界任务线的划分。
 *
 * <p>任务内容本身仍然只有一份 FTB Quests 数据，这里用「章节组」做维度归属：
 * 归入当铺组的章节整条线只属于当铺维度，其余章节只属于主世界。
 * 章节组 id 固定，客户端从同步下来的章节组里也能识别，不需要额外同步。</p>
 */
public final class PawnshopQuestLines {

    /** 当铺任务线章节组的固定 id。 */
    public static final long GROUP_ID = 0x4641535450510001L;

    /** 章节组标题（FTB Quests 的 {key} 会走原版语言表）。 */
    public static final String GROUP_TITLE = "{fast.pawnshop.quest_group}";

    private PawnshopQuestLines() {
    }

    /** 服务器加载任务数据后确保「当铺任务线」组存在。 */
    public static void ensureGroup(BaseQuestFile file) {
        if (file == null || file.getBase(GROUP_ID) instanceof ChapterGroup) {
            return;
        }
        ChapterGroup group = new ChapterGroup(GROUP_ID, file);
        group.setRawTitle(GROUP_TITLE);
        group.onCreated();
        file.refreshIDMap();
        file.markDirty();
    }

    /** 章节是否属于当铺任务线。 */
    public static boolean isPawnshopChapter(Chapter chapter) {
        return chapter != null && chapter.getGroup() != null && chapter.getGroup().id == GROUP_ID;
    }

    /** 任务/任务目标/奖励等对象是否挂在当铺任务线下。 */
    public static boolean isPawnshopObject(QuestObjectBase object) {
        return object != null && isPawnshopChapter(object.getQuestChapter());
    }

    /** 这份进度是否是当铺维度专用的那份。 */
    public static boolean isPawnshopTeam(TeamData data) {
        return data != null && PawnshopQuestBridge.isPawnshopTeamId(data.getTeamId());
    }

    /** 服务端：进度归属与任务归属是否跨维度。 */
    public static boolean dimensionMismatch(TeamData data, QuestObjectBase object) {
        return isPawnshopTeam(data) != isPawnshopObject(object);
    }
}
