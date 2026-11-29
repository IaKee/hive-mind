package net.iakee.hivemind.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.iakee.hivemind.HiveMindMod;
import net.iakee.hivemind.client.ClientBondState;
import net.iakee.hivemind.client.ClientHiveState;
import net.iakee.hivemind.config.HiveMindConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.world.level.GameType;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.TeamColor;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Optional;

@Environment(EnvType.CLIENT)
@Mixin(PlayerTabOverlay.class)
public abstract class PlayerTabOverlayMixin {
    @Unique
    private static final Identifier HIVEMIND_HUNGER_SPRITE = Identifier.withDefaultNamespace("hud/food_full");
    @Unique
    private static final Identifier HIVEMIND_EFFECTS_SPRITE = Identifier.fromNamespaceAndPath(HiveMindMod.MOD_ID, "tab/effects");
    @Unique
    private static final Identifier HIVEMIND_DAMAGE_SPRITE = Identifier.fromNamespaceAndPath(HiveMindMod.MOD_ID, "tab/damage");
    @Unique
    private static final Identifier HIVEMIND_HONEYCOMB_SPRITE = Identifier.fromNamespaceAndPath(HiveMindMod.MOD_ID, "tab/honeycomb");

    @Unique
    private static final int HIVEMIND_HIVE_BAR_WIDTH = 2;
    @Unique
    private static final int HIVEMIND_HIVE_BAR_SPACE = 3;
    @Unique
    private static final int HIVEMIND_BOND_GAP = 6;
    @Unique
    private static final int HIVEMIND_ICON_SIZE = 9;
    @Unique
    private static final int HIVEMIND_ICON_TEXT_GAP = 1;
    @Unique
    private static final int HIVEMIND_STAT_GAP = 4;
    @Unique
    private static final int HIVEMIND_DEFAULT_GROUP_COLOR = 0xFF9E9E9E;
    @Unique
    private static final int HIVEMIND_CANONICAL_GOLD_COLOR = 0xFFFFCA3A;
    @Unique
    private static final int[] HIVEMIND_TEAM_FALLBACK_PALETTE = {
        0xFF55CDFC, // sky cyan
        0xFFF7A8B8, // coral rose
        0xFFA6E22E, // lime
        0xFFFFB347, // amber orange
        0xFFC792EA, // lavender
        0xFF4EC9B0, // teal
        0xFFFF6B6B, // crimson
        0xFFFFE66D  // warm yellow
    };

    @Shadow
    @Final
    private Minecraft minecraft;

    @Unique
    private boolean hivemind$active;
    @Unique
    private int hivemind$hungerPercent;
    @Unique
    private int hivemind$effectsPercent;
    @Unique
    private int hivemind$damagePercent;
    @Unique
    private boolean hivemind$canonical;
    @Unique
    private int hivemind$bondColumnWidth;
    @Unique
    private int hivemind$extraRowWidth;
    @Unique
    private int hivemind$cachedMaxNameWidth;
    @Unique
    private int hivemind$cachedWidthForScore;
    @Unique
    private boolean hivemind$cachedShowHead;

    @Inject(method = "extractRenderState", at = @At("HEAD"))
    private void hivemind$prepareTabBondState(
        GuiGraphicsExtractor graphics,
        int screenWidth,
        Scoreboard scoreboard,
        @Nullable Objective displayObjective,
        CallbackInfo ci
    ) {
        boolean singleplayer = this.minecraft.getSingleplayerServer() != null;
        this.hivemind$active = (ClientBondState.isSynced() || singleplayer)
            && !(ClientHiveState.isSynced() && !ClientHiveState.isInHive());
        if (!this.hivemind$active) {
            this.hivemind$bondColumnWidth = 0;
            this.hivemind$extraRowWidth = 0;
            return;
        }

        if (ClientBondState.isSynced()) {
            this.hivemind$hungerPercent = ClientBondState.getHungerPercent();
            this.hivemind$effectsPercent = ClientBondState.getEffectsPercent();
            this.hivemind$damagePercent = ClientBondState.getDamagePercent();
            this.hivemind$canonical = ClientBondState.isCanonicalHiveMind();
        } else {
            this.hivemind$hungerPercent = Math.max(0, Math.round(HiveMindConfig.getHungerWeight() * 100.0F));
            int affinity = Math.max(HiveMindConfig.MIN_AFFINITY, Math.min(HiveMindConfig.MAX_AFFINITY, HiveMindConfig.getAffinityPercent()));
            this.hivemind$effectsPercent = HiveMindConfig.isSyncEffectsEnabled() ? affinity : 0;
            this.hivemind$damagePercent = affinity;
            this.hivemind$canonical = this.hivemind$hungerPercent == 100 && this.hivemind$effectsPercent == 100 && affinity == 100;
        }

        Font font = this.minecraft.font;
        if (this.hivemind$canonical) {
            this.hivemind$bondColumnWidth = HIVEMIND_ICON_SIZE + 2 + font.width("100%");
        } else {
            int hungerW = HIVEMIND_ICON_SIZE + HIVEMIND_ICON_TEXT_GAP + font.width(this.hivemind$hungerPercent + "%");
            int effectsW = HIVEMIND_ICON_SIZE + HIVEMIND_ICON_TEXT_GAP + font.width(this.hivemind$effectsPercent + "%");
            int damageW = HIVEMIND_ICON_SIZE + HIVEMIND_ICON_TEXT_GAP + font.width(this.hivemind$damagePercent + "%");
            this.hivemind$bondColumnWidth = hungerW + HIVEMIND_STAT_GAP + effectsW + HIVEMIND_STAT_GAP + damageW;
        }
        this.hivemind$extraRowWidth = HIVEMIND_HIVE_BAR_SPACE + HIVEMIND_BOND_GAP + this.hivemind$bondColumnWidth;
    }

