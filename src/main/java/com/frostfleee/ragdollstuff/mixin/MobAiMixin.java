package com.frostfleee.ragdollstuff.mixin;

import com.frostfleee.ragdollstuff.Limp;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A limp mob thinks nothing: no goals, no pathfinding, no attacking, no looking around. */
@Mixin(Mob.class)
abstract class MobAiMixin {
	@Inject(method = "serverAiStep", at = @At("HEAD"), cancellable = true)
	private void ragdollstuff$limp(CallbackInfo ci) {
		if (Limp.is((Mob) (Object) this)) {
			ci.cancel();
		}
	}
}
