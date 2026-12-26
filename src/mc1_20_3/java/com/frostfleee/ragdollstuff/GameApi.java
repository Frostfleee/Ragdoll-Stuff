package com.frostfleee.ragdollstuff;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;

/** What this game version names its own way: this mod's ids (in its id type), and how an entity type is made. */
public final class GameApi {
	public static final ResourceLocation PLAYER_CORPSE = new ResourceLocation(RagdollStuff.MOD_ID, "player_corpse");
	public static final ResourceKey<EntityType<?>> PLAYER_CORPSE_KEY = ResourceKey.create(Registries.ENTITY_TYPE, PLAYER_CORPSE);

	/** The player corpse's type, from its builder. */
	static <T extends net.minecraft.world.entity.Entity> EntityType<T> build(EntityType.Builder<T> builder) {
		return builder.build(PLAYER_CORPSE.toString());
	}

	/** A player's name, from their profile. */
	public static String name(net.minecraft.world.entity.player.Player player) {
		return player.getGameProfile().getName();
	}

	/** The hotbar slot a player holds. */
	public static int selectedSlot(net.minecraft.world.entity.player.Inventory inventory) {
		return inventory.selected;
	}

	public static void selectSlot(net.minecraft.world.entity.player.Inventory inventory, int slot) {
		inventory.selected = slot;
	}

	/** The slot an item is worn in, or null for one that is not worn. */
	public static net.minecraft.world.entity.EquipmentSlot wornIn(net.minecraft.world.item.ItemStack stack) {
		net.minecraft.world.item.Equipable equipable = net.minecraft.world.item.Equipable.get(stack);
		return equipable == null ? null : equipable.getEquipmentSlot();
	}

	/** The entity's command tags. */
	public static java.util.Set<String> tags(net.minecraft.world.entity.Entity entity) {
		return entity.getTags();
	}

	/** An item stack as saved with a corpse, the empty one too. */
	static final com.mojang.serialization.Codec<net.minecraft.world.item.ItemStack> STACKS = net.minecraft.nbt.CompoundTag.CODEC.xmap(net.minecraft.world.item.ItemStack::of, stack -> stack.save(new net.minecraft.nbt.CompoundTag()));

	static net.minecraft.nbt.CompoundTag readFile(java.nio.file.Path path) throws java.io.IOException {
		return net.minecraft.nbt.NbtIo.readCompressed(path, net.minecraft.nbt.NbtAccounter.unlimitedHeap());
	}

	static void writeFile(net.minecraft.nbt.CompoundTag tag, java.nio.file.Path path) throws java.io.IOException {
		net.minecraft.nbt.NbtIo.writeCompressed(tag, path);
	}

	private GameApi() {
	}
}
