package com.frostfleee.ragdollstuff;

import com.mojang.authlib.properties.Property;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.level.Level;

/** What the player corpse's entity (CorpseMannequin) asks of the game in this version's own way. */
abstract class LaidOutEntity extends LivingEntity {
	/** A player's eye height. */
	private static final float EYES = 1.62F;

	LaidOutEntity(EntityType<? extends LivingEntity> type, Level level) {
		super(type, level);
	}

	/** Its own synced data, after a living entity's. */
	abstract void defineOwn(CorpseData data);

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		defineOwn(builder::define);
	}

	static EntityType.Builder<LivingEntity> eyes(EntityType.Builder<LivingEntity> builder) {
		return builder.eyeHeight(EYES);
	}

	static void give(AttributeSupplier.Builder builder, Attribute attribute) {
		builder.add(net.minecraft.core.registries.BuiltInRegistries.ATTRIBUTE.wrapAsHolder(attribute));
	}

	static String value(Property property) {
		return property.value();
	}

	static String signature(Property property) {
		return property.signature();
	}
}
