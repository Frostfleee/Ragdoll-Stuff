package com.frostfleee.ragdollstuff.client;

import net.minecraft.client.Minecraft;

/** How this client makes a player corpse: from 1.21.9, the game's own mannequin, drawn in the dead player's skin. */
final class CorpseLook {
	private CorpseLook() {
	}

	static void setUp() {
		com.frostfleee.ragdollstuff.StuffEntities.clientCorpse = level -> new net.minecraft.client.entity.ClientMannequin(level, Minecraft.getInstance().playerSkinRenderCache());
	}
}