    @ModifyArg(
        method = "extractRenderState",
        at = @At(value = "INVOKE", target = "Ljava/lang/Math;min(II)I"),
        index = 0
    )
    private int hivemind$expandSlotWidthForBondColumn(
        int totalWidth,
        @Local(name = "cols") int cols,
        @Local(name = "maxNameWidth") int maxNameWidth,
        @Local(name = "widthForScore") int widthForScore,
        @Local(name = "showHead") boolean showHead
    ) {
        if (!this.hivemind$active) {
            return totalWidth;
        }
        this.hivemind$cachedMaxNameWidth = maxNameWidth;
        this.hivemind$cachedWidthForScore = widthForScore;
        this.hivemind$cachedShowHead = showHead;
        return totalWidth + cols * this.hivemind$extraRowWidth;
    }

    @WrapOperation(
        method = "extractRenderState",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/PlayerFaceExtractor;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/resources/Identifier;IIIZZI)V"
        )
    )
    private void hivemind$shiftFaceForGroupBar(
        GuiGraphicsExtractor graphics,
        Identifier skinTexture,
        int x,
        int y,
        int size,
        boolean showHat,
        boolean flip,
        int color,
        Operation<Void> original
    ) {
        int shiftedX = this.hivemind$active ? x + HIVEMIND_HIVE_BAR_SPACE : x;
        original.call(graphics, skinTexture, shiftedX, y, size, showHat, flip, color);
    }

    @WrapOperation(
        method = "extractRenderState",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V"
        )
    )
    private void hivemind$shiftNameForGroupBar(
        GuiGraphicsExtractor graphics,
        Font font,
        Component text,
        int x,
        int y,
        int color,
        Operation<Void> original
    ) {
        int shiftedX = this.hivemind$active ? x + HIVEMIND_HIVE_BAR_SPACE : x;
        original.call(graphics, font, text, shiftedX, y, color);
    }

    @ModifyArg(
        method = "extractRenderState",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/PlayerTabOverlay;extractTablistScore(Lnet/minecraft/world/scores/Objective;ILnet/minecraft/client/gui/components/PlayerTabOverlay$ScoreDisplayEntry;IILjava/util/UUID;Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"
        ),
        index = 3
    )
    private int hivemind$shiftScoreStartAfterBondColumn(int x) {
        return this.hivemind$active ? x + this.hivemind$extraRowWidth : x;
    }

    @ModifyArg(
        method = "extractRenderState",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/PlayerTabOverlay;extractTablistScore(Lnet/minecraft/world/scores/Objective;ILnet/minecraft/client/gui/components/PlayerTabOverlay$ScoreDisplayEntry;IILjava/util/UUID;Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"
        ),
        index = 4
    )
    private int hivemind$shiftScoreEndAfterBondColumn(int x) {
        return this.hivemind$active ? x + this.hivemind$extraRowWidth : x;
    }

    @WrapOperation(
        method = "extractRenderState",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/PlayerTabOverlay;extractPingIcon(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIILnet/minecraft/client/multiplayer/PlayerInfo;)V"
        )
    )
    private void hivemind$renderGroupBarAndBondColumn(
        PlayerTabOverlay instance,
        GuiGraphicsExtractor graphics,
        int slotWidth,
        int slotLeft,
        int yo,
        PlayerInfo info,
        Operation<Void> original
    ) {
        if (this.hivemind$active) {
            int groupColor = hivemind$resolveGroupColor(info);
            graphics.fill(slotLeft, yo, slotLeft + HIVEMIND_HIVE_BAR_WIDTH, yo + 8, groupColor);

            if (info.getGameMode() != GameType.SPECTATOR) {
                int bondLeft = slotLeft + HIVEMIND_HIVE_BAR_SPACE + (this.hivemind$cachedShowHead ? 9 : 0) + this.hivemind$cachedMaxNameWidth + HIVEMIND_BOND_GAP;
                int bondRightLimit = slotLeft + slotWidth - 13 - (this.hivemind$cachedWidthForScore > 0 ? this.hivemind$cachedWidthForScore + 2 : 0);
                this.hivemind$drawBondColumn(graphics, bondLeft, bondRightLimit, yo);
            }
        }
        original.call(instance, graphics, slotWidth, slotLeft, yo, info);
    }

    @Inject(method = "extractRenderState", at = @At("RETURN"))
    private void hivemind$clearTabBondState(
        GuiGraphicsExtractor graphics,
        int screenWidth,
        Scoreboard scoreboard,
        @Nullable Objective displayObjective,
        CallbackInfo ci
    ) {
        this.hivemind$active = false;
    }

    @Unique
    private void hivemind$drawBondColumn(GuiGraphicsExtractor graphics, int bondLeft, int bondRightLimit, int yo) {
        int available = bondRightLimit - bondLeft;
        if (available < HIVEMIND_ICON_SIZE) {
            return;
        }
        Font font = this.minecraft.font;
        if (this.hivemind$canonical) {
            graphics.blitSprite(RenderPipelines.GUI_TEXTURED, HIVEMIND_HONEYCOMB_SPRITE, bondLeft, yo, HIVEMIND_ICON_SIZE, HIVEMIND_ICON_SIZE);
            String label = "100%";
            int textWidth = font.width(label);
            if (HIVEMIND_ICON_SIZE + 2 + textWidth <= available) {
                graphics.text(font, label, bondLeft + HIVEMIND_ICON_SIZE + 2, yo, HIVEMIND_CANONICAL_GOLD_COLOR);
            }
            return;
        }

        int cursorX = bondLeft;
        cursorX = hivemind$drawStatEntry(graphics, font, HIVEMIND_HUNGER_SPRITE, this.hivemind$hungerPercent, cursorX, bondRightLimit, yo);
        if (cursorX < 0) {
            return;
        }
        cursorX += HIVEMIND_STAT_GAP;
        cursorX = hivemind$drawStatEntry(graphics, font, HIVEMIND_EFFECTS_SPRITE, this.hivemind$effectsPercent, cursorX, bondRightLimit, yo);
        if (cursorX < 0) {
            return;
        }
        cursorX += HIVEMIND_STAT_GAP;
        hivemind$drawStatEntry(graphics, font, HIVEMIND_DAMAGE_SPRITE, this.hivemind$damagePercent, cursorX, bondRightLimit, yo);
    }

    @Unique
    private static int hivemind$drawStatEntry(
        GuiGraphicsExtractor graphics,
        Font font,
        Identifier sprite,
        int percent,
        int x,
        int rightLimit,
        int yo
    ) {
        String label = percent + "%";
        int entryWidth = HIVEMIND_ICON_SIZE + HIVEMIND_ICON_TEXT_GAP + font.width(label);
        if (x + entryWidth > rightLimit) {
            return -1;
        }
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, sprite, x, yo, HIVEMIND_ICON_SIZE, HIVEMIND_ICON_SIZE);
        graphics.text(font, label, x + HIVEMIND_ICON_SIZE + HIVEMIND_ICON_TEXT_GAP, yo, hivemind$colorForPercent(percent));
        return x + entryWidth;
    }

    @Unique
    private static int hivemind$colorForPercent(int percent) {
        if (percent > 100) {
            return 0xFF55FFFF;
        }
        if (percent == 100) {
            return 0xFF55FF55;
        }
        if (percent > 0) {
            return 0xFFFFFF55;
        }
        return 0xFFFF5555;
    }

    @Unique
    private static int hivemind$resolveGroupColor(PlayerInfo info) {
        @Nullable PlayerTeam team = info.getTeam();
        int baseColor;
        if (team == null) {
            baseColor = HIVEMIND_DEFAULT_GROUP_COLOR;
        } else {
            Optional<TeamColor> teamColor = team.getColor();
            if (teamColor.isPresent()) {
                baseColor = ARGB.opaque(teamColor.get().rgb());
            } else {
                int idx = Math.floorMod(team.getName().hashCode(), HIVEMIND_TEAM_FALLBACK_PALETTE.length);
                baseColor = HIVEMIND_TEAM_FALLBACK_PALETTE[idx];
            }
        }
        if (info.getGameMode() == GameType.SPECTATOR) {
            return (baseColor & 0x00FFFFFF) | 0x80000000;
        }
        return baseColor;
    }
}
