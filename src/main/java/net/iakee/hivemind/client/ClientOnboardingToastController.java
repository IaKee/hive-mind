package net.iakee.hivemind.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.iakee.hivemind.network.HiveMindOnboardingPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * Queues and displays sequential visitor onboarding toast cards when joining a Hive Mind server.
 */
@Environment(EnvType.CLIENT)
public final class ClientOnboardingToastController {
    public static final int DEFAULT_CARD_DURATION_MS = 4500;
    private static final int INTER_CARD_DELAY_TICKS = 4;

    private static final Deque<ToastSpec> QUEUE = new ArrayDeque<>();
    private static @Nullable HiveMindOnboardingToast activeToast = null;
    private static int cooldownTicks = 0;

    private ClientOnboardingToastController() {
    }

    public record ToastSpec(
        HiveMindOnboardingToast.Icon icon,
        Component title,
        Component message,
        int durationMs
    ) {
    }

    public static synchronized void enqueue(HiveMindOnboardingPayload payload) {
        QUEUE.clear();
        activeToast = null;
        cooldownTicks = 10;
        QUEUE.addAll(buildCards(payload));
    }

    public static List<ToastSpec> buildCards(HiveMindOnboardingPayload payload) {
        int totalCards = payload.includeCommandsGuide() ? 4 : 3;
        List<ToastSpec> cards = new ArrayList<>(totalCards);

        String hiveName = payload.hiveName() == null || payload.hiveName().isBlank()
            ? "default"
            : payload.hiveName();
        int others = Math.max(0, payload.otherMemberCount());
        Component mindBody;
        if (others == 0) {
            mindBody = Component.translatable("hivemind.toast.link.body.solo", hiveName);
        } else if (others == 1) {
            mindBody = Component.translatable("hivemind.toast.link.body.one", hiveName);
        } else {
            mindBody = Component.translatable("hivemind.toast.link.body.many", hiveName, others);
        }
        cards.add(new ToastSpec(
            HiveMindOnboardingToast.Icon.HIVE_LINK,
            Component.translatable("hivemind.toast.link.title", totalCards),
            mindBody,
            DEFAULT_CARD_DURATION_MS
        ));

        int affinity = Math.max(0, Math.min(100, payload.affinityPercent()));
        Component affinityBody;
        if (affinity >= 100) {
            affinityBody = Component.translatable("hivemind.toast.affinity.body.full");
        } else if (affinity <= 0) {
            affinityBody = Component.translatable("hivemind.toast.affinity.body.zero");
        } else {
            affinityBody = Component.translatable("hivemind.toast.affinity.body.partial", affinity);
        }
        cards.add(new ToastSpec(
            HiveMindOnboardingToast.Icon.AFFINITY,
            Component.translatable("hivemind.toast.affinity.title", affinity, totalCards),
            affinityBody,
            DEFAULT_CARD_DURATION_MS
        ));

        String sharedBodyKey;
        if (payload.syncHotbar() && payload.syncEffects()) {
            sharedBodyKey = "hivemind.toast.shared.body.hotbar_effects";
        } else if (payload.syncHotbar()) {
            sharedBodyKey = "hivemind.toast.shared.body.hotbar_only";
        } else if (payload.syncEffects()) {
            sharedBodyKey = "hivemind.toast.shared.body.effects_only";
        } else {
            sharedBodyKey = "hivemind.toast.shared.body.core";
        }
        cards.add(new ToastSpec(
            HiveMindOnboardingToast.Icon.SHARED_BODY,
            Component.translatable("hivemind.toast.shared.title", totalCards),
            Component.translatable(sharedBodyKey),
            DEFAULT_CARD_DURATION_MS
        ));

        if (payload.includeCommandsGuide()) {
            cards.add(new ToastSpec(
                HiveMindOnboardingToast.Icon.HIVE_GUIDE,
                Component.translatable("hivemind.toast.guide.title"),
                Component.translatable("hivemind.toast.guide.body"),
                DEFAULT_CARD_DURATION_MS
            ));
        }

        return cards;
    }

    public static synchronized void tick(Minecraft minecraft) {
        if (minecraft.player == null || minecraft.level == null) {
            return;
        }
        if (activeToast != null) {
            if (activeToast.getWantedVisibility() == Toast.Visibility.HIDE) {
                activeToast = null;
                cooldownTicks = INTER_CARD_DELAY_TICKS;
            }
            return;
        }
        if (cooldownTicks > 0) {
            cooldownTicks--;
            return;
        }
        ToastSpec next = QUEUE.pollFirst();
        if (next != null) {
            HiveMindOnboardingToast toast = new HiveMindOnboardingToast(
                minecraft.font,
                next.icon(),
                next.title(),
                next.message(),
                next.durationMs()
            );
            activeToast = toast;
            minecraft.gui.toastManager().addToast(toast);
        }
    }

    public static synchronized void showCardImmediateForTest(Minecraft minecraft, ToastSpec spec, float progress) {
        QUEUE.clear();
        activeToast = null;
        cooldownTicks = 0;
        minecraft.gui.toastManager().clear();
        HiveMindOnboardingToast toast = new HiveMindOnboardingToast(
            minecraft.font,
            spec.icon(),
            spec.title(),
            spec.message(),
            spec.durationMs()
        );
        toast.setProgressForDisplay(progress);
        activeToast = toast;
        minecraft.gui.toastManager().addToast(toast);
    }

    public static synchronized void reset() {
        QUEUE.clear();
        if (activeToast != null) {
            activeToast.hide();
            activeToast = null;
        }
        cooldownTicks = 0;
    }

    public static synchronized int queuedCountForTest() {
        return QUEUE.size();
    }

    public static synchronized @Nullable HiveMindOnboardingToast getActiveToastForTest() {
        return activeToast;
    }
}
