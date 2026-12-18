package com.frostfleee.ragdollstuff.mixin;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A player corpse has a mannequin's attributes (the same way on every loader). */
@Mixin(DefaultAttributes.class)
public abstract class DefaultAttributesMixin {
	/** By id: the game checks its entity types at startup, before this mod makes its own. */
	private static boolean ragdollstuff$isCorpse(EntityType<?> type) {
		var id = EntityType.getKey(type);
		return id != null && "ragdollstuff".equals(id.getNamespace()) && "player_corpse".equals(id.getPath());
	}

	@Inject(method = "getSupplier", at = @At("HEAD"), cancellable = true)
	private static void ragdollstuff$corpse(EntityType<? extends LivingEntity> type, CallbackInfoReturnable<AttributeSupplier> cir) {
		if (ragdollstuff$isCorpse(type)) {
			cir.setReturnValue(com.frostfleee.ragdollstuff.StuffEntities.attributes());
		}
	}

	@Inject(method = "hasSupplier", at = @At("HEAD"), cancellable = true)
	private static void ragdollstuff$hasCorpse(EntityType<?> type, CallbackInfoReturnable<Boolean> cir) {
		if (ragdollstuff$isCorpse(type)) {
			cir.setReturnValue(true);
		}
	}
}
