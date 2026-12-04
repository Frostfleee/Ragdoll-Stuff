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
		// Its guide follows this mod's own Body Interactions Guide setting.
		com.frostfleee.lib.client.BodyHandling.serverGuide = () -> com.frostfleee.ragdollstuff.StuffConfig.get().bodyInteractionsGuide;
	}

	/** The client joined a server (or a single player world): tell it this player has the mod. */
	public static void onJoin() {
		RemoteRagdolls.clear();
		limp = false;
		com.frostfleee.lib.client.BodyHandling.reset();
		send(RagdollMessages.hello());
	}

	public static void onLeave() {
		RemoteRagdolls.clear();
		restoreCamera(Minecraft.getInstance());
		limp = false;
		com.frostfleee.lib.client.BodyHandling.reset();
	}

	/** A message from the server. Runs on the client's main thread. */
	public static void onMessage(byte[] message) {
		RemoteRagdolls.receive(message);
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
				player.setPos(torso.x, Math.min(torso.y, remote.lowestY()) - 0.2, torso.z);
				player.setDeltaMovement(Vec3.ZERO);
			}
		} else if (limp) {
			restoreCamera(minecraft);
		}
		limp = nowLimp;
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
