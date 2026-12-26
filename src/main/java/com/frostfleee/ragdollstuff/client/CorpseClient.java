package com.frostfleee.ragdollstuff.client;

import com.frostfleee.lib.client.RemoteRagdolls;
import com.frostfleee.lib.net.RagdollMessages;
import com.frostfleee.ragdollstuff.CorpseMenu;
import com.frostfleee.ragdollstuff.PlayerCorpses;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.inventory.MenuType;

/**
 * The client half of Lootable Player Corpses: each corpse with items is a mannequin the server made, which the library
 * draws as the corpse's body (the server says which, {@link RagdollMessages#corpse}); the Loot key opens it while
 * looking at it, and its loot screen is this mod's own (CorpseScreen) instead of the chest screen the menu arrives as.
 */
public final class CorpseClient {
	/** Loot the corpse looked at (E, the inventory key's own key: it wins only while looking at a corpse). */
	public static KeyMapping lootKey;
	private static final Map<Integer, RagdollMessages.Corpse> CORPSES = new HashMap<>();
	/** This player's own corpses kept on this client while they are dead, which the server no longer sends them. */
	private static final java.util.List<Entity> KEPT = new java.util.ArrayList<>();
	/** The corpse this player last asked to loot: the loot screen is its. */
	private static int looting = -1;

	private CorpseClient() {
	}

	/** The server's rules (Carry Others' Corpses, Arrow Sync): until told, none. */
	static RagdollMessages.Rules rules = RagdollMessages.Rules.OPEN;

	/**
	 * Whether this player may hold the server's body with this id: with Carry Others' Corpses off, not another player's
	 * corpse (one with items, or a dead player's own body).
	 */
	static boolean mayCarry(int bodyId) {
		if (rules.carryOthersCorpses()) {
			return true;
		}
		Minecraft minecraft = Minecraft.getInstance();
		RemoteRagdolls.Remote remote = RemoteRagdolls.of(bodyId);
		if (minecraft.player == null || remote == null || remote.living) {
			return true;
		}
		RagdollMessages.Corpse corpse = CORPSES.get(bodyId);
		if (corpse != null) {
			return corpse.owner().equals(minecraft.player.getUUID());
		}
		Entity entity = minecraft.level == null ? null : minecraft.level.getEntity(bodyId);
		return !(entity instanceof net.minecraft.world.entity.player.Player dead) || dead == minecraft.player;
	}

	static {
		com.frostfleee.lib.client.BodyHandling.serverHoldable = CorpseClient::mayCarry;
		com.frostfleee.lib.client.BodyHandling.serverExtra = id -> lootable(id) && lootKey != null
				? new Component[] {lootKey.getTranslatedKeyMessage(), Component.translatable("ragdollstuff.hud.loot")}
				: null;
	}

	/** Looks at a message from the server before the library does: a corpse's arrival and its end are handled here too. */
	static void peek(byte[] message) {
		try {
			DataInputStream in = RagdollMessages.read(message);
			byte type = in.readByte();
			if (type == RagdollMessages.CORPSE) {
				RagdollMessages.Corpse corpse = RagdollMessages.readCorpse(in);
				CORPSES.put(corpse.bodyId(), corpse);
				// Its mannequin is drawn as the body; the dead player, while they lie dead, as nothing.
				RemoteRagdolls.standIn(corpse.diedAsId(), corpse.bodyId());
				// Its flames: the mannequin's own, which a dead player (sent no entity data) only learns this way.
				Minecraft minecraft = Minecraft.getInstance();
				net.minecraft.world.entity.Entity mannequin = minecraft.level == null ? null : minecraft.level.getEntity(corpse.bodyId());
				if (mannequin != null) {
					mannequin.setSharedFlagOnFire(corpse.burning());
				}
			} else if (type == RagdollMessages.RULES) {
				rules = RagdollMessages.readRules(in);
				com.frostfleee.lib.core.ArrowRules.told(rules.arrowSync(), rules.arrowsNailBodies());
			} else if (type == RagdollMessages.END) {
				int id = in.readInt();
				if (CORPSES.remove(id) != null) {
					dropKept(Minecraft.getInstance(), id);
				}
			}
		} catch (IOException | RuntimeException e) {
			com.frostfleee.ragdollstuff.RagdollStuff.LOGGER.warn("Could not handle a corpse message", e);
		}
	}

