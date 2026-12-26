package com.frostfleee.ragdollstuff.client;

import com.frostfleee.lib.client.RemoteRagdolls;
import com.frostfleee.lib.net.RagdollMessages;
import java.util.function.Consumer;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * The client half of Ragdoll Stuff: it says hello to the server, hands the server's messages about bodies to the
 * library (which draws them), handles the ragdoll key, and lets the library's body handling (holding and pushing, see
 * BodyHandling) reach the server. Each loader's entrypoint registers the keys and forwards its
 * events here, and gives {@link #sender} a way to send a message to the server.
 */
public final class StuffClient {
	/** Sends a message to the server; set by the loader's entrypoint. */
	public static Consumer<byte[]> sender;
	/** Go limp, and get back up (R). */
	public static KeyMapping ragdollKey;
	private static boolean limp;
	private static CameraType viewBeforeLimp;
	private StuffClient() {
	}

	static {
		// Limp mobs and players stand still on this client too, where the server's body puts them.
		com.frostfleee.ragdollstuff.Limp.onClient = entity -> RemoteRagdolls.isLimp(entity.getId());
		// The bodies the server runs are held and pushed through the server.
		com.frostfleee.lib.client.BodyHandling.server = StuffClient::send;
		// Its guide and outline follow this mod's own settings.
		com.frostfleee.lib.client.BodyHandling.serverGuide = () -> com.frostfleee.ragdollstuff.StuffConfig.get().bodyInteractionsGuide;
		com.frostfleee.lib.client.BodyHandling.serverOutline = () -> com.frostfleee.ragdollstuff.StuffConfig.get().bodyInteractionsOutline;
		com.frostfleee.lib.client.BodyHandling.serverFight = () -> com.frostfleee.ragdollstuff.StuffConfig.get().fightThroughBodies;
	}

	/**
	 * The code of a keyboard key by its name ("r"), for a key's default. Looked up, never written as a number: 26.3
	 * numbers the keys anew (E was 69 and is 8 there), and one jar covers 26.2 and 26.3.
	 */
	public static int keyCode(String name) {
		return com.mojang.blaze3d.platform.InputConstants.getKey("key.keyboard." + name).getValue();
	}

	/** Once, when the game starts. */
	public static void setUp() {
		CorpseLook.setUp();
		StuffSettings.register();
	}

	/** Once {@link #ragdollKey} and the loot key are made. */
	public static void addKeys() {
		StuffSettings.addKeys();
	}

	/** The client joined a server (or a single player world): tell it this player has the mod. */
	public static void onJoin() {
		RemoteRagdolls.clear();
		CorpseClient.clear();
		limp = false;
		com.frostfleee.lib.client.BodyHandling.reset();
		send(RagdollMessages.hello());
	}

	public static void onLeave() {
		RemoteRagdolls.clear();
		CorpseClient.clear();
		restoreCamera(Minecraft.getInstance());
		limp = false;
		com.frostfleee.lib.client.BodyHandling.reset();
	}

	/** A message from the server. Runs on the client's main thread. */
	public static void onMessage(byte[] message) {
		CorpseClient.peek(message);
		RemoteRagdolls.receive(message);
	}

	/** At the start of every client tick, before the game handles its keys. */
	public static void beforeTick(Minecraft minecraft) {
		CorpseClient.beforeTick(minecraft);
	}

	/** At the end of every client tick. */
	public static void onTick(Minecraft minecraft) {
		StuffSelfTest.tick(minecraft);
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		while (ragdollKey != null && ragdollKey.consumeClick()) {
			send(RagdollMessages.toggle());
		}
		RemoteRagdolls.Remote remote = RemoteRagdolls.of(player.getId());
		boolean nowLimp = remote != null && remote.living && !remote.ended();
		if (nowLimp) {
			if (!limp) {
				// Watch your own body fall: the view goes behind you while you are limp, and back when you stand.
				viewBeforeLimp = minecraft.options.getCameraType();
				minecraft.options.setCameraType(CameraType.THIRD_PERSON_BACK);
			}
			// The server moves the body; you are held where it lies, so the game sends the server that place.
			Vec3 torso = remote.torso();
			if (torso != null) {
				if (limp && heldAt != null && player.position().distanceToSqr(heldAt) > 1.0e-6) {
					// Moved since last tick by something else: the server sent the player back.
					snapBacks++;
				}
				double y = clear(minecraft, player, torso.x, Math.min(torso.y, remote.lowestY()) - 0.2, torso.z);
				player.setPos(torso.x, y, torso.z);
				player.setDeltaMovement(Vec3.ZERO);
				heldAt = player.position();
			}
		} else if (limp) {
			restoreCamera(minecraft);
			heldAt = null;
		}
		limp = nowLimp;
	}

	/** Where you were held last tick while limp, to see whether something else moved you. */
	private static Vec3 heldAt;
	/** For the self-test: how many times the server sent a limp player back (it made the view flicker). */
	static int snapBacks;
	/** The most a limp player is raised to get their hitbox out of the ground. */
	private static final double MOST_RAISED = 1.5;

	/**
	 * The lowest height from {@code y} up at which the player's hitbox is in no block. Held inside the ground (the head,
	 * lying lowest, put the feet under its surface), the server refused each move as into a block and sent the player
	 * back, and the view flickered between the two places every tick.
	 */
	private static double clear(Minecraft minecraft, LocalPlayer player, double x, double y, double z) {
		if (minecraft.level == null) {
			return y;
		}
		var size = player.getDimensions(player.getPose());
		for (double up = 0.0; up <= MOST_RAISED; up += 0.05) {
			if (minecraft.level.noCollision(player, size.makeBoundingBox(x, y + up, z))) {
				return y + up;
			}
		}
		return y;
	}

	private static void restoreCamera(Minecraft minecraft) {
		if (viewBeforeLimp != null) {
			minecraft.options.setCameraType(viewBeforeLimp);
			viewBeforeLimp = null;
		}
	}

	/** For the self-test: sends what a key press would. */
	static void press(byte[] message) {
		send(message);
	}

	private static void send(byte[] message) {
		if (sender != null) {
			try {
				sender.accept(message);
			} catch (RuntimeException e) {
				// Not connected to a server that knows the mod: nothing to tell it.
			}
		}
	}
}
