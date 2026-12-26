package com.frostfleee.ragdollstuff.neoforge;

import com.frostfleee.ragdollstuff.RagdollStuff;
import com.frostfleee.lib.client.RagdollSettings;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;

/** The client entrypoint for NeoForge 20.2 to 20.4: the keys, the settings screen and the server's messages about bodies. */
@Mod(RagdollStuff.MOD_ID)
public final class NeoForgeClient {
	public NeoForgeClient(IEventBus modBus, ModContainer container) {
		net.neoforged.fml.ModLoadingContext.get().registerExtensionPoint(net.neoforged.neoforge.client.ConfigScreenHandler.ConfigScreenFactory.class,
				() -> new net.neoforged.neoforge.client.ConfigScreenHandler.ConfigScreenFactory((minecraft, parent) -> new RagdollSettings(parent)));
		NeoForgeGlue.client(modBus);
	}
}
