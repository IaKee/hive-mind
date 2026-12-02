package net.iakee.hivemind.client.gui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/**
 * Unified custom active-Hive screen opened directly on the My Hive tab.
 */
@Environment(EnvType.CLIENT)
public final class HiveMindActiveGroupScreen extends HiveMindHubScreen {
    public HiveMindActiveGroupScreen(@Nullable Screen parent) {
        super(Tab.MY_HIVE, parent);
    }
}
