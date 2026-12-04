package com.frostfleee.ragdollstuff.fabric;

import com.frostfleee.ragdollstuff.RagdollStuff;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;

/** The Fabric and Quilt entrypoint on both sides: the server half and the network channel. */
public final class FabricMod implements ModInitializer {
	@Override
	public void onInitialize() {
		RagdollStuff.init(FabricLoader.getInstance().getConfigDir());
		FabricGlue.common();
	}
}
