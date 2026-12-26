package com.frostfleee.ragdollstuff;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.Mannequin;

/** What this game version names its own way: this mod's ids (in its id type) and the mannequin's type. */
public final class GameApi {
	public static final Identifier PLAYER_CORPSE = Identifier.fromNamespaceAndPath(RagdollStuff.MOD_ID, "player_corpse");
	public static final ResourceKey<EntityType<?>> PLAYER_CORPSE_KEY = ResourceKey.create(Registries.ENTITY_TYPE, PLAYER_CORPSE);

	/** The game's own mannequin. */
	public static EntityType<Mannequin> mannequin() {
		return EntityTypes.MANNEQUIN;
	}

	/** A player's name, from their profile. */
	public static String name(net.minecraft.world.entity.player.Player player) {
		return player.getGameProfile().name();
	}

	/** The hotbar slot a player holds. */
	public static int selectedSlot(net.minecraft.world.entity.player.Inventory inventory) {
		return inventory.getSelectedSlot();
	}

	public static void selectSlot(net.minecraft.world.entity.player.Inventory inventory, int slot) {
		inventory.setSelectedSlot(slot);
	}

	/** The slot an item is worn in, or null for one that is not worn. */
	public static net.minecraft.world.entity.EquipmentSlot wornIn(net.minecraft.world.item.ItemStack stack) {
		var equippable = stack.get(net.minecraft.core.component.DataComponents.EQUIPPABLE);
		return equippable == null ? null : equippable.slot();
	}

	/** The entity's command tags. */
	public static java.util.Set<String> tags(net.minecraft.world.entity.Entity entity) {
		return entity.entityTags();
	}

	/** An item stack as saved with a corpse, the empty one too. */
	static final com.mojang.serialization.Codec<net.minecraft.world.item.ItemStack> STACKS = net.minecraft.world.item.ItemStack.OPTIONAL_CODEC;

	static net.minecraft.nbt.CompoundTag readFile(java.nio.file.Path path) throws java.io.IOException {
		return net.minecraft.nbt.NbtIo.readCompressed(path, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
	}

	static void writeFile(net.minecraft.nbt.CompoundTag tag, java.nio.file.Path path) throws java.io.IOException {
		net.minecraft.nbt.NbtIo.writeCompressed(tag, path);
	}

	private GameApi() {
	}
}
