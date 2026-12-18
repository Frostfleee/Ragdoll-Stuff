package com.frostfleee.ragdollstuff;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.inventory.Slot;

/** A menu slot, made the way this game version makes them (before 26.4 a slot has no place in its menu). */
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

	@Override
	public ResourceLocation getNoItemIcon() {
		return switch (outline) {
			case HELMET -> InventoryMenu.EMPTY_ARMOR_SLOT_HELMET;
			case CHESTPLATE -> InventoryMenu.EMPTY_ARMOR_SLOT_CHESTPLATE;
			case LEGGINGS -> InventoryMenu.EMPTY_ARMOR_SLOT_LEGGINGS;
			case BOOTS -> InventoryMenu.EMPTY_ARMOR_SLOT_BOOTS;
			case SHIELD -> InventoryMenu.EMPTY_ARMOR_SLOT_SHIELD;
			default -> super.getNoItemIcon();
		};
	}
}
