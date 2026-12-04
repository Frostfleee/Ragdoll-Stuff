package com.frostfleee.ragdollstuff.fabric;

import net.fabricmc.api.ClientModInitializer;

/** The Fabric and Quilt client entrypoint: the keys, and the server's messages about bodies. */
public final class FabricClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		FabricGlue.client();
	}
}
