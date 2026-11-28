package net.iakee.hivemind.client;

import net.iakee.hivemind.network.HiveMindOnboardingPayload;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ClientOnboardingToastControllerTest {
    @Test
    void buildCardsAdaptsKeysForSoloFullSyncAndPartialAffinityCrowd() {
        HiveMindOnboardingPayload soloFull = new HiveMindOnboardingPayload("default", 0, 100, true, true, true, false, false, true);
        List<ClientOnboardingToastController.ToastSpec> soloCards = ClientOnboardingToastController.buildCards(soloFull);
        assertEquals(4, soloCards.size());
        assertEquals(4, ((TranslatableContents) soloCards.get(0).title().getContents()).getArgs()[0]);
        assertEquals("hivemind.toast.link.body.solo", ((TranslatableContents) soloCards.get(0).message().getContents()).getKey());
        assertEquals("hivemind.toast.affinity.body.full", ((TranslatableContents) soloCards.get(1).message().getContents()).getKey());
        assertEquals("hivemind.toast.shared.body.hotbar_effects", ((TranslatableContents) soloCards.get(2).message().getContents()).getKey());
        assertEquals("hivemind.toast.guide.body", ((TranslatableContents) soloCards.get(3).message().getContents()).getKey());

        HiveMindOnboardingPayload crowdPartial = new HiveMindOnboardingPayload("alpha", 12, 65, false, true, false, false, true, false);
        List<ClientOnboardingToastController.ToastSpec> crowdCards = ClientOnboardingToastController.buildCards(crowdPartial);
        assertEquals(3, crowdCards.size());
        assertEquals(3, ((TranslatableContents) crowdCards.get(0).title().getContents()).getArgs()[0]);
        assertEquals(3, ((TranslatableContents) crowdCards.get(1).title().getContents()).getArgs()[1]);
        assertEquals(3, ((TranslatableContents) crowdCards.get(2).title().getContents()).getArgs()[0]);
        TranslatableContents linkMany = (TranslatableContents) crowdCards.get(0).message().getContents();
        assertEquals("hivemind.toast.link.body.many", linkMany.getKey());
        assertEquals("alpha", linkMany.getArgs()[0]);
        assertEquals(12, linkMany.getArgs()[1]);

        TranslatableContents affinityPartial = (TranslatableContents) crowdCards.get(1).message().getContents();
        assertEquals("hivemind.toast.affinity.body.partial", affinityPartial.getKey());
        assertEquals(65, affinityPartial.getArgs()[0]);

        assertEquals("hivemind.toast.shared.body.effects_only", ((TranslatableContents) crowdCards.get(2).message().getContents()).getKey());
    }
}
