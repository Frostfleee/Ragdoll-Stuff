package com.frostfleee.ragdollstuff.mixin;

import com.frostfleee.ragdollstuff.CorpseFishing;
import com.frostfleee.ragdollstuff.StuffEntities;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Fishable Corpses (see CorpseFishing): a fishing hook catches on corpses and reels them in. */
@Mixin(FishingHook.class)
public abstract class FishingHookMixin {
	@Shadow
	private boolean shouldStopFishing(Player player) {
		throw new AssertionError();
	}

	@Shadow
	public abstract Player getPlayerOwner();

	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void ragdollstuff$rideCaughtBody(CallbackInfo ci) {
		FishingHook hook = (FishingHook) (Object) this;
		if (hook.level().isClientSide()) {
			return;
		}
		Player owner = getPlayerOwner();
		// The game's own check first: a hook whose player let go of the rod or went too far is gone.
		if (owner != null && !hook.isRemoved() && CorpseFishing.caught(hook) && shouldStopFishing(owner)) {
			ci.cancel();
			return;
		}
		if (CorpseFishing.tickCaught(hook)) {
			ci.cancel();
		}
	}

	@Inject(method = "tick", at = @At("TAIL"))
	private void ragdollstuff$catchOnBody(CallbackInfo ci) {
		CorpseFishing.afterTick((FishingHook) (Object) this);
	}

	@Inject(method = "retrieve", at = @At("HEAD"), cancellable = true)
	private void ragdollstuff$reelInBody(ItemStack rod, CallbackInfoReturnable<Integer> cir) {
		FishingHook hook = (FishingHook) (Object) this;
		if (!hook.level().isClientSide()) {
			int damage = CorpseFishing.reelIn(hook);
			if (damage >= 0) {
				cir.setReturnValue(damage);
			}
		}
	}

	/** A corpse's own entity is not hooked as a mob: the hook catches on its body instead. */
	@Inject(method = "canHitEntity", at = @At("HEAD"), cancellable = true)
	private void ragdollstuff$notTheCorpseEntity(Entity entity, CallbackInfoReturnable<Boolean> cir) {
		if (StuffEntities.isCorpse(entity)) {
			cir.setReturnValue(false);
		}
	}
}
