package com.frostfleee.ragdollstuff;

import java.util.function.Predicate;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * A player's corpse opened for looting: its 41 slots laid out like the inventory screen (armor down the left, the
 * offhand under the model, then the main inventory and the hotbar), with the looter's own inventory below. It is a
 * storage like a chest: items go in and out, armor only into its own slot, as in the inventory. The server and the modded client build the same slots in the same order; the menu travels as a
 * plain 9x6 chest menu, whose screen the client swaps for its own (see CorpseScreen).
 */
public final class CorpseMenu extends AbstractContainerMenu {
	/** How far the inventory-like part is moved down, under a title line like a chest's. */
	public static final int TITLE_SPACE = 10;
	/** Where the looter's own inventory starts, below the corpse's. */
	public static final int LOOTER_TOP = 174 + TITLE_SPACE;
	public static final int WIDTH = 176, HEIGHT = 256 + TITLE_SPACE;
	private final Container corpse;
	private final Predicate<Player> valid;

	public CorpseMenu(int id, Inventory looter, Container corpse, Predicate<Player> valid) {
		super(MenuType.GENERIC_9x6, id);
		this.corpse = corpse;
		this.valid = valid;
		corpse.startOpen(looter.player);
		// The corpse, in the inventory's numbering: head to feet down the left, the offhand, then main and hotbar.
		// Empty, each shows the outline the inventory screen shows there.
		int[] armor = {PlayerCorpses.HEAD, PlayerCorpses.CHEST, PlayerCorpses.LEGS, PlayerCorpses.FEET};
		EquipmentSlot[] worn = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
		int[] outlines = {MenuSlot.HELMET, MenuSlot.CHESTPLATE, MenuSlot.LEGGINGS, MenuSlot.BOOTS};
		int top = TITLE_SPACE;
		for (int i = 0; i < 4; i++) {
			addSlot(new CorpseSlot(corpse, armor[i], 8, top + 8 + i * 18, outlines[i], worn[i], SlotPlace.EQUIPMENT));
		}
		addSlot(new CorpseSlot(corpse, PlayerCorpses.OFFHAND, 77, top + 62, MenuSlot.SHIELD, null, SlotPlace.EQUIPMENT));
		for (int row = 0; row < 3; row++) {
			for (int col = 0; col < 9; col++) {
				addSlot(new CorpseSlot(corpse, 9 + row * 9 + col, 8 + col * 18, top + 84 + row * 18, -1, null, SlotPlace.CONTAINER));
			}
		}
		for (int col = 0; col < 9; col++) {
			addSlot(new CorpseSlot(corpse, col, 8 + col * 18, top + 142, -1, null, SlotPlace.CONTAINER));
		}
		// The looter's inventory: main, then hotbar.
		for (int row = 0; row < 3; row++) {
			for (int col = 0; col < 9; col++) {
				addSlot(new MenuSlot(looter, 9 + row * 9 + col, 8 + col * 18, LOOTER_TOP + row * 18, SlotPlace.INVENTORY));
			}
		}
		for (int col = 0; col < 9; col++) {
			addSlot(new MenuSlot(looter, col, 8 + col * 18, LOOTER_TOP + 58, SlotPlace.HOTBAR));
		}
	}

	/** The corpse's slot that shows this item slot of the inventory numbering (the screen's model wears the armor). */
	public ItemStack corpseItem(int inventorySlot) {
		return corpse.getItem(inventorySlot);
	}

	/** Where the corpse's armor slots are in this menu (head to feet), its offhand, its main inventory and hotbar. */
	private static final int ARMOR = 0, OFFHAND = 4, MAIN = 5, CORPSE_END = PlayerCorpses.SLOTS;
	/** For the self-test's log: the last shift-click a server's corpse menu handled, and what came of it. */
	public static volatile String lastQuickMove = "none";

	@Override
	public ItemStack quickMoveStack(Player player, int index) {
		// Shift-click: from the corpse into the looter's inventory; from the looter's into the corpse, armor first into its
		// own empty slot (as the inventory does), anything else into its main inventory and hotbar.
		if (index < 0 || index >= slots.size()) {
			return ItemStack.EMPTY;
		}
		Slot slot = slots.get(index);
		if (!slot.hasItem()) {
			if (!player.level().isClientSide()) {
				lastQuickMove = "slot " + index + " empty (menu " + containerId + ", game time " + player.level().getGameTime() + ")";
			}
			return ItemStack.EMPTY;
		}
		ItemStack stack = slot.getItem();
		ItemStack before = stack.copy();
		boolean moved;
		if (index < CORPSE_END) {
			moved = moveItemStackTo(stack, CORPSE_END, slots.size(), true);
		} else {
			moved = false;
			for (int i = ARMOR; i < OFFHAND && !moved; i++) {
				Slot armor = slots.get(i);
				if (!armor.hasItem() && armor.mayPlace(stack)) {
					moved = moveItemStackTo(stack, i, i + 1, false);
				}
			}
			if (!moved) {
				moved = moveItemStackTo(stack, MAIN, CORPSE_END, false);
			}
		}
		if (!player.level().isClientSide()) {
			lastQuickMove = "slot " + index + " " + before + " moved " + moved + " (menu " + containerId + ", game time " + player.level().getGameTime() + ")";
		}
		if (!moved) {
			return ItemStack.EMPTY;
		}
		if (stack.isEmpty()) {
			slot.setByPlayer(ItemStack.EMPTY);
		} else {
			slot.setChanged();
		}
		return before;
	}

	@Override
	public boolean stillValid(Player player) {
		return valid.test(player);
	}

	@Override
	public void removed(Player player) {
		super.removed(player);
		corpse.stopOpen(player);
	}

	/** A corpse slot: an armor slot takes only armor for that slot, one at a time, and shows its outline while empty. */
	static final class CorpseSlot extends MenuSlot {
		private final EquipmentSlot armor;

		CorpseSlot(Container container, int slot, int x, int y, int outline, EquipmentSlot armor, SlotPlace place) {
			super(container, slot, x, y, place, outline);
			this.armor = armor;
		}

		@Override
		public boolean mayPlace(ItemStack stack) {
			if (armor == null) {
				return true;
			}
			return GameApi.wornIn(stack) == armor;
		}

		@Override
		public int getMaxStackSize() {
			return armor == null ? super.getMaxStackSize() : 1;
		}
	}
}
