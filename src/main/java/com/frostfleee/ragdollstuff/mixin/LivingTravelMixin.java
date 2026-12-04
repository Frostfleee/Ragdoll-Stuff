package com.frostfleee.ragdollstuff.mixin;

import com.frostfleee.ragdollstuff.Limp;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A limp mob or player does not move by itself, not even fall: its body moves it (the server for a mob, your own game
 * for you, from the poses the server sends).
 */
@Mixin(LivingEntity.class)
abstract class LivingTravelMixin {
	@Inject(method = "travel", at = @At("HEAD"), cancellable = true)
	private void ragdollstuff$limp(Vec3 input, CallbackInfo ci) {
		if (Limp.is((LivingEntity) (Object) this)) {
			ci.cancel();
		}
	}
}
