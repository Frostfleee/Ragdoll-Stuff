package com.frostfleee.ragdollstuff.client;

import net.minecraft.client.multiplayer.ClientLevel;

/** How this client makes a player corpse: before 1.21.9, a stand-in player in the dead player's skin (CorpseBody). */
final class CorpseLook {
	private CorpseLook() {
	}

	static void setUp() {
		com.frostfleee.ragdollstuff.StuffEntities.clientCorpse = level -> new CorpseBody((ClientLevel) level);
	}
}
