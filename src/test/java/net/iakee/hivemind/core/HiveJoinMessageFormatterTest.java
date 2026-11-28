package net.iakee.hivemind.core;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HiveJoinMessageFormatterTest {
    @Test
    void formatsSoloMessageWhenZeroOtherMembersOnline() {
        Component msg = HiveJoinMessageFormatter.buildJoinSummaryMessage("team:alpha", List.of(), 100);
        TranslatableContents contents = (TranslatableContents) msg.getContents();
        assertEquals("hivemind.join.solo", contents.getKey());
        assertEquals("alpha", contents.getArgs()[0]);
        assertEquals(100, contents.getArgs()[1]);
    }

    @Test
    void formatsSingleMemberWithoutTruncationOrTooltip() {
        Component msg = HiveJoinMessageFormatter.buildJoinSummaryMessage(HiveMindData.DEFAULT_HIVE_ID, List.of("Bob"), 80);
        TranslatableContents contents = (TranslatableContents) msg.getContents();
        assertEquals("hivemind.join.with_members", contents.getKey());
        assertEquals("default", contents.getArgs()[0]);
        assertEquals(80, contents.getArgs()[2]);

        Component members = (Component) contents.getArgs()[1];
        assertEquals("Bob", members.getString());
        assertNull(findHoverText(members));
    }

    @Test
    void formatsShortSmallGroupInlineWithoutTruncation() {
        Component msg = HiveJoinMessageFormatter.buildJoinSummaryMessage("default", List.of("Carol", "Bob", "Dave"), 100);
        TranslatableContents contents = (TranslatableContents) msg.getContents();
        assertEquals("hivemind.join.with_members", contents.getKey());

        Component members = (Component) contents.getArgs()[1];
        assertEquals("death.hivemind.list.end", ((TranslatableContents) members.getContents()).getKey());
        assertNull(findHoverText(members));
    }

    @Test
    void truncatesLongListAndAttachesTooltipListingHiddenMembers() {
        List<String> others = new ArrayList<>();
        others.add("Bob");
        for (int i = 1; i <= 42; i++) {
            others.add(String.format("Member%02d", i));
        }

        Component msg = HiveJoinMessageFormatter.buildJoinSummaryMessage("team:swarm", others, 75);
        TranslatableContents contents = (TranslatableContents) msg.getContents();
        assertEquals("hivemind.join.with_members", contents.getKey());
        assertEquals("swarm", contents.getArgs()[0]);
        assertEquals(75, contents.getArgs()[2]);

        Component members = (Component) contents.getArgs()[1];
        TranslatableContents truncatedPair = (TranslatableContents) members.getContents();
        assertEquals("hivemind.join.truncated_pair", truncatedPair.getKey());

        Component othersSpan = (Component) truncatedPair.getArgs()[1];
        TranslatableContents othersSpanContents = (TranslatableContents) othersSpan.getContents();
        assertEquals("hivemind.join.others.plural", othersSpanContents.getKey());
        int hiddenCount = (Integer) othersSpanContents.getArgs()[0];
        assertTrue(hiddenCount >= 40 && hiddenCount <= 42);

        HoverEvent hover = othersSpan.getStyle().getHoverEvent();
        assertNotNull(hover, "Truncated others span must carry a hover tooltip");
        assertTrue(hover instanceof HoverEvent.ShowText);
        Component tooltip = ((HoverEvent.ShowText) hover).value();
        TranslatableContents tooltipContents = (TranslatableContents) tooltip.getContents();
        assertEquals("hivemind.join.others.tooltip", tooltipContents.getKey());
        assertEquals(hiddenCount, tooltipContents.getArgs()[0]);
        String hiddenCsv = (String) tooltipContents.getArgs()[1];
        assertTrue(hiddenCsv.contains("Member42"), "Tooltip must list remaining members");
    }

    private static Component findHoverText(Component root) {
        if (root.getStyle().getHoverEvent() instanceof HoverEvent.ShowText showText) {
            return showText.value();
        }
        for (Component sibling : root.getSiblings()) {
            Component found = findHoverText(sibling);
            if (found != null) {
                return found;
            }
        }
        return null;
    }
}
