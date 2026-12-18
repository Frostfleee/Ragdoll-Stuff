package com.frostfleee.ragdollstuff.mixin.client;

import com.frostfleee.ragdollstuff.client.CorpseClient;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A dead player's own corpse stays on their client while they are dead (see CorpseClient#keepWhileDead). */
@Mixin(ClientLevel.class)
public abstract class ClientLevelRemoveMixin {
	@Inject(method = "removeEntity", at = @At("HEAD"), cancellable = true)
	private void ragdollstuff$keepOwnCorpse(int id, Entity.RemovalReason reason, CallbackInfo ci) {
		if (CorpseClient.keepWhileDead((ClientLevel) (Object) this, id)) {
			ci.cancel();
		}
	}
}
