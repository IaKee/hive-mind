package net.iakee.hivemind.client.gui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/**
 * Unified custom Hive browser screen opened directly on the Hives tab.
 */
@Environment(EnvType.CLIENT)
public final class HiveMindGroupListScreen extends HiveMindHubScreen {
    public HiveMindGroupListScreen(@Nullable Screen parent) {
        super(Tab.HIVES, parent);
    }
}
