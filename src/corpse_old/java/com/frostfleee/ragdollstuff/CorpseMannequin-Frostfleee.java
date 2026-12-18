package com.frostfleee.ragdollstuff;

import com.mojang.authlib.properties.Property;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * The entity a player's corpse with items is ({@code ragdollstuff:player_corpse}, see StuffEntities). Before 1.21.9 the
 * game has no mannequin, so this is a living entity of its own whose entity data is laid out as a player's: each
 * client makes it a stand-in player (client.CorpseBody) the game draws in the dead player's skin, with their skin
 * layers and the armor and held items still in the corpse. It is a real entity: commands find it ({@code /kill @e},
 * its UUID), and killing it ends the corpse.
 */
public final class CorpseMannequin extends LivingEntity implements PlayerCorpseEntity {
	// A player's own entity data, in a player's order: a client reads them into its stand-in player.
	private static final EntityDataAccessor<Float> ABSORPTION = SynchedEntityData.defineId(CorpseMannequin.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Integer> SCORE = SynchedEntityData.defineId(CorpseMannequin.class, EntityDataSerializers.INT);
	private static final EntityDataAccessor<Byte> LAYERS = SynchedEntityData.defineId(CorpseMannequin.class, EntityDataSerializers.BYTE);
	private static final EntityDataAccessor<Byte> MAIN_ARM = SynchedEntityData.defineId(CorpseMannequin.class, EntityDataSerializers.BYTE);
	private static final EntityDataAccessor<CompoundTag> SHOULDER_LEFT = SynchedEntityData.defineId(CorpseMannequin.class, EntityDataSerializers.COMPOUND_TAG);
	private static final EntityDataAccessor<CompoundTag> SHOULDER_RIGHT = SynchedEntityData.defineId(CorpseMannequin.class, EntityDataSerializers.COMPOUND_TAG);
	// Then who it was (client.CorpseBody defines the same, in the same order).
	/** The dead player's UUID, as text (the game's own UUID data changed in 1.21.5). */
	public static final EntityDataAccessor<String> OWNER = SynchedEntityData.defineId(CorpseMannequin.class, EntityDataSerializers.STRING);
	public static final EntityDataAccessor<String> OWNER_NAME = SynchedEntityData.defineId(CorpseMannequin.class, EntityDataSerializers.STRING);
	/** The dead player's skin ("textures" of their profile), value and signature: "" for none. */
	public static final EntityDataAccessor<String> SKIN = SynchedEntityData.defineId(CorpseMannequin.class, EntityDataSerializers.STRING);
	public static final EntityDataAccessor<String> SKIN_SIGNATURE = SynchedEntityData.defineId(CorpseMannequin.class, EntityDataSerializers.STRING);

	/** The corpse it stands for; null once that is over. */
	PlayerCorpses.Corpse corpse;
	private final Map<EquipmentSlot, ItemStack> worn = new EnumMap<>(EquipmentSlot.class);

	CorpseMannequin(EntityType<? extends LivingEntity> type, Level level) {
		super(type, level);
		setNoGravity(true);
		setSilent(true);
		setInvulnerable(true);
		noPhysics = true;
		setPose(Pose.SWIMMING);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(ABSORPTION, 0.0F);
		builder.define(SCORE, 0);
		builder.define(LAYERS, (byte) 0);
		builder.define(MAIN_ARM, (byte) HumanoidArm.RIGHT.getId());
		builder.define(SHOULDER_LEFT, new CompoundTag());
		builder.define(SHOULDER_RIGHT, new CompoundTag());
		builder.define(OWNER, "");
		builder.define(OWNER_NAME, "");
		builder.define(SKIN, "");
		builder.define(SKIN_SIGNATURE, "");
	}

	/** Dressed as this dead player: their skin (with the layers they show) and their main arm. */
	void lookLike(Player dead) {
		byte layers = 0;
		for (PlayerModelPart part : PlayerModelPart.values()) {
			if (dead.isModelPartShown(part)) {
				layers |= (byte) part.getMask();
			}
		}
		entityData.set(LAYERS, layers);
		entityData.set(MAIN_ARM, (byte) dead.getMainArm().getId());
		entityData.set(OWNER, dead.getUUID().toString());
		entityData.set(OWNER_NAME, dead.getGameProfile().getName());
		Property skin = dead.getGameProfile().getProperties().get("textures").stream().findFirst().orElse(null);
		entityData.set(SKIN, skin == null ? "" : skin.value());
		entityData.set(SKIN_SIGNATURE, skin == null || skin.signature() == null ? "" : skin.signature());
		setYRot(dead.getYRot());
		yBodyRot = dead.yBodyRot;
	}

	/** How it looks, to be kept while the corpse is put away or saved (see PlayerCorpses). */
	Look look() {
		return new Look(java.util.UUID.fromString(entityData.get(OWNER)), entityData.get(OWNER_NAME), entityData.get(SKIN), entityData.get(SKIN_SIGNATURE),
				entityData.get(LAYERS), getMainArm() == HumanoidArm.LEFT, getYRot(), yBodyRot);
	}

	/** Dressed as the player of a corpse brought back (its chunk loaded again, the world opened again): the look it had. */
	void lookLike(Look look) {
		entityData.set(LAYERS, look.layers());
		entityData.set(MAIN_ARM, (byte) (look.leftHanded() ? HumanoidArm.LEFT : HumanoidArm.RIGHT).getId());
		entityData.set(OWNER, look.owner().toString());
		entityData.set(OWNER_NAME, look.name());
		entityData.set(SKIN, look.skin());
		entityData.set(SKIN_SIGNATURE, look.signature());
		setYRot(look.yaw());
		yBodyRot = look.bodyYaw();
	}

	/** Whether the dead player showed this skin layer. */
	public boolean isModelPartShown(PlayerModelPart part) {
		return (entityData.get(LAYERS) & part.getMask()) != 0;
	}

	@Override
	public HumanoidArm getMainArm() {
		return entityData.get(MAIN_ARM) == HumanoidArm.LEFT.getId() ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
	}

	// Its own armor and held items (before 1.21.5 a living entity keeps none by itself).
	@Override
	public ItemStack getItemBySlot(EquipmentSlot slot) {
		return worn.getOrDefault(slot, ItemStack.EMPTY);
	}

	@Override
	public void setItemSlot(EquipmentSlot slot, ItemStack stack) {
		worn.put(slot, stack);
	}

	/** What it wears (asked for before 1.21.5). */
	public Iterable<ItemStack> getArmorSlots() {
		return List.of(getItemBySlot(EquipmentSlot.FEET), getItemBySlot(EquipmentSlot.LEGS), getItemBySlot(EquipmentSlot.CHEST), getItemBySlot(EquipmentSlot.HEAD));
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
	 * A corpse's flames: the game lights it as it lights any mob (lava, fire), but never lets it burn out by itself;
	 * only water, rain or powder snow puts it out (the game does that too, as it does a mob's). The clients draw the
	 * flames on the body as the corpse entity's own.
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

	/** Fire time kept on a burning corpse's entity: a second, topped up every tick. */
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
		// The corpse is kept by PlayerCorpses, which makes a new entity when it comes back.
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}
}
