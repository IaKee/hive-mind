package net.iakee.hivemind.core;

/** Access to the server's authoritative block-breaking state. */
public interface HiveServerPlayerGameModeAccess {
    boolean hivemind$isDestroyingOrDelayedBlock();

    void hivemind$setDestroyingBlockForTest(boolean destroying);
}
