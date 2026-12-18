package com.frostfleee.ragdollstuff.mixin;

import com.frostfleee.ragdollstuff.PlayerCorpses;
import net.minecraft.world.entity.player.Inventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A dead player's items go into their corpse instead of onto the ground (Lootable Player Corpses; see PlayerCorpses). */
@Mixin(Inventory.class)
abstract class InventoryDropAllMixin {
	@Inject(method = "dropAll", at = @At("HEAD"))
	private void ragdollstuff$intoCorpse(CallbackInfo ci) {
		PlayerCorpses.take((Inventory) (Object) this);
	}
}
