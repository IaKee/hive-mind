package net.iakee.hivemind.client.gui;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/**
 * Entry point opening the unified custom {@link HiveMindHubScreen} directly on the Settings tab.
 */
@Environment(EnvType.CLIENT)
public final class HiveMindSettingsHubScreen extends HiveMindHubScreen {
    public HiveMindSettingsHubScreen(@Nullable Screen parent) {
        super(Tab.SETTINGS, parent);
    }
}
