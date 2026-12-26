package com.frostfleee.ragdollstuff.client;

import com.frostfleee.ragdollstuff.CorpseMenu;
import com.mojang.authlib.GameProfile;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.PlayerSkin;
import net.minecraft.world.entity.player.Inventory;

/**
 * The loot screen of a player's corpse: the top is the inventory screen as the dead player had it (their armor down the
 * left, their model wearing it, the offhand, the main inventory and the hotbar), the looter's own inventory below.
 */
public final class CorpseScreen extends AbstractContainerScreen<CorpseMenu> {
	private static final Identifier CHEST = Identifier.withDefaultNamespace("textures/gui/container/generic_54.png");
	private static final int LABEL = 0xFF404040;
	/**
	 * The corpse's entity id: its mannequin, whose look the model copies, is looked up every frame. Right after a
	 * respawn the server may send the corpse again only after its loot screen opened (and a corpse sent again is a new
	 * entity), so the model appears as soon as it is here.
	 */
	private final int corpseId;
	private Avatar corpse;
	/** Drawn in the model's box: the dead player standing, with their skin layers, wearing and holding what the corpse has. */
	private Model model;
	/** For the self-test: how many times the model was drawn. */
	int modelDrawn;

	/** For the self-test: whether the model has been drawn with the corpse's look (once the corpse is here). */
	boolean modelReady() {
		return model != null && corpse != null && modelDrawn > 0;
	}

	/** For the self-test: the model box on the screen, in GUI pixels {x0, y0, x1, y1}. */
	int[] modelBox() {
		int shift = CorpseMenu.TITLE_SPACE;
		return new int[] {leftPos + 26, topPos + shift + 8, leftPos + 75, topPos + shift + 78};
	}

	/** For the self-test's log: what the model box has. */
	String describeModel() {
		return model == null ? "no model (corpse " + corpse + ")" : "model " + model.getGameProfile().name() + " drawn " + modelDrawn + " times, invisible " + model.isInvisible()
				+ ", spectator " + model.isSpectator() + ", head " + model.getItemBySlot(EquipmentSlot.HEAD).getItem() + ", skin " + model.getSkin().body();
	}

	/** For the self-test: saves a screenshot of the game as it is now, for a look by hand. */
	static void saveScreenshot(Minecraft minecraft) {
		net.minecraft.client.Screenshot.grab(minecraft.gameDirectory, minecraft.gameRenderer.mainRenderTarget(), message -> {
		});
	}

	/** For the self-test: a shift-click on this slot of the open menu. */
	static void quickMove(Minecraft minecraft, int containerId, int slot) {
		minecraft.gameMode.handleContainerInput(containerId, slot, 0, net.minecraft.world.inventory.ContainerInput.QUICK_MOVE, minecraft.player);
	}

	/** For the self-test: a pixel of a picture, as ARGB. */
	static int pixel(com.mojang.blaze3d.platform.NativeImage image, int x, int y) {
		return image.getPixel(x, y);
	}

	/** For the self-test: reads the game's picture as it is now. */
	static void readScreen(Minecraft minecraft, java.util.function.Consumer<com.mojang.blaze3d.platform.NativeImage> read) {
		net.minecraft.client.Screenshot.takeScreenshot(minecraft.gameRenderer.mainRenderTarget(), read);
	}

	/** A player model in the corpse's skin, never in the level. */
	static final class Model extends RemotePlayer {
		private final Supplier<PlayerSkin> skin;

		Model(ClientLevel level, GameProfile profile) {
			// A UUID of its own: with the dead player's (here, often this very player) the game does not draw it.
			super(level, new GameProfile(java.util.UUID.randomUUID(), profile.name(), profile.properties()));
			skin = Minecraft.getInstance().getSkinManager().createLookup(profile, false);
			// Drawing it reads its id (held items' models): one no entity has.
			setId(Integer.MIN_VALUE + 1);
		}

		@Override
		public PlayerSkin getSkin() {
			return skin.get();
		}

		/** Copies the mannequin's skin layers, main arm, armor and held items. */
		void copy(Avatar from) {
			getEntityData().set(DATA_PLAYER_MODE_CUSTOMISATION, from.getEntityData().get(DATA_PLAYER_MODE_CUSTOMISATION));
			setMainArm(from.getMainArm());
			for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
					EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
				setItemSlot(slot, from.getItemBySlot(slot).copy());
			}
		}
	}

	CorpseScreen(CorpseMenu menu, Inventory inventory, Component title, int corpseId) {
		super(menu, inventory, title, CorpseMenu.WIDTH, CorpseMenu.HEIGHT);
		Minecraft minecraft = Minecraft.getInstance();
		this.corpseId = corpseId;
		findCorpse(minecraft);
	}

	/** The corpse's mannequin now, and a model in its skin once there is one. */
	private void findCorpse(Minecraft minecraft) {
		corpse = minecraft.level != null && minecraft.level.getEntity(corpseId) instanceof Avatar avatar ? avatar : null;
		if (model == null && corpse != null) {
			model = new Model(minecraft.level, corpse.getProfile().partialProfile());
		}
		inventoryLabelY = CorpseMenu.LOOTER_TOP - 12;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		super.extractBackground(graphics, mouseX, mouseY, partialTick);
		int x = leftPos, y = topPos;
		// A chest screen's top with its title line; the inventory screen from its first slots down to the hotbar, its
		// crafting grid painted over; then a chest screen's player inventory.
		int shift = CorpseMenu.TITLE_SPACE;
		picture(graphics, CHEST, x, y, 0, 17);
		picture(graphics, INVENTORY_LOCATION, x, y + 17, 7, 153);
		// Up to x 171: the result slot's right edge (x 170) would show as a thin white line.
		graphics.fill(x + 96, y + shift + 7, x + 171, y + shift + 60, 0xFFC6C6C6);
		picture(graphics, CHEST, x, y + shift + 160, 126, 96);
		findCorpse(Minecraft.getInstance());
		if (model != null && corpse != null) {
			model.copy(corpse);
			modelDrawn++;
			InventoryScreen.extractEntityInInventoryFollowsMouse(graphics, x + 26, y + shift + 8, x + 75, y + shift + 78, 30, 0.0625F, mouseX, mouseY, model);
		}
	}

	/** A strip of a 256 by 256 picture, 176 wide, from this row down. Without a pipeline: 26.3 moved its class, and one jar runs on 26.2 and 26.3. */
	private static void picture(GuiGraphicsExtractor graphics, net.minecraft.resources.Identifier picture, int x, int y, int row, int height) {
		graphics.blit(picture, x, y, x + 176, y + height, 0.0F, 176 / 256.0F, row / 256.0F, (row + height) / 256.0F);
	}

	@Override
	protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		// One line at the top, as a chest's title.
		graphics.text(font, title, titleLabelX, titleLabelY, LABEL, false);
		graphics.text(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, LABEL, false);
	}
}
