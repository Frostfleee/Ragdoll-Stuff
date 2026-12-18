package com.frostfleee.ragdollstuff.client;

import com.frostfleee.ragdollstuff.CorpseMenu;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;

/**
 * The loot screen of a player's corpse: the top is the inventory screen as the dead player had it (their armor down the
 * left, their model wearing it, the offhand, the main inventory and the hotbar), the looter's own inventory below.
 * Before 1.21.9 the game draws textures differently on nearly every version, so this one paints the game's own panel,
 * slots and model box itself, in the game's colors.
 */
public final class CorpseScreen extends AbstractContainerScreen<CorpseMenu> {
	private static final int LABEL = 0xFF404040;
	private static final int PANEL = 0xFFC6C6C6, LIGHT = 0xFFFFFFFF, SHADE = 0xFF555555, EDGE = 0xFF000000;
	private static final int SLOT = 0xFF8B8B8B, SLOT_DARK = 0xFF373737;
	/**
	 * The corpse's entity id: its stand-in player, whose look the model copies, is looked up every frame. Right after a
	 * respawn the server may send the corpse again only after its loot screen opened (and a corpse sent again is a new
	 * entity), so the model appears as soon as it is here.
	 */
	private final int corpseId;
	private CorpseBody corpse;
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
		return model == null ? "no model (corpse " + corpse + ")" : "model " + model.getGameProfile().getName() + " drawn " + modelDrawn + " times, invisible " + model.isInvisible()
				+ ", spectator " + model.isSpectator() + ", head " + model.getItemBySlot(EquipmentSlot.HEAD).getItem() + ", skin " + model.getSkin().texture();
	}

	/** For the self-test: saves a screenshot of the game as it is now, for a look by hand. */
	static void saveScreenshot(Minecraft minecraft) {
		net.minecraft.client.Screenshot.grab(minecraft.gameDirectory, minecraft.getMainRenderTarget(), message -> {
		});
	}

	/** For the self-test: a shift-click on this slot of the open menu. */
	static void quickMove(Minecraft minecraft, int containerId, int slot) {
		minecraft.gameMode.handleInventoryMouseClick(containerId, slot, 0, net.minecraft.world.inventory.ClickType.QUICK_MOVE, minecraft.player);
	}

	/** For the self-test: reads the game's picture as it is now. */
	static void readScreen(Minecraft minecraft, java.util.function.Consumer<com.mojang.blaze3d.platform.NativeImage> read) {
		try (com.mojang.blaze3d.platform.NativeImage image = net.minecraft.client.Screenshot.takeScreenshot(minecraft.getMainRenderTarget())) {
			read.accept(image);
		}
	}

	/** For the self-test: a pixel of a picture, as ARGB. */
	static int pixel(com.mojang.blaze3d.platform.NativeImage image, int x, int y) {
		return image.getPixel(x, y);
	}

	/** A player model in the corpse's skin, never in the level. */
	static final class Model extends RemotePlayer {
		private final GameProfile owner;

		Model(ClientLevel level, GameProfile owner) {
			// A UUID of its own: with the dead player's (here, often this very player) the game does not draw it.
			super(level, new GameProfile(java.util.UUID.randomUUID(), owner.getName()));
			this.owner = owner;
			// Drawing it reads its id (held items' models): one no entity has.
			setId(Integer.MIN_VALUE + 1);
		}

		@Override
		public PlayerSkin getSkin() {
			return CorpseBody.skinOf(owner);
		}

		/** No name tag over it: the game puts one over every player but the one you are. */
		@Override
		public boolean isInvisibleTo(Player player) {
			return true;
		}

		/** Copies the corpse's skin layers, main arm, armor and held items. */
		void copy(Player from) {
			getEntityData().set(DATA_PLAYER_MODE_CUSTOMISATION, from.getEntityData().get(DATA_PLAYER_MODE_CUSTOMISATION));
			setMainArm(from.getMainArm());
			for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
					EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND}) {
				setItemSlot(slot, from.getItemBySlot(slot).copy());
			}
		}
	}

	CorpseScreen(CorpseMenu menu, Inventory inventory, Component title, int corpseId) {
		super(menu, inventory, title);
		imageWidth = CorpseMenu.WIDTH;
		imageHeight = CorpseMenu.HEIGHT;
		Minecraft minecraft = Minecraft.getInstance();
		this.corpseId = corpseId;
		findCorpse(minecraft);
	}

	/** The corpse's stand-in player now, and a model in its skin once there is one. */
	private void findCorpse(Minecraft minecraft) {
		corpse = minecraft.level != null && minecraft.level.getEntity(corpseId) instanceof CorpseBody body ? body : null;
		if (model == null && corpse != null) {
			model = new Model(minecraft.level, corpse.owner());
		}
		inventoryLabelY = CorpseMenu.LOOTER_TOP - 12;
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.render(graphics, mouseX, mouseY, partialTick);
		renderTooltip(graphics, mouseX, mouseY);
	}

	@Override
	protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
		int x = leftPos, y = topPos, w = imageWidth, h = imageHeight;
		// The game's panel: a dark edge with cut corners, lit along the top and left, shaded along the bottom and right.
		graphics.fill(x + 1, y, x + w - 1, y + h, EDGE);
		graphics.fill(x, y + 1, x + w, y + h - 1, EDGE);
		graphics.fill(x + 1, y + 1, x + w - 1, y + h - 1, PANEL);
		graphics.fill(x + 1, y + 1, x + w - 3, y + 3, LIGHT);
		graphics.fill(x + 1, y + 1, x + 3, y + h - 3, LIGHT);
		graphics.fill(x + 3, y + h - 3, x + w - 1, y + h - 1, SHADE);
		graphics.fill(x + w - 3, y + 3, x + w - 1, y + h - 1, SHADE);
		// Each slot: sunk into the panel.
		for (Slot slot : menu.slots) {
			int sx = x + slot.x - 1, sy = y + slot.y - 1;
			graphics.fill(sx, sy, sx + 18, sy + 18, SLOT);
			graphics.fill(sx, sy, sx + 17, sy + 1, SLOT_DARK);
			graphics.fill(sx, sy, sx + 1, sy + 17, SLOT_DARK);
			graphics.fill(sx + 1, sy + 17, sx + 18, sy + 18, LIGHT);
			graphics.fill(sx + 17, sy + 1, sx + 18, sy + 18, LIGHT);
			drawOutline(graphics, slot, x + slot.x, y + slot.y);
		}
		// The model's box, black as in the inventory screen.
		int[] box = modelBox();
		graphics.fill(box[0] - 1, box[1] - 1, box[2] + 1, box[3] + 1, SLOT_DARK);
		graphics.fill(box[0], box[1], box[2] + 1, box[3] + 1, LIGHT);
		graphics.fill(box[0], box[1], box[2], box[3], EDGE);
		findCorpse(Minecraft.getInstance());
		if (model != null && corpse != null) {
			model.copy(corpse);
			modelDrawn++;
			InventoryScreen.renderEntityInInventoryFollowsMouse(graphics, box[0], box[1], box[2], box[3], 30, 0.0625F, mouseX, mouseY, model);
		}
	}

	/**
	 * An empty armor or offhand slot's outline, as the inventory screen shows it. The slot cannot ask the game to draw it
	 * (see MenuSlot), and its icon names a block atlas sprite on 1.21.2 and 1.21.3 ({@code item/...}) and a GUI sprite
	 * from 1.21.4: the name says which, so the same code draws it on all three.
	 */
	private void drawOutline(GuiGraphics graphics, Slot slot, int x, int y) {
		if (!(slot instanceof com.frostfleee.ragdollstuff.MenuSlot menuSlot) || slot.hasItem()) {
			return;
		}
		net.minecraft.resources.ResourceLocation icon = menuSlot.outlineIcon();
		if (icon == null) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		net.minecraft.client.renderer.texture.TextureAtlasSprite sprite = icon.getPath().startsWith("item/")
				? minecraft.getTextureAtlas(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS).apply(icon)
				: minecraft.getGuiSprites().getSprite(icon);
		graphics.blitSprite(net.minecraft.client.renderer.RenderType::guiTextured, sprite, x, y, 16, 16);
	}

	@Override
	protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
		// One line at the top, as a chest's title.
		graphics.drawString(font, title, titleLabelX, titleLabelY, LABEL, false);
		graphics.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, LABEL, false);
	}
}
