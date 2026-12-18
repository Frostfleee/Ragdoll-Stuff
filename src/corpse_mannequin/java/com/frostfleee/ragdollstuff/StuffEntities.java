package com.frostfleee.ragdollstuff;

import java.util.function.Function;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.level.Level;

/**
 * This mod's entity: {@code ragdollstuff:player_corpse}, a player's corpse with items (see CorpseMannequin). It is a
 * mannequin in all but its id and name, so on a client it is the game's own mannequin, drawn with the dead player's
 * skin; the server's is a CorpseMannequin. Each loader registers {@link #make} under {@link GameApi#PLAYER_CORPSE}.
 */
public final class StuffEntities {
	public static final ResourceKey<EntityType<?>> PLAYER_CORPSE_KEY = GameApi.PLAYER_CORPSE_KEY;
	/** On a client: the game's own client mannequin (set by the client half, so a server never loads client classes). */
	public static Function<Level, Mannequin> clientCorpse;
	/** Made when its loader registers it ({@link #make}): NeoForge and Forge refuse a new entity type before that. */
	public static EntityType<Mannequin> PLAYER_CORPSE;

	private StuffEntities() {
	}

	/** Makes the corpse's type, for the loader to register under {@link GameApi#PLAYER_CORPSE} (once). */
	public static EntityType<Mannequin> make() {
		if (PLAYER_CORPSE == null) {
			// Sized as a mannequin (a player): lying, the pose makes it 0.6 high. Never summoned, never saved (PlayerCorpses keeps it).
			PLAYER_CORPSE = EntityType.Builder.<Mannequin>of(StuffEntities::create, MobCategory.MISC)
					.sized(0.6F, 1.8F)
					.eyeHeight(1.62F)
					.vehicleAttachment(Avatar.DEFAULT_VEHICLE_ATTACHMENT)
					.clientTrackingRange(32)
					.updateInterval(2)
					.noSummon()
					.noSave()
					.build(PLAYER_CORPSE_KEY);
		}
		return PLAYER_CORPSE;
	}

	/** The corpse's attributes: a mannequin's. */
	public static net.minecraft.world.entity.ai.attributes.AttributeSupplier attributes() {
		return net.minecraft.world.entity.ai.attributes.DefaultAttributes.getSupplier(GameApi.mannequin());
	}

	/** Whether this is a player corpse: on a client, where it is the game's own client mannequin, any mannequin. */
	public static boolean isCorpse(net.minecraft.world.entity.Entity entity) {
		return entity instanceof CorpseMannequin || entity instanceof Mannequin && entity.level().isClientSide();
	}

	private static Mannequin create(EntityType<Mannequin> type, Level level) {
		if (level.isClientSide() && clientCorpse != null) {
			return clientCorpse.apply(level);
		}
		return new CorpseMannequin(type, level);
	}
}
