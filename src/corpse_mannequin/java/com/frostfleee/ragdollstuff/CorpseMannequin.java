package com.frostfleee.ragdollstuff;

import com.frostfleee.ragdollstuff.mixin.MannequinAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.Level;

/**
 * The entity a player's corpse with items is ({@code ragdollstuff:player_corpse}, see StuffEntities): a mannequin in the
 * dead player's skin, with their skin layers and the armor and held items still in the corpse. It is a
 * real entity: commands find it ({@code /kill @e}, its UUID), and killing it ends the corpse. A client with the mod
 * draws it as the corpse's body; one without sees the mannequin lying where the body is.
 */
public final class CorpseMannequin extends Mannequin {
	/** The corpse it stands for; null once that is over. */
	PlayerCorpses.Corpse corpse;

	CorpseMannequin(EntityType<Mannequin> type, Level level) {
		super(type, level);
		setNoGravity(true);
		setSilent(true);
		noPhysics = true;
		setPose(Pose.SWIMMING);
		((MannequinAccess) (Object) this).ragdollstuff$setImmovable(true);
		((MannequinAccess) (Object) this).ragdollstuff$setHideDescription(true);
	}

	/** Dressed as this dead player: their skin (with the layers they show) and their main arm. */
	void lookLike(Player dead) {
		((MannequinAccess) (Object) this).ragdollstuff$setProfile(ResolvableProfile.createResolved(dead.getGameProfile()));
		getEntityData().set(DATA_PLAYER_MODE_CUSTOMISATION, dead.getEntityData().get(DATA_PLAYER_MODE_CUSTOMISATION));
		setMainArm(dead.getMainArm());
		setYRot(dead.getYRot());
		yBodyRot = dead.yBodyRot;
	}

	/** How it looks, to be kept while the corpse is put away or saved (see PlayerCorpses). */
	Look look() {
		com.mojang.authlib.GameProfile profile = getProfile().partialProfile();
		com.mojang.authlib.properties.Property skin = profile.properties().get("textures").stream().findFirst().orElse(null);
		return new Look(profile.id(), profile.name(), skin == null ? "" : skin.value(), skin == null || skin.signature() == null ? "" : skin.signature(),
				getEntityData().get(DATA_PLAYER_MODE_CUSTOMISATION), getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT, getYRot(), yBodyRot);
	}

	/** Dressed as the player of a corpse brought back (its chunk loaded again, the world opened again): the look it had. */
	void lookLike(Look look) {
		com.mojang.authlib.properties.PropertyMap properties = look.skin().isEmpty() ? com.mojang.authlib.properties.PropertyMap.EMPTY
				: new com.mojang.authlib.properties.PropertyMap(com.google.common.collect.ImmutableMultimap.of("textures",
						new com.mojang.authlib.properties.Property("textures", look.skin(), look.signature().isEmpty() ? null : look.signature())));
		((MannequinAccess) (Object) this).ragdollstuff$setProfile(ResolvableProfile.createResolved(new com.mojang.authlib.GameProfile(look.owner(), look.name(), properties)));
		getEntityData().set(DATA_PLAYER_MODE_CUSTOMISATION, look.layers());
		setMainArm(look.leftHanded() ? net.minecraft.world.entity.HumanoidArm.LEFT : net.minecraft.world.entity.HumanoidArm.RIGHT);
		setYRot(look.yaw());
		yBodyRot = look.bodyYaw();
	}

	/**
	 * Nothing harms a corpse but what harms the invulnerable too: /kill and the void (the game's own invulnerability
	 * has another name on each version).
	 */
	@Override
	public boolean isInvulnerableTo(net.minecraft.server.level.ServerLevel level, net.minecraft.world.damagesource.DamageSource source) {
		return !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY);
	}

	@Override
	public void tick() {
		super.tick();
		if (corpse == null && !level().isClientSide() && !isRemoved()) {
			// No corpse of its own (made some other way than by PlayerCorpses): nothing to be.
			discard();
			return;
		}
		if (corpse != null && !level().isClientSide()) {
			burn();
		}
	}

	/**
	 * A corpse's flames: the game lights the mannequin as it lights any mob (lava, fire), but never lets it burn out by
	 * itself; only water, rain or powder snow puts it out (the game does that too, as it does a mob's). The clients draw
	 * the flames on the body as the mannequin's own.
	 */
	private void burn() {
		if (!corpse.burning) {
			corpse.burning = getRemainingFireTicks() > 0;
		} else if (isInWaterOrRain() || isInPowderSnow || wasInPowderSnow) {
			corpse.burning = false;
			clearFire();
		} else if (getRemainingFireTicks() < BURN_TICKS) {
			setRemainingFireTicks(BURN_TICKS);
		}
	}

	/** Fire time kept on a burning corpse's mannequin: a second, topped up every tick. */
	static final int BURN_TICKS = 20;

	@Override
	public void die(DamageSource source) {
		// Killed (by /kill, or the void): the corpse ends here and what it held drops; no death of its own, no second body.
		PlayerCorpses.killed(this);
		discard();
	}

	@Override
	public void remove(RemovalReason reason) {
		super.remove(reason);
		PlayerCorpses.removed(this, reason);
	}

	@Override
	public boolean shouldBeSaved() {
		// The corpse is kept by PlayerCorpses, which makes a new mannequin when it comes back.
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected void dropAllDeathLoot(ServerLevel level, DamageSource source) {
		// What it wears is the corpse's, which PlayerCorpses drops: never a second copy.
	}
}
