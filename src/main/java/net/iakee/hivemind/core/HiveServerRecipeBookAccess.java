package net.iakee.hivemind.core;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.crafting.Recipe;

import java.util.Collection;
import java.util.Set;

public interface HiveServerRecipeBookAccess {
    Set<ResourceKey<Recipe<?>>> hivemind$exportKnown();

    Set<ResourceKey<Recipe<?>>> hivemind$exportHighlight();

    void hivemind$syncFromHive(
        Collection<ResourceKey<Recipe<?>>> known,
        Collection<ResourceKey<Recipe<?>>> highlight,
        ServerPlayer player
    );
}
