package com.main.fast.compat.jei;

import net.minecraft.client.gui.Font;

import java.util.ArrayList;
import java.util.List;

/**
 * JEI 卡片里的纯文本排版工具。
 *
 * <p>不用 {@code Font#split}：那个返回 {@code FormattedCharSequence}，拿不到纯文本，
 * 没法在末行补省略号。这里的描述都是无格式文本，自己折行更可控。</p>
 */
public final class FastJeiText {

    private static final String ELLIPSIS = "…";

    private FastJeiText() {
    }

    /** 按像素宽度折行（保留原文里的换行） */
    public static List<String> wrap(Font font, String text, int width) {
        List<String> lines = new ArrayList<>();

        for (String paragraph : text.split("\n", -1)) {
            String remaining = paragraph;

            while (!remaining.isEmpty() && font.width(remaining) > width) {
                String cut = font.plainSubstrByWidth(remaining, width);

                // 一个字符都放不下时硬切一个，避免死循环
                if (cut.isEmpty()) {
                    cut = remaining.substring(0, 1);
                } else if (cutsWord(remaining, cut.length())) {
                    // 只有切点落在拉丁单词/数字中间时才退到空格。
                    // 中文段落里空格很少，无条件退空格会把「消耗 1 个」这种行尾
                    // 提前截在数字后面，看起来就是数字被单独换到下一行。
                    int space = cut.lastIndexOf(' ');
                    if (space > 0) {
                        cut = cut.substring(0, space);
                    }
                }

                lines.add(cut);
                remaining = remaining.substring(cut.length());

                while (!remaining.isEmpty() && remaining.charAt(0) == ' ') {
                    remaining = remaining.substring(1);
                }
            }

            lines.add(remaining);
        }

        return lines;
    }

    /** 切点是不是正好劈开了一个拉丁单词/数字（两边都是字母数字） */
    private static boolean cutsWord(String text, int cut) {
        if (cut <= 0 || cut >= text.length()) {
            return false;
        }
        return isWordChar(text.charAt(cut - 1)) && isWordChar(text.charAt(cut));
    }

    private static boolean isWordChar(char c) {
        return c < 128 && (Character.isLetterOrDigit(c) || c == '_');
    }

    /** 按像素宽度截断，超出补省略号 */
    public static String ellipsize(Font font, String text, int maxWidth) {
        if (font.width(text) <= maxWidth) {
            return text;
        }

        int room = Math.max(0, maxWidth - font.width(ELLIPSIS));
        return font.plainSubstrByWidth(text, room) + ELLIPSIS;
    }
}
