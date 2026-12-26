package com.frostfleee.ragdollstuff.forge;

import com.frostfleee.ragdollstuff.RagdollStuff;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;

/** The Forge entrypoint on both sides: the server half and the network channel; on a client also the keys. */
@Mod(RagdollStuff.MOD_ID)
public final class ForgeMod {
	/** Forge for Minecraft 1.21 (51.x) can only create a mod this way; later versions use the constructor below. */
	public ForgeMod() {
		this(context());
	}

	/** Forge 67 (Minecraft 26.4) has no such method, and never needs it: looked up by name, so that this class compiles there too. */
	private static FMLJavaModLoadingContext context() {
		try {
			return (FMLJavaModLoadingContext) FMLJavaModLoadingContext.class.getMethod("get").invoke(null);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	public ForgeMod(FMLJavaModLoadingContext context) {
		RagdollStuff.init(FMLPaths.CONFIGDIR.get());
		ForgeGlue.common(context);
		if (FMLEnvironment.dist == Dist.CLIENT) {
			ForgeGlue.client(context);
		}
	}
}
