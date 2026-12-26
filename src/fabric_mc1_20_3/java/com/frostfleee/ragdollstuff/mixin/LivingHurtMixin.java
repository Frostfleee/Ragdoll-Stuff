package com.frostfleee.ragdollstuff.mixin;

import com.frostfleee.ragdollstuff.RagdollStuff;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A hit on 1.20.3 and 1.20.4 with Fabric or Quilt: how much it took, for the living ragdolls. Fabric API's
 * ServerLivingEntityEvents.AFTER_DAMAGE, used on later versions, is not in Fabric API for 1.21, which a player may have
 * (and which the jar carries for 1.21). Taken is the health and absorption the hit removed, after armor, as that event
 * gives; a hit the shield stopped returns false and is left out, as there.
 */
@Mixin(LivingEntity.class)
abstract class LivingHurtMixin {
	@Unique
	private float ragdollstuff$lifeBefore;

	@Inject(method = "hurt", at = @At("HEAD"))
	private void ragdollstuff$before(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
		LivingEntity self = (LivingEntity) (Object) this;
		ragdollstuff$lifeBefore = self.getHealth() + self.getAbsorptionAmount();
	}

	@Inject(method = "hurt", at = @At("RETURN"))
	private void ragdollstuff$after(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
		LivingEntity self = (LivingEntity) (Object) this;
		if (!cir.getReturnValueZ() || self.level().isClientSide()) {
			return;
		}
		float taken = ragdollstuff$lifeBefore - (self.getHealth() + self.getAbsorptionAmount());
		RagdollStuff.onHurt(self, source, taken);
	}
}
