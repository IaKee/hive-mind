package net.iakee.oneinventorymanyregrets.client;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientGroundSleepStateTest {
    @Test
    void ignoresShortWasdAndSpaceCombinationsOnWakeUp() {
        assertTrue(ClientGroundSleepState.shouldIgnoreWakeUpChatText("w"));
        assertTrue(ClientGroundSleepState.shouldIgnoreWakeUpChatText("wasd"));
        assertTrue(ClientGroundSleepState.shouldIgnoreWakeUpChatText("W A"));
        assertTrue(ClientGroundSleepState.shouldIgnoreWakeUpChatText("sd  "));
        assertTrue(ClientGroundSleepState.shouldIgnoreWakeUpChatText("    "));
    }

    @Test
    void preservesRealMessagesOrFivePlusCharacterInputs() {
        assertFalse(ClientGroundSleepState.shouldIgnoreWakeUpChatText(null));
        assertFalse(ClientGroundSleepState.shouldIgnoreWakeUpChatText(""));
        assertFalse(ClientGroundSleepState.shouldIgnoreWakeUpChatText("wasdw"));
        assertFalse(ClientGroundSleepState.shouldIgnoreWakeUpChatText("     "));
        assertFalse(ClientGroundSleepState.shouldIgnoreWakeUpChatText("oi"));
        assertFalse(ClientGroundSleepState.shouldIgnoreWakeUpChatText("/tp"));
        assertFalse(ClientGroundSleepState.shouldIgnoreWakeUpChatText("w1"));
    }
}
