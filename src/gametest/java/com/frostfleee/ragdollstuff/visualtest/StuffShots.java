package com.frostfleee.ragdollstuff.visualtest;

import com.frostfleee.lib.client.RemoteRagdolls;
import com.frostfleee.lib.net.RagdollMessages;
import com.frostfleee.lib.server.ServerRagdoll;
import com.frostfleee.lib.server.ServerRagdolls;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.gametest.v1.screenshot.TestScreenshotOptions;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

/**
 * Pictures of handling bodies, as the player sees them: a body looked at (white outline, "LMB - Hold" and "RMB - Push"
 * under the crosshair) and a body someone else holds (red outline, "Already being held!"), each on a zombie and a cow.
 * Development only: ./gradlew runClientGameTest -PvisualTests saves them under the run folder's screenshots.
 */
public class StuffShots implements FabricClientGameTest {
	static final org.slf4j.Logger LOGGER = org.slf4j.LoggerFactory.getLogger("ragdollstuff-shots");

	@Override
	public void runTest(ClientGameTestContext context) {
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			context.waitTicks(60);
			server.runCommand("gamerule spawn_mobs false");
			server.runCommand("gamerule advance_time false");
			server.runCommand("time set noon");
			server.runCommand("gamemode creative @a");
			// Nothing in the way of the pictures: no loot on the ground, no chat.
			server.runCommand("gamerule mob_drops false");
			server.runCommand("gamerule doMobLoot false");
			BlockPos base = server.computeOnServer(s -> s.getPlayerList().getPlayers().getFirst().blockPosition());
			int x = base.getX(), y = base.getY(), z = base.getZ();

			int zombie = body(context, server, "villager", x, y, z + 2);
			int cow = body(context, server, "cow", x + 6, y, z + 2);
			context.waitTicks(60);
			// The chat line about the game mode fades after ten seconds.
			context.waitTicks(200);
			LOGGER.info("SHOTS zombie {} cow {}", zombie, cow);

			look(context, server, x - 0.5, y, z - 0.6, zombie);
			context.takeScreenshot(TestScreenshotOptions.of("free-villager"));
			look(context, server, x + 8.2, y, z + 0.3, cow);
			context.takeScreenshot(TestScreenshotOptions.of("free-cow"));

			// Someone else holds each body: this client is told so, as it would be by the server.
			context.runOnClient(client -> {
				RemoteRagdolls.receive(RagdollMessages.held(zombie, 99999));
				RemoteRagdolls.receive(RagdollMessages.held(cow, 99999));
			});
			look(context, server, x - 0.5, y, z - 0.6, zombie);
			context.takeScreenshot(TestScreenshotOptions.of("held-villager"));
			look(context, server, x + 8.2, y, z + 0.3, cow);
			context.takeScreenshot(TestScreenshotOptions.of("held-cow"));
		}
	}

	/** A mob killed where it stands, so its body lies there; its entity id. */
	private static int body(ClientGameTestContext context, TestServerContext server, String mob, int x, int y, int z) {
		server.runCommand(String.format("summon minecraft:%s %d %d %d {NoAI:1b,Rotation:[150f,0f]}", mob, x, y, z));
		context.waitTicks(5);
		int id = server.computeOnServer(s -> findId(s, mob, x, z));
		server.runCommand(String.format("kill @e[type=minecraft:%s,x=%d,y=%d,z=%d,distance=..2]", mob, x, y, z));
		return id;
	}

	private static int findId(net.minecraft.server.MinecraftServer s, String mob, int x, int z) {
		for (var entity : s.overworld().getAllEntities()) {
			if (net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).getPath().equals(mob)
					&& entity.distanceToSqr(x + 0.5, entity.getY(), z + 0.5) < 4.0) {
				return entity.getId();
			}
		}
		return -1;
	}

	/** Stands the player here, looking at the middle of the body, and lets a few frames pass. */
	private static void look(ClientGameTestContext context, TestServerContext server, double x, double y, double z, int entityId) {
		Vec3 torso = server.computeOnServer(s -> {
			for (ServerRagdoll ragdoll : ServerRagdolls.in(s.overworld())) {
				if (ragdoll.entityId == entityId) {
					return ragdoll.torso();
				}
			}
			return new Vec3(x, y, z + 2);
		});
		LOGGER.info("SHOTS looking from {} {} {} at body {} torso {}", x, y, z, entityId, torso);
		// The teleport's own "facing" aims from the feet; the view is from the eyes, so the turn is worked out here.
		double dx = torso.x - x, dy = torso.y - (y + 1.62), dz = torso.z - z;
		double yaw = Math.toDegrees(Math.atan2(-dx, dz)), pitch = -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
		server.runCommand(String.format(java.util.Locale.ROOT, "tp @p %.2f %.2f %.2f %.2f %.2f", x, (double) y, z, yaw, pitch));
		context.waitTicks(10);
		context.runOnClient(client -> LOGGER.info("SHOTS player at {} pitch {} yaw {}", client.player.position(), client.player.getXRot(), client.player.getYRot()));
	}
}
