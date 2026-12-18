package com.frostfleee.ragdollstuff.mixin;

import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.item.component.ResolvableProfile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** A corpse's mannequin is set up as the dead player (see CorpseMannequin): its own setters are private. */
@Mixin(Mannequin.class)
public interface MannequinAccess {
	/** Not public before 26.1, where it was the mannequin's own. */
	@Invoker("getProfile")
	ResolvableProfile ragdollstuff$getProfile();

	@Invoker("setProfile")
	void ragdollstuff$setProfile(ResolvableProfile profile);

	@Invoker("setImmovable")
	void ragdollstuff$setImmovable(boolean immovable);

	@Invoker("setHideDescription")
	void ragdollstuff$setHideDescription(boolean hide);
}
