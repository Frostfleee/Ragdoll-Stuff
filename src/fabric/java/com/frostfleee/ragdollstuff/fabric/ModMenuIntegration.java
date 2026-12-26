package com.frostfleee.ragdollstuff.fabric;

import com.frostfleee.lib.client.RagdollSettings;
import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/** Loaded by Mod Menu only when it is installed; nothing else references this class. */
public final class ModMenuIntegration implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return RagdollSettings::new;
	}
}
