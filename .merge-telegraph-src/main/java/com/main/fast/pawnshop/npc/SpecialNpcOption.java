package com.main.fast.pawnshop.npc;

import net.minecraft.network.chat.Component;

/**
 * 特殊 NPC 对话框里的一个选项。
 *
 * @param id      选项 id，{@link SpecialNpc#onChoose} 里按它分支
 * @param label   按钮上的字
 * @param hint    按钮下面那行灰字（说明 / 代价），空组件表示不画
 * @param enabled 不可点时置灰（比如星银不够时的「付租」）
 */
public record SpecialNpcOption(String id, Component label, Component hint, boolean enabled) {

    public SpecialNpcOption {
        label = label == null ? Component.empty() : label;
        hint = hint == null ? Component.empty() : hint;
    }

    public static SpecialNpcOption of(String id, Component label) {
        return new SpecialNpcOption(id, label, Component.empty(), true);
    }

    public static SpecialNpcOption of(String id, Component label, Component hint, boolean enabled) {
        return new SpecialNpcOption(id, label, hint, enabled);
    }
}
