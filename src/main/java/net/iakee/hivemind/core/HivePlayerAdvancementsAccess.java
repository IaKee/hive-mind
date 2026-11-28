package net.iakee.hivemind.core;

import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.resources.Identifier;
import net.minecraft.server.ServerAdvancementManager;

import java.util.Map;

public interface HivePlayerAdvancementsAccess {
    Map<Identifier, AdvancementProgress> hivemind$exportProgress();

    void hivemind$syncFromHive(ServerAdvancementManager manager, Map<Identifier, AdvancementProgress> hiveProgress);
}
