package com.frostfleee.ragdollstuff;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;

/**
 * A menu slot, made the way this game version makes them (before 26.4 a slot has no place in its menu).
 * <p>
 * One jar serves 1.21.2 to 1.21.4, and a slot's own empty icon differs between them (1.21.2 and 1.21.3 ask for a
 * {@code Pair} of atlas and sprite, 1.21.4 for a GUI sprite), so this slot overrides neither: the loot screen draws an
 * empty slot's outline itself, from {@link #outlineIcon()} (see CorpseScreen).
 */
public class MenuSlot extends Slot {
	/** What an empty slot shows: {@link #HELMET} to {@link #SHIELD}, or -1 for nothing. */
	private final int outline;
	public static final int HELMET = 0, CHESTPLATE = 1, LEGGINGS = 2, BOOTS = 3, SHIELD = 4;

	public MenuSlot(Container container, int slot, int x, int y, SlotPlace place) {
		this(container, slot, x, y, place, -1);
	}

	public MenuSlot(Container container, int slot, int x, int y, SlotPlace place, int outline) {
		super(container, slot, x, y);
		this.outline = outline;
	}

	/**
	 * The game's own icon for this slot's outline, or null for none. On 1.21.2 and 1.21.3 it names a sprite of the block
	 * atlas ({@code item/empty_armor_slot_...}), from 1.21.4 one of the GUI sprites ({@code container/slot/...}).
	 */
	public ResourceLocation outlineIcon() {
		return switch (outline) {
			case HELMET -> InventoryMenu.EMPTY_ARMOR_SLOT_HELMET;
			case CHESTPLATE -> InventoryMenu.EMPTY_ARMOR_SLOT_CHESTPLATE;
			case LEGGINGS -> InventoryMenu.EMPTY_ARMOR_SLOT_LEGGINGS;
			case BOOTS -> InventoryMenu.EMPTY_ARMOR_SLOT_BOOTS;
			case SHIELD -> InventoryMenu.EMPTY_ARMOR_SLOT_SHIELD;
			default -> null;
		};
	}
}
