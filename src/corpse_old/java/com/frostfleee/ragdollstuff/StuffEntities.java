package com.frostfleee.ragdollstuff;

import java.util.function.Function;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.level.Level;

/**
 * This mod's entity: {@code ragdollstuff:player_corpse}, a player's corpse with items (see CorpseMannequin). Before
 * 1.21.9 there is no mannequin: the server's is a CorpseMannequin laid out as a player, and on a client it is a stand-in
 * player (client.CorpseBody), drawn with the dead player's skin. Each loader registers {@link #make} under
 * {@link GameApi#PLAYER_CORPSE}.
 */
public final class StuffEntities {
	public static final ResourceKey<EntityType<?>> PLAYER_CORPSE_KEY = GameApi.PLAYER_CORPSE_KEY;
	/** On a client: its stand-in player (set by the client half, so a server never loads client classes). */
	public static Function<Level, LivingEntity> clientCorpse;
	/** Made when its loader registers it ({@link #make}): NeoForge and Forge refuse a new entity type before that. */
	public static EntityType<LivingEntity> PLAYER_CORPSE;
	private static AttributeSupplier attributes;

	private StuffEntities() {
	}

	/** Makes the corpse's type, for the loader to register under {@link GameApi#PLAYER_CORPSE} (once). */
	public static EntityType<LivingEntity> make() {
		if (PLAYER_CORPSE == null) {
			// Sized as a player: lying, the pose makes it 0.6 high. Never summoned, never saved (PlayerCorpses keeps it).
			PLAYER_CORPSE = GameApi.build(EntityType.Builder.<LivingEntity>of(StuffEntities::create, MobCategory.MISC)
					.sized(0.6F, 1.8F)
					.eyeHeight(1.62F)
					.clientTrackingRange(32)
					.updateInterval(2)
					.noSummon()
					.noSave());
		}
		return PLAYER_CORPSE;
	}

	/**
	 * The corpse's attributes: every attribute the game has, at its default value (a corpse never moves of its own
	 * accord, so the values do not matter). Not only LivingEntity's own: a loader adds attributes that every living
	 * entity is asked for, and the server crashed on a corpse lying in water without Forge's swim speed (Forge 1.21.5
	 * and 1.21.8, 2026-12-11; on 1.21.8 the player's supplier lacks it too).
	 */
	public static AttributeSupplier attributes() {
		if (attributes == null) {
			AttributeSupplier.Builder builder = AttributeSupplier.builder();
			for (net.minecraft.world.entity.ai.attributes.Attribute attribute : net.minecraft.core.registries.BuiltInRegistries.ATTRIBUTE) {
				builder.add(net.minecraft.core.registries.BuiltInRegistries.ATTRIBUTE.wrapAsHolder(attribute));
			}
			attributes = builder.build();
		}
		return attributes;
	}

	/** Whether this is a player corpse (on a client too, where it is a stand-in player). */
	public static boolean isCorpse(Entity entity) {
		return entity instanceof PlayerCorpseEntity;
	}

	private static LivingEntity create(EntityType<LivingEntity> type, Level level) {
		if (level.isClientSide() && clientCorpse != null) {
			return clientCorpse.apply(level);
		}
		return new CorpseMannequin(type, level);
	}
}
