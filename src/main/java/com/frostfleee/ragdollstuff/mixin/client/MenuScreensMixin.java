package com.frostfleee.ragdollstuff.mixin.client;

import com.frostfleee.ragdollstuff.client.CorpseClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.MenuType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A player's corpse opens as this mod's loot screen, not the chest screen its menu arrives as (see CorpseClient). */
@Mixin(MenuScreens.class)
abstract class MenuScreensMixin {
	@Inject(method = "create", at = @At("HEAD"), cancellable = true)
	private static void ragdollstuff$corpse(MenuType<?> type, Minecraft minecraft, int id, Component title, CallbackInfo ci) {
		if (CorpseClient.open(type, minecraft, id, title)) {
			ci.cancel();
		}
	}
}