	/**
	 * The server is taking an entity away from this client. A second after a player dies the game removes them from the
	 * level, and the server then stops sending them every entity: their corpse with items too, which (unlike a corpse
	 * that is the player themself) vanished, and the death camera turned around nothing. So while this player is dead,
	 * their own corpse stays here; it goes when it ends ({@link #peek}) or when they are back ({@link #beforeTick}).
	 */
	public static boolean keepWhileDead(net.minecraft.client.multiplayer.ClientLevel level, int id) {
		Minecraft minecraft = Minecraft.getInstance();
		if (dropping || minecraft.player == null || minecraft.player.level() != level || !minecraft.player.isDeadOrDying() || !CORPSES.containsKey(id)
				|| RemoteRagdolls.drawnAs(minecraft.player.getId()) != id) {
			return false;
		}
		Entity corpse = level.getEntity(id);
		if (corpse == null || KEPT.contains(corpse)) {
			return false;
		}
		KEPT.add(corpse);
		return true;
	}

	/** Takes away the corpses kept while dead: now the server sends them again if they are in sight. */
	private static void dropKept(Minecraft minecraft, int onlyId) {
		for (Entity corpse : java.util.List.copyOf(KEPT)) {
			if (onlyId >= 0 && corpse.getId() != onlyId) {
				continue;
			}
			KEPT.remove(corpse);
			// Only if it is still this one: the server may already have sent it again (a new entity with the same id).
			if (minecraft.level != null && minecraft.level.getEntity(corpse.getId()) == corpse) {
				dropping = true;
				try {
					minecraft.level.removeEntity(corpse.getId(), Entity.RemovalReason.DISCARDED);
				} finally {
					dropping = false;
				}
			}
		}
	}

	private static boolean dropping;
	/** For the self-test's log: what the loot screen found at the corpse's id when it opened. */
	static String lastOpen = "never opened";

	/** For the self-test: how many corpses are kept for a dead player. */
	static int kept() {
		return KEPT.size();
	}

	static void clear() {
		KEPT.clear();
		CORPSES.clear();
		rules = RagdollMessages.Rules.OPEN;
		com.frostfleee.lib.core.ArrowRules.clear();
		looting = -1;
	}

	/** Whether this body is a corpse this player may loot. */
	static boolean lootable(int bodyId) {
		RagdollMessages.Corpse corpse = CORPSES.get(bodyId);
		return corpse != null && corpse.lootable();
	}

	/** For the self-test: presses Loot on this corpse, wherever the player looks. */
	static void lootForTest(int bodyId) {
		looting = bodyId;
		StuffClient.press(RagdollMessages.loot(bodyId));
	}

	/** For the self-test's log: the corpses heard of, and what the level has at each one's id. */
	static String describe() {
		var level = Minecraft.getInstance().level;
		StringBuilder text = new StringBuilder("corpses");
		for (int id : CORPSES.keySet()) {
			Entity entity = level == null ? null : level.getEntity(id);
			text.append(' ').append(id).append('=').append(entity == null ? "nothing" : entity.getType().toShortString())
					.append(RemoteRagdolls.isBodyEntity(id) ? " drawn as its body" : " NOT drawn as a body");
		}
		return text.toString();
	}

	/** At the start of every client tick, before the game handles its keys: the Loot key. */
	static void beforeTick(Minecraft minecraft) {
		if (!KEPT.isEmpty() && (minecraft.player == null || !minecraft.player.isDeadOrDying())) {
			dropKept(minecraft, -1);
		}
		boolean pressed = false;
		while (lootKey != null && lootKey.consumeClick()) {
			pressed = true;
		}
		if (pressed && minecraft.player != null && com.frostfleee.lib.client.Compat.screen() == null) {
			int target = com.frostfleee.lib.client.BodyHandling.lookedAtServerBody();
			if (target >= 0 && lootable(target)) {
				// Wins over the inventory key (both are E unless rebound): the inventory does not open this time.
				while (minecraft.options.keyInventory.consumeClick()) {
					// drained
				}
				looting = target;
				StuffClient.press(RagdollMessages.loot(target));
			}
		}
	}

	/**
	 * The server opened a menu: a corpse's (by its title) gets this mod's loot screen. Returns false for any other, which
	 * the game opens as usual.
	 */
	public static boolean open(MenuType<?> type, Minecraft minecraft, int id, Component title) {
		if (type != MenuType.GENERIC_9x6 || minecraft.player == null || minecraft.level == null
				|| !(title.getContents() instanceof TranslatableContents key) || !PlayerCorpses.TITLE_KEY.equals(key.getKey())) {
			return false;
		}
		CorpseMenu menu = new CorpseMenu(id, minecraft.player.getInventory(), new SimpleContainer(PlayerCorpses.SLOTS), player -> true);
		minecraft.player.containerMenu = menu;
		Entity at = minecraft.level.getEntity(looting);
		lastOpen = "looting " + looting + ": " + (at == null ? "nothing yet" : at.getClass().getName()) + " when the screen opened";
		com.frostfleee.lib.client.Compat.setScreen(new CorpseScreen(menu, minecraft.player.getInventory(), title, looting));
		return true;
	}
}
