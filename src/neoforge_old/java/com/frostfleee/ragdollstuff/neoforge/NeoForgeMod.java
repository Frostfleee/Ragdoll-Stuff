package com.frostfleee.ragdollstuff.neoforge;

import com.frostfleee.ragdollstuff.RagdollStuff;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;

/** The NeoForge entrypoint on both sides: the server half and the network channel. */
@Mod(RagdollStuff.MOD_ID)
public final class NeoForgeMod {
	public NeoForgeMod(IEventBus modBus, ModContainer container) {
		RagdollStuff.init(FMLPaths.CONFIGDIR.get());
		NeoForgeGlue.common(modBus);
	}
}
