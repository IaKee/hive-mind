package net.iakee.hivemind.core;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Formats localized chat messages informing a joining player about their active hive group,
 * current affinity, and online members, truncating long member lists with a hover tooltip.
 */
public final class HiveJoinMessageFormatter {
    public static final int MAX_INLINE_NAMES = 4;
    public static final int MAX_INLINE_CHARS = 48;
    public static final int MAX_TRUNCATED_LEADING_CHARS = 32;

    private HiveJoinMessageFormatter() {
    }

    public static String displayHiveName(String hiveId) {
        if (hiveId == null || hiveId.isBlank() || HiveMindData.DEFAULT_HIVE_ID.equals(hiveId)) {
            return HiveMindData.DEFAULT_HIVE_ID;
        }
        if (hiveId.startsWith(HiveMindData.TEAM_HIVE_PREFIX)) {
            String stripped = hiveId.substring(HiveMindData.TEAM_HIVE_PREFIX.length());
            return stripped.isBlank() ? hiveId : stripped;
        }
        return hiveId;
    }

    public static Component buildJoinSummaryMessage(
        String hiveId,
        List<String> otherOnlineMemberNames,
        int affinityPercent
    ) {
        return buildJoinSummaryMessageWithName(displayHiveName(hiveId), otherOnlineMemberNames, affinityPercent);
    }

    public static Component buildJoinSummaryMessageWithName(
        String hiveName,
        List<String> otherOnlineMemberNames,
        int affinityPercent
    ) {
        String safeHiveName = (hiveName == null || hiveName.isBlank()) ? HiveMindData.DEFAULT_HIVE_ID : hiveName;
        List<String> sorted = new ArrayList<>();
        if (otherOnlineMemberNames != null) {
            for (String name : otherOnlineMemberNames) {
                if (name != null && !name.isBlank()) {
                    sorted.add(name);
                }
            }
        }
        sorted.sort(String.CASE_INSENSITIVE_ORDER);

        if (sorted.isEmpty()) {
            return HiveMindLang.translatable("hivemind.join.solo", safeHiveName, affinityPercent)
                .withStyle(ChatFormatting.GRAY);
        }

        Component membersComponent = formatMemberListWithTruncation(sorted);
        return HiveMindLang.translatable("hivemind.join.with_members", safeHiveName, membersComponent, affinityPercent)
            .withStyle(ChatFormatting.GRAY);
    }

    public static Component formatMemberListWithTruncation(List<String> sortedNames) {
        if (sortedNames.isEmpty()) {
            return Component.empty();
        }
        if (sortedNames.size() == 1) {
            return Component.literal(sortedNames.getFirst()).withStyle(ChatFormatting.WHITE);
        }

        int totalChars = 0;
        for (int i = 0; i < sortedNames.size(); i++) {
            totalChars += sortedNames.get(i).length();
            if (i > 0) {
                totalChars += (i == sortedNames.size() - 1) ? 5 : 2;
            }
        }

        if (sortedNames.size() <= MAX_INLINE_NAMES && totalChars <= MAX_INLINE_CHARS) {
            return joinLiteralNames(sortedNames);
        }

        int visibleCount = 1;
        int usedChars = sortedNames.getFirst().length();
        while (visibleCount < Math.min(3, sortedNames.size() - 1)) {
            int nextLen = sortedNames.get(visibleCount).length() + 2;
            if (usedChars + nextLen > MAX_TRUNCATED_LEADING_CHARS) {
                break;
            }
            usedChars += nextLen;
            visibleCount++;
        }

        List<String> visibleNames = sortedNames.subList(0, visibleCount);
        List<String> hiddenNames = sortedNames.subList(visibleCount, sortedNames.size());

        Component leading = joinCommaSeparatedNames(visibleNames);
        String othersKey = hiddenNames.size() == 1
            ? "hivemind.join.others.singular"
            : "hivemind.join.others.plural";
        Component tooltip = HiveMindLang.translatable(
            "hivemind.join.others.tooltip",
            hiddenNames.size(),
            String.join(", ", hiddenNames)
        );
        MutableComponent othersSpan = HiveMindLang.translatable(othersKey, hiddenNames.size())
            .withStyle(style -> style
                .withColor(ChatFormatting.AQUA)
                .withUnderlined(true)
                .withHoverEvent(new HoverEvent.ShowText(tooltip))
            );
        return HiveMindLang.translatable("hivemind.join.truncated_pair", leading, othersSpan);
    }

    private static Component joinLiteralNames(List<String> names) {
        if (names.size() == 1) {
            return Component.literal(names.getFirst()).withStyle(ChatFormatting.WHITE);
        }
        if (names.size() == 2) {
            return HiveMindLang.translatable(
                "death.hivemind.list.two",
                Component.literal(names.get(0)).withStyle(ChatFormatting.WHITE),
                Component.literal(names.get(1)).withStyle(ChatFormatting.WHITE)
            );
        }
        Component acc = Component.literal(names.get(0)).withStyle(ChatFormatting.WHITE);
        for (int i = 1; i < names.size() - 1; i++) {
            acc = HiveMindLang.translatable(
                "death.hivemind.list.sep",
                acc,
                Component.literal(names.get(i)).withStyle(ChatFormatting.WHITE)
            );
        }
        return HiveMindLang.translatable(
            "death.hivemind.list.end",
            acc,
            Component.literal(names.getLast()).withStyle(ChatFormatting.WHITE)
        );
    }

    private static Component joinCommaSeparatedNames(List<String> names) {
        if (names.size() == 1) {
            return Component.literal(names.getFirst()).withStyle(ChatFormatting.WHITE);
        }
        Component acc = Component.literal(names.get(0)).withStyle(ChatFormatting.WHITE);
        for (int i = 1; i < names.size(); i++) {
            acc = HiveMindLang.translatable(
                "death.hivemind.list.sep",
                acc,
                Component.literal(names.get(i)).withStyle(ChatFormatting.WHITE)
            );
        }
        return acc;
    }
}
