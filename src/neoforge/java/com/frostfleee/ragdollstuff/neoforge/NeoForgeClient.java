package com.frostfleee.ragdollstuff.neoforge;

import com.frostfleee.ragdollstuff.RagdollStuff;
import com.frostfleee.ragdollstuff.client.StuffConfigScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

/** The NeoForge client entrypoint: the keys, the settings screen and the server's messages about bodies. */
@Mod(value = RagdollStuff.MOD_ID, dist = Dist.CLIENT)
public final class NeoForgeClient {
	public NeoForgeClient(IEventBus modBus, ModContainer container) {
		container.registerExtensionPoint(IConfigScreenFactory.class, (mod, parent) -> new StuffConfigScreen(parent));
		NeoForgeGlue.client(modBus);
	}
}
