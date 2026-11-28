package net.iakee.hivemind.mixin;

import net.iakee.hivemind.core.HiveFoxAccess;
import net.iakee.hivemind.core.HiveMindManager;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.fox.Fox;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.stream.Stream;

@Mixin(Fox.class)
public abstract class FoxMixin implements HiveFoxAccess {
    @Invoker("getTrustedEntities")
    protected abstract Stream<EntityReference<LivingEntity>> hivemind$invokeGetTrustedEntities();

    @Invoker("addTrustedEntity")
    protected abstract void hivemind$invokeAddTrustedEntity(LivingEntity entity);

    @Override
    public Stream<EntityReference<LivingEntity>> hivemind$getTrustedEntities() {
        return this.hivemind$invokeGetTrustedEntities();
    }

    @Override
    public void hivemind$addTrustedEntity(LivingEntity entity) {
        this.hivemind$invokeAddTrustedEntity(entity);
    }

    @ModifyVariable(method = "setTarget", at = @At("HEAD"), argsOnly = true)
    private @Nullable LivingEntity hivemind$preventFriendlyFoxTarget(@Nullable LivingEntity target) {
        if (target != null && HiveMindManager.shouldPreventPetAttack((Mob) (Object) this, target)) {
            return null;
        }
        return target;
    }
}
