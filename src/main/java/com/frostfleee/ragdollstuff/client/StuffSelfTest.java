package com.frostfleee.ragdollstuff.client;

import com.frostfleee.lib.client.Compat;
import com.frostfleee.lib.client.RagdollTracker;
import com.frostfleee.lib.client.RemoteRagdolls;
import com.frostfleee.lib.mixin.CreateWorldScreenAccessor;
import com.frostfleee.lib.net.RagdollMessages;
import com.frostfleee.lib.server.ServerRagdoll;
import com.frostfleee.lib.server.ServerRagdolls;
import com.frostfleee.ragdollstuff.RagdollStuff;
import com.frostfleee.ragdollstuff.StuffConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A check that Ragdoll Stuff works in a real world, on every loader and game version. It runs only when the game is
 * started with -Dragdollstuff.selftest=true: it creates a world, tries each feature, writes what happened to the log
 * (lines starting with "SELFTEST"), and closes the game. The single player world runs the server and the client in one
 * game, so both halves and the messages between them are tested.
 *
 * <p>It checks: a dead zombie becomes a server body that this client draws where the server says and that falls; a cow
 * hit by an explosion goes limp, is drawn limp, and gets back up with its AI; the ragdoll key makes the player go limp
 * (with the view behind them) and stand up again; a dead mob's drops ride its body and are let go where it lies; a body
 * can be picked up and carried; a mob switched off, and all mobs switched off, never go limp; and a corpse follows only
 * Ragdoll Deaths' settings (a mob Ragdoll Stuff switched off still gets one, a mob Ragdoll Deaths leaves out gets none,
 * the guide on a corpse follows Ragdoll Deaths' switch), with its parts meeting at their joints.
 */
public final class StuffSelfTest {
	public static final boolean ENABLED = Boolean.getBoolean("ragdollstuff.selftest");

	private static int ticks, createScreenTicks, start = -1;
	/** The server tick the world started on, the last step taken, and the step the test area was ready on (or -1). */
	private static int startServerTick = -1, done, ready = -1;
	private static boolean opened, created;
	private static final List<String> problems = new ArrayList<>();
	private static StuffConfig original;
	// what was seen
	// 1.2.2: the server's bodies react to a blast, a wind charge, a piston and a bubble column, and an elytra has a part of its own.
	private static boolean blastThrew, windThrew, pistonPushed, bubbleLifted, wingsOnServer;
	private static final java.util.Map<String, double[]> SCENE = new java.util.HashMap<>();
	private static final java.util.Map<Integer, double[]> PARTS = new java.util.HashMap<>();
	private static final java.util.Map<String, Double> FURTHEST = new java.util.HashMap<>();
	private static boolean deadBody, deadDrawn, deadFollows, deadFell, cowLimp, cowDrawnLimp, cowStood, cowAiBack, playerLimp, playerView,
			playerStood, dropsRode, dropsLanded, carried, switchedOff, allOff;
	/** Corpses follow only Ragdoll Deaths' settings (owner, 2026-12-01): one Ragdoll Stuff switched off, one Ragdoll Deaths left out. */
	private static boolean pigCorpse, deathsExcluded;
	private static int pigId = -1, excludedId = -1;
	/** The widest joint gap on the drawn corpse and on the limp cow, as "0.012 at body-head (following the server)". */
	private static String deadGap, cowGap;
	/** 8. With Ragdoll Deaths' Knees and Elbows on: a zombie's corpse has knees on the server, and its drawn parts meet. */
	private static int kneesId = -1, skeletonId = -1, mismatchId = -1;
	private static String kneesGap, mismatchGap;
	private static boolean kneesOnServer, kneesTogether, skeletonApart;
	/** A server whose Ragdoll Deaths has Knees and Elbows off, a player whose has it on: drawn as the server's, whole limbs, no gap. */
	private static boolean mismatchWhole, mismatchTogether;
	private static com.frostfleee.lib.core.RagdollConfig deathsBeforeKnees;
	/**
	 * Parts drawn further apart than this at a joint, once the corpse lies still, show as a gap (the waist gap seen with
	 * Ragdoll Deaths, 2026-12-01: 0.77 blocks, for good). While it falls and lands a joint stretches for a moment (up to
	 * about 0.07 seen), which is only logged, as the widest.
	 */
	private static final double MAX_JOINT_GAP = 0.08;
	/** The corpses whose joints are checked, kept once seen: a dead mob leaves the level a second after it dies, its body stays. */
	private static LivingEntity deadSeen, kneesSeen, mismatchSeen;
	/** Their widest joint gap once lying still, as "0.004 at body-head (following the server)". */
	private static String deadRest, kneesRest, mismatchRest;
	private static boolean playerClientLimp, playerClientUp;
	/** How far the limp player's drawn body reached from its torso at most, in blocks (-1 before it was drawn). */
	private static double playerSpan = -1.0;
	/** A person's body is about a block and a half long: no part of it lies further than this from its torso. */
	private static final double MAX_PLAYER_SPAN = 1.2;
	/** While the player is limp: how often their pose changed (a flicker of the camera's height), and the poses seen. */
	private static int poseFlips;
	private static net.minecraft.world.entity.Pose lastPose;
	private static final java.util.Set<String> posesSeen = new java.util.TreeSet<>();
	/** While limp: the camera's distance from the player's eyes last tick, the least and most, and how often it jumped. */
	private static double lastZoom = -1.0, leastZoom = Double.MAX_VALUE, mostZoom;
	private static int zoomJumps;
	/** A jump: the view moving in or out by more than this in one tick, as nothing the player does makes it. */
	private static final double ZOOM_JUMP = 1.0;
	private static int zombieId = -1, cowId = -1, dropZombieId = -1, carryZombieId = -1;
	private static double zombieStartY, carryStartX, carryStartZ;
	private static Vec3 carryTarget;

	private StuffSelfTest() {
	}

	public static void tick(Minecraft minecraft) {
		if (!ENABLED) {
			return;
		}
		ticks++;
		minecraft.options.pauseOnLostFocus = false;
		if (minecraft.level == null || minecraft.player == null) {
			if (!opened && (Compat.screen() instanceof TitleScreen || ticks > 600 && !(Compat.screen() instanceof CreateWorldScreen))) {
				opened = true;
				log("title screen reached; creating a world");
				Compat.openCreateWorld(minecraft);
			} else if (!created && Compat.screen() instanceof CreateWorldScreen screen && ++createScreenTicks > 20) {
				created = true;
				((CreateWorldScreenAccessor) screen).frostfleeelib$create();
			}
			if (ticks > 20 * 600) {
				log("FAILED: no world after 10 minutes");
				minecraft.stop();
			}
			return;
		}
		if (Compat.screen() instanceof net.minecraft.client.gui.screens.PauseScreen) {
			Compat.setScreen(null);
		}
		MinecraftServer server = minecraft.getSingleplayerServer();
		if (start < 0) {
			start = ticks;
			original = StuffConfig.get().copy();
			log("in world");
		}
		watch(minecraft);
		// The steps follow the server's own ticks, one step a client tick at most: on a busy machine the server can fall
		// behind the client, and a check must not run before the server has done what it checks.
		if (startServerTick < 0) {
			startServerTick = server.getTickCount();
		}
		int now = server.getTickCount() - startServerTick;
		if (done >= now) {
			return;
		}
		done++;
		if (ready < 0) {
			prepare(server, done);
			if (ready < 0 && done > 600) {
				problems.add("the test area was never ready");
				log("RESULT FAIL: problems " + problems);
				minecraft.stop();
			}
			return;
		}
		int t = done - ready + 38;
		if (t > 105 && t < 260 && t % 10 == 0 && cowId >= 0) {
			// Where the cow and its body are, while it is limp and after it stands.
			log(onServer(server, () -> {
				Entity cow = server.overworld().getEntity(cowId);
				ServerRagdoll body = body(server, cowId);
				return String.format(java.util.Locale.ROOT, "tick %d: cow %s, body %s", t, cow == null ? "gone" : cow.position().toString() + " alive " + cow.isAlive(),
						body == null ? "none" : body.torso() + " still " + body.stillTicks + " age " + body.age + " speed " + String.format(java.util.Locale.ROOT, "%.2f", body.speed())
								+ " near " + server.overworld().getEntities(cow, cow == null ? new net.minecraft.world.phys.AABB(0, 0, 0, 0, 0, 0) : cow.getBoundingBox().inflate(2.0),
										e -> e instanceof LivingEntity).stream().map(e -> e.getType().toShortString() + "@" + e.blockPosition().toShortString()).toList()
								+ " parts " + java.util.Arrays.stream(body.bodies).map(p -> String.format(java.util.Locale.ROOT, "(%.2f %.2f %.2f v %.2f %.2f %.2f w %.1f %.1f %.1f)",
										p.x, p.y, p.z, p.vx, p.vy, p.vz, p.wx, p.wy, p.wz)).toList() + " asleep " + body.asleep());
			}));
		}
		if (t > 280 && t <= 400 && t % 10 == 0) {
			// Where the limp player's body is and how fast its torso moves, until it stands.
			int me = minecraft.player.getId();
			log(onServer(server, () -> {
				ServerRagdoll body = body(server, me);
				if (body == null) {
					return "tick " + t + ": player body none";
				}
				var torso = body.bodies[0];
				StringBuilder parts = new StringBuilder();
				for (var p : body.bodies) {
					parts.append(String.format(java.util.Locale.ROOT, " %.2f", Math.sqrt((p.x - torso.x) * (p.x - torso.x) + (p.y - torso.y) * (p.y - torso.y) + (p.z - torso.z) * (p.z - torso.z))));
				}
				return String.format(java.util.Locale.ROOT, "tick %d: player body %s still %d age %d torso speed %.2f asleep %b, parts from the torso%s", t, body.torso(), body.stillTicks, body.age,
						Math.sqrt(torso.vx * torso.vx + torso.vy * torso.vy + torso.vz * torso.vz), body.asleep(), parts);
			}));
		}
		try {
			step(minecraft, server, t);
		} catch (RuntimeException e) {
			problems.add("step " + t + ": " + e);
			RagdollStuff.LOGGER.error("SELFTEST step {} failed", t, e);
		}
	}

	/** Whether the server's copy of this player is swinging its arm (a method on 26.3, a field before). */
	private static boolean swingingOnServer(MinecraftServer server, java.util.UUID id) {
		return onServer(server, () -> {
			var player = server.getPlayerList().getPlayer(id);
			if (player == null) {
				return false;
			}
			try {
				return (boolean) LivingEntity.class.getMethod("isSwinging").invoke(player);
			} catch (ReflectiveOperationException | RuntimeException e) {
				try {
					return LivingEntity.class.getField("swinging").getBoolean(player);
				} catch (ReflectiveOperationException | RuntimeException f) {
					return false;
				}
			}
		});
	}

	/** For the scene's bodies, the furthest each got from where it lay while the blast, the wind and the piston acted. */
	private static void trackScene(MinecraftServer server) {
		onServer(server, () -> {
			for (var entry : SCENE.entrySet()) {
				double[] was = entry.getValue();
				ServerRagdoll body = body(server, (int) was[0]);
				if (body == null || Double.isNaN(was[1])) {
					continue;
				}
				var torso = body.torso();
				double dx = torso.x - was[1], dy = torso.y - was[2], dz = torso.z - was[3];
				FURTHEST.merge(entry.getKey(), Math.sqrt(dx * dx + dy * dy + dz * dz), Math::max);
				double[] along = PARTS.get((int) was[0]);
				for (int k = 0; along != null && k < along.length && k < body.bodies.length; k++) {
					FURTHEST.merge(entry.getKey() + " part", body.bodies[k].z - along[k], Math::max);
				}
			}
			return null;
		});
	}

	/**
	 * 7. Body Interactions (1.0.0): with a reach of 12, a body the server runs is held from about 9.4 blocks (further
	 * than the old 8), the scroll wheel's new distance reaches the server, the guide shows four controls and hides with
	 * its setting, and the right mouse button while holding lets go, pushes the body on, and swings the arm on the server.
	 */
	/** Every 2 ticks while the body is carried: who holds it, by which part, where it is; logged when the carry fails. */
	private static final StringBuffer CARRY_TRACE = new StringBuffer();
	private static int reachId = -1;
	private static Vec3 reachAt;
	private static boolean reachAimed, reachHeld, reachScrolled, reachGuide, reachLetGo, reachSwung, reachPushed;
	private static double reachServerDistance = Double.NaN, reachRestX, reachRestZ;
	private static String reachReport = "not run";

	private static void step(Minecraft minecraft, MinecraftServer server, int t) {
		if (t > 750 && t <= 790) {
			trackScene(server);
		}
		if (t >= 598 && t < 650 && t % 2 == 0 && minecraft.player != null) {
			Vec3 clientAt = minecraft.player.position();
			// Not waited for: waiting would keep the server in step with this client and hide a server that runs behind.
			java.util.UUID me = minecraft.player.getUUID();
			server.execute(() -> CARRY_TRACE.append(((Supplier<String>) () -> {
				ServerRagdoll body = body(server, carryZombieId);
				var player = server.getPlayerList().getPlayer(me);
				if (body == null || player == null) {
					return " | t" + t + " body " + body + " player " + player;
				}
				var part = body.bodies[Math.max(0, Math.min(body.heldBody, body.bodies.length - 1))];
				Vec3 torso = body.torso();
				return String.format(java.util.Locale.ROOT, " | t%d server tick %d holder %s part %d at (%.2f %.2f %.2f) torso (%.2f %.2f %.2f) %.2f from the player at (%.2f %.2f %.2f) yaw %.0f pitch %.0f, client at (%.2f %.2f %.2f), hold %.2f, speed %.1f",
						t, server.getTickCount(), body.holder == null ? "none" : "player", body.heldBody, part.x, part.y, part.z, torso.x, torso.y, torso.z,
						Math.sqrt(player.distanceToSqr(torso)), player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot(),
						clientAt.x, clientAt.y, clientAt.z, body.holdDistance, body.speed());
			}).get()));
		}
		if (t >= 815 && t <= 850 && minecraft.player != null) {
			// Hovering about 9.4 blocks from the zombie's body, looking at the body itself: it tips over a block or two from
			// where its zombie died. The player is on its outer side, so the push sends it towards the platform's middle.
			RemoteRagdolls.Remote body = RemoteRagdolls.of(reachId);
			Vec3 torso = body == null ? null : body.torso();
			if (torso != null) {
				if (reachAt == null) {
					reachAt = new Vec3(torso.x, torso.y + 9.2 - minecraft.player.getEyeHeight(), torso.z + 2.0);
				}
				minecraft.player.setPos(reachAt.x, reachAt.y, reachAt.z);
				minecraft.player.setDeltaMovement(Vec3.ZERO);
				Vec3 to = torso.subtract(minecraft.player.getEyePosition());
				minecraft.player.setYRot((float) Math.toDegrees(Math.atan2(-to.x, to.z)));
				minecraft.player.setXRot((float) -Math.toDegrees(Math.atan2(to.y, Math.hypot(to.x, to.z))));
			}
			if (t >= 825 && t < 842) {
				minecraft.options.keyAttack.setDown(true);
			}
			if (t >= 838 && t <= 846 && !reachSwung) {
				reachSwung = swingingOnServer(server, minecraft.player.getUUID());
			}
		}
		switch (t) {
			// 1. A dead zombie, dropped from a little height so its body has to fall.
			case 40 -> run(server, "summon minecraft:zombie 0 204 4 {NoAI:1b," + uuidOf("rs_dead") + "}");
			case 45 -> {
				zombieId = id(server, "rs_dead");
				run(server, "kill " + uuidText("rs_dead"));
			}
			case 46 -> {
				ServerRagdoll body = onServer(server, () -> body(server, zombieId));
				deadBody = body != null && !body.living && seen("dead " + zombieId);
				zombieStartY = body == null ? Double.NaN : body.torso().y;
				log("zombie body on the server: " + deadBody + ", " + RemoteRagdolls.starts + " starts heard");
			}
			case 39 -> {
				// The player stands on the platform, facing the mobs (south), before anything happens.
				Vec3 at = minecraft.player.position();
				if (Math.abs(at.x - 0.5) > 1.0 || Math.abs(at.z - 0.5) > 1.0 || Math.abs(at.y - 201.0) > 0.5) {
					problems.add("the player is not on the test platform but at " + at);
				}
			}
			case 84 -> log("player at " + minecraft.player.position() + " looking " + minecraft.player.getYRot() + "/" + minecraft.player.getXRot()
					+ ", zombie on this client: " + (clientEntity(minecraft, zombieId) != null));
			case 85 -> log("zombie drawn as a body: " + deadDrawn + ", following the server: " + deadFollows + ", poses heard " + RemoteRagdolls.poses);
			case 90 -> {
				ServerRagdoll body = onServer(server, () -> body(server, zombieId));
				double y = body == null ? Double.NaN : body.torso().y;
				// It died standing at y 204, its torso about a block higher; lying on the platform (top at 201) its torso is
				// near 201.3. Measured against where it started, not against an earlier step, which may already be late.
				deadFell = body != null && y < 202.5;
				log(String.format(java.util.Locale.ROOT, "zombie body torso at y %.2f (died standing at 204)", y));
				deadRest = deadSeen == null ? null : RagdollTracker.INSTANCE.worstJointGap(deadSeen);
				log("zombie corpse lying, widest joint gap " + deadRest + " (widest while falling " + deadGap + ")");
			}
			// 2. A cow hit by an explosion goes limp, and gets back up.
			// A plain cow (10 health) and a blast of 5, more than the share of its health that knocks a mob limp: the attribute that
			// could give it more health is named differently before 1.21.2, where a bigger blast killed it outright.
			case 100 -> run(server, "summon minecraft:cow -3 201 4 {" + uuidOf("rs_cow") + "}");
			case 105 -> {
				cowId = id(server, "rs_cow");
				run(server, "damage " + uuidText("rs_cow") + " 5 minecraft:explosion");
			}
			// The damage runs on the server thread, which can be a tick or two behind this client: the server's record of the
			// cow going limp is kept, so it is read a little later rather than on the very next tick.
			case 115 -> {
				cowLimp = seen("limp " + cowId);
				log("cow limp on the server: " + cowLimp);
			}
			case 260 -> {
				Object[] back = onServer(server, () -> {
					Entity cow = server.overworld().getEntity(cowId);
					String what = cow == null ? "no cow" : "cow alive " + cow.isAlive() + ", no AI " + (cow instanceof Mob mob && mob.isNoAi()) + ", no gravity "
							+ cow.isNoGravity() + ", health " + (cow instanceof LivingEntity living ? living.getHealth() : -1);
					return new Object[] {body(server, cowId) == null, cow instanceof Mob mob && !mob.isNoAi() && !cow.isNoGravity() && !com.frostfleee.ragdollstuff.Limp.is(cow), what};
				});
				cowStood = (Boolean) back[0] && seen("up " + cowId);
				cowAiBack = (Boolean) back[1];
				log("cow now: " + back[2] + ", drawn limp while it was: " + cowDrawnLimp);
				LivingEntity cow = clientEntity(minecraft, cowId);
				log("cow stood up: " + cowStood + ", AI back: " + cowAiBack + ", still drawn as a body: " + (cow != null && RagdollTracker.INSTANCE.drawsBody(cow)));
				run(server, "kill " + uuidText("rs_cow"));
			}
			// 3. The ragdoll key: limp, then up again. On open ground: where the player stood, the zombie's and the cow's
			// bodies lay, and a limp body that falls onto another slides about on it for seconds before it is still.
			case 270 -> run(server, "tp @p 0 201 -6 0 0");
			// Looking a little up, as a player watching their own fall does: the view behind them then sits low, near the
			// ground, where a body that keeps moving the player under it would make it hit the ground and snap in and out.
			case 280 -> {
				minecraft.player.setXRot(-15.0F);
				StuffClient.press(RagdollMessages.toggle());
			}
			case 300 -> {
				playerLimp = seen("limp " + minecraft.player.getId()) && playerClientLimp;
				log("player limp: " + playerLimp + ", view behind: " + playerView);
			}
			case 350 -> StuffClient.press(RagdollMessages.toggle());
			case 400 -> {
				int me = minecraft.player.getId();
				playerStood = seen("up " + me) && onServer(server, () -> body(server, me) == null) && playerClientUp;
				log("player stood up: " + playerStood);
				run(server, "tp @p 0 201 0 0 0");
			}
			// 4. A dead mob's drops ride its body and land where it lies.
			case 410 -> run(server, "gamerule doMobLoot true", "summon minecraft:zombie 3 203 4 {NoAI:1b," + uuidOf("rs_drops") + ",HandItems:[{id:\"minecraft:iron_sword\",count:1}],HandDropChances:[2.0f],equipment:{mainhand:{id:\"minecraft:iron_sword\",count:1}},drop_chances:{mainhand:2.0f}}");
			case 415 -> {
				dropZombieId = id(server, "rs_drops");
				run(server, "kill " + uuidText("rs_drops"));
			}
			case 419 -> {
				double[] gap = onServer(server, () -> {
					ServerRagdoll body = body(server, dropZombieId);
					ItemEntity sword = sword(server);
					return body == null || sword == null ? null : new double[] {sword.position().distanceTo(body.torso()), 1};
				});
				dropsRode = gap != null && gap[0] < 0.6 && gap[1] == 1;
				log("sword riding the body: " + dropsRode + (gap == null ? " (no body or no sword)" : String.format(java.util.Locale.ROOT, " (%.2f from the torso)", gap[0])));
			}
			case 540 -> {
				double[] landed = onServer(server, () -> {
					ItemEntity sword = sword(server);
					ServerRagdoll body = body(server, dropZombieId);
					return sword == null ? null : new double[] {seen("released " + dropZombieId) ? 0 : 1, body == null ? 0.0 : sword.position().distanceTo(body.torso())};
				});
				dropsLanded = landed != null && landed[0] == 0 && landed[1] < 2.0;
				log("sword let go by the body: " + dropsLanded);
				run(server, "gamerule doMobLoot false", "kill @e[type=minecraft:item]");
			}
			// 5. Carrying a body.
			case 560 -> run(server, "summon minecraft:zombie 0 201 3 {NoAI:1b," + uuidOf("rs_carry") + "}");
			case 565 -> {
				carryZombieId = id(server, "rs_carry");
				run(server, "kill " + uuidText("rs_carry"));
			}
			case 600 -> {
				// Look down at the body and pick it up.
				ServerRagdoll body = onServer(server, () -> body(server, carryZombieId));
				if (body == null) {
					// Without Ragdoll Deaths a dead zombie has no body: there is nothing to carry.
					if (com.frostfleee.lib.client.ConfigStore.enabled()) {
						problems.add("no body to carry");
					}
					return;
				}
				Vec3 torso = body.torso();
				carryStartX = torso.x;
				carryStartZ = torso.z;
				Vec3 eye = minecraft.player.getEyePosition();
				int[] picked = RemoteRagdolls.pick(eye, torso.add(torso.subtract(eye).normalize().scale(0.5)), new double[1]);
				if (picked == null) {
					log("could not pick the body up: the ray from the eye missed it");
					return;
				}
				CARRY_TRACE.append(" | grabbing body " + picked[0] + " part " + picked[1] + " (the body to carry is " + carryZombieId + ") from " + eye + " through " + torso);
				StuffClient.press(RagdollMessages.grab(picked[0], picked[1], 2.0F));
			}
			case 610 -> run(server, "tp @p 0 201 -3 180 0");
			case 650 -> {
				Vec3 eye = minecraft.player.getEyePosition();
				carryTarget = eye.add(minecraft.player.getLookAngle().scale(2.0));
				ServerRagdoll body = onServer(server, () -> body(server, carryZombieId));
				double moved = body == null ? 0.0 : Math.hypot(body.torso().x - carryStartX, body.torso().z - carryStartZ);
				carried = body != null && body.holder != null && moved > 2.0;
				log(String.format(java.util.Locale.ROOT, "body carried: %b (moved %.2f blocks with the player)", carried, moved));
				if (!carried) {
					log("the carry, every 2 ticks: started at " + carryStartX + " " + carryStartZ + CARRY_TRACE);
				}
				StuffClient.press(RagdollMessages.drop());
			}
			// 6. The switches. Ragdoll Stuff's are for living ragdolls only: a pig it switched off is not knocked limp, and with
			// All Mobs off neither is a zombie. Corpses follow Ragdoll Deaths' settings alone: that pig, killed, still gets one,
			// and a zombie Ragdoll Deaths leaves out (Always Vanilla Death) gets none.
			case 670 -> {
				StuffConfig config = original.copy();
				config.disabledMobs.add("minecraft:pig");
				StuffConfig.save(config);
				if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					com.frostfleee.lib.core.RagdollConfig deaths = com.frostfleee.lib.client.ConfigStore.get().copy();
					deaths.excludedEntities.add("minecraft:zombie");
					com.frostfleee.lib.client.ConfigStore.save(deaths);
				}
				run(server, "summon minecraft:pig 3 201 -2 {NoAI:1b," + uuidOf("rs_pig") + "}",
						"summon minecraft:zombie -3 201 -2 {NoAI:1b," + uuidOf("rs_excluded") + "}");
			}
			case 675 -> {
				pigId = id(server, "rs_pig");
				excludedId = id(server, "rs_excluded");
				// A blast of 5 on a pig of 10 health would knock it limp, were it not switched off.
				run(server, "damage " + uuidText("rs_pig") + " 5 minecraft:explosion", "kill " + uuidText("rs_excluded"));
				CompletableFuture.runAsync(() -> { }, server).join();
			}
			case 680 -> {
				switchedOff = onServer(server, () -> body(server, pigId) == null) && !seen("limp " + pigId);
				boolean noCorpse = onServer(server, () -> body(server, excludedId) == null) && !seen("dead " + excludedId);
				deathsExcluded = noCorpse;
				log("pig switched off is not knocked limp: " + switchedOff + "; a zombie Ragdoll Deaths leaves out gets no corpse: " + noCorpse);
				run(server, "kill " + uuidText("rs_pig"));
				StuffConfig config = original.copy();
				config.allMobs = false;
				StuffConfig.save(config);
				run(server, "summon minecraft:zombie 3 201 -6 {NoAI:1b," + uuidOf("rs_off") + "}");
			}
			case 685 -> {
				zombieId = id(server, "rs_off");
				// A blast of 8 on a zombie of 20 health would knock it limp, were All Mobs not off.
				run(server, "damage " + uuidText("rs_off") + " 8 minecraft:explosion");
				boolean corpse = onServer(server, () -> {
					ServerRagdoll body = body(server, pigId);
					return body != null && !body.living;
				});
				boolean deaths = com.frostfleee.lib.client.ConfigStore.enabled();
				// Without Ragdoll Deaths there are no corpses at all.
				pigCorpse = deaths ? corpse : !corpse;
				if (!deaths) {
					deathsExcluded = true;
				}
				log("the pig Ragdoll Stuff switched off, killed: corpse " + corpse + " (Ragdoll Deaths installed: " + deaths + ")");
			}
			case 690 -> {
				allOff = onServer(server, () -> body(server, zombieId) == null) && !seen("limp " + zombieId);
				log("with All Mobs off a zombie is not knocked limp: " + allOff);
				// Taken away while Ragdoll Deaths still leaves zombies out, so it leaves no corpse behind on the stage.
				run(server, "kill " + uuidText("rs_off"));
				CompletableFuture.runAsync(() -> { }, server).join();
				StuffConfig.save(original);
				if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					com.frostfleee.lib.core.RagdollConfig deaths = com.frostfleee.lib.client.ConfigStore.get().copy();
					deaths.excludedEntities.remove("minecraft:zombie");
					com.frostfleee.lib.client.ConfigStore.save(deaths);
				}
			}
			case 700 -> {
				// 1.2.2: in front of the player (at 0 -3, facing north) a row for a blast, a wind charge and a piston; to the
				// sides, far from the blast, a zombie with an elytra and a glass-walled bubble column over soul sand.
				run(server, "gamerule mobGriefing false", "gamerule mob_griefing false",
						"fill 9 201 1 11 208 3 minecraft:glass", "setblock 10 200 2 minecraft:soul_sand", "fill 10 201 2 10 207 2 minecraft:water",
						"summon minecraft:zombie -8 201 -9 {NoAI:1b," + uuidOf("rs_blast") + "}",
						"summon minecraft:zombie 0 201 -9 {NoAI:1b," + uuidOf("rs_wind") + "}",
						"summon minecraft:zombie 8 201 -9 {NoAI:1b," + uuidOf("rs_piston") + "}",
						"summon minecraft:zombie -10 201 2 {NoAI:1b," + uuidOf("rs_wings") + "}",
						"item replace entity " + uuidText("rs_wings") + " armor.chest with minecraft:elytra",
						"summon minecraft:zombie 10 201 2 {NoAI:1b," + uuidOf("rs_bubble") + "}");
			}
			case 705 -> {
				for (String name : new String[] {"rs_blast", "rs_wind", "rs_piston", "rs_wings", "rs_bubble"}) {
					SCENE.put(name, new double[] {id(server, name), Double.NaN, Double.NaN, Double.NaN});
					run(server, "kill " + uuidText(name));
				}
			}
			case 750 -> {
				// Lying still by now: where each body is, then a creeper going off by the first, a wind charge falling on
				// the second, and the piston pushed into the third.
				onServer(server, () -> {
					for (double[] at : SCENE.values()) {
						ServerRagdoll body = body(server, (int) at[0]);
						if (body != null) {
							at[1] = body.torso().x;
							at[2] = body.torso().y;
							at[3] = body.torso().z;
							double[] along = new double[body.bodies.length];
							for (int k = 0; k < along.length; k++) {
								along[k] = body.bodies[k].z;
							}
							PARTS.put((int) at[0], along);
						}
					}
					return null;
				});
				// Aimed at where each body lies (it tipped over a block or two from where its zombie stood): a wind charge's
				// burst reaches only about two blocks.
				double[] blast = SCENE.get("rs_blast"), wind = SCENE.get("rs_wind");
				double blastX = Double.isNaN(blast[1]) ? -8.0 : blast[1], blastZ = Double.isNaN(blast[3]) ? -9.0 : blast[3];
				double windX = Double.isNaN(wind[1]) ? 0.0 : wind[1], windZ = Double.isNaN(wind[3]) ? -9.0 : wind[3];
				run(server, String.format(java.util.Locale.ROOT, "summon minecraft:creeper %.2f 201 %.2f {Fuse:0,ignited:1b}", blastX, blastZ + 1.5),
						String.format(java.util.Locale.ROOT, "summon minecraft:wind_charge %.2f 204 %.2f {Motion:[0.0d,-1.5d,0.0d]}", windX, windZ));
				// The piston just behind its body (at the block before its northernmost part, so no part is inside the piston),
				// facing it, powered from the block under it.
				double[] piston = SCENE.get("rs_piston");
				double[] first = onServer(server, () -> {
					ServerRagdoll body = body(server, (int) piston[0]);
					if (body == null) {
						return null;
					}
					var north = body.bodies[0];
					for (var b : body.bodies) {
						if (b.z < north.z) {
							north = b;
						}
					}
					return new double[] {north.x, north.z};
				});
				if (first != null) {
					int px = (int) Math.floor(first[0]), pz = (int) Math.floor(first[1] - 0.4) - 1;
					run(server, "setblock " + px + " 201 " + pz + " minecraft:piston[facing=south]", "setblock " + px + " 200 " + pz + " minecraft:redstone_block");
				}
			}
			case 790 -> {
				String report = onServer(server, () -> {
					StringBuilder out = new StringBuilder();
					for (var entry : SCENE.entrySet()) {
						double[] was = entry.getValue();
						ServerRagdoll body = body(server, (int) was[0]);
						if (body == null || Double.isNaN(was[1])) {
							out.append(entry.getKey()).append(": no body; ");
							continue;
						}
						var torso = body.torso();
						double dx = torso.x - was[1], dy = torso.y - was[2], dz = torso.z - was[3];
						double moved = Math.sqrt(dx * dx + dy * dy + dz * dz);
						switch (entry.getKey()) {
							// Thrown, lifted or pushed at some moment: a body lifted straight up lands back where it lay.
							case "rs_blast" -> blastThrew = FURTHEST.getOrDefault("rs_blast", 0.0) > 0.5;
							case "rs_wind" -> windThrew = FURTHEST.getOrDefault("rs_wind", 0.0) > 0.5;
							case "rs_piston" -> {
								// The part pushed the furthest along the push (south, +Z): the piston moves the parts it reaches.
								double most = FURTHEST.getOrDefault("rs_piston part", 0.0);
								pistonPushed = most > 0.3;
								out.append(String.format(java.util.Locale.ROOT, "piston: a part pushed %.2f; ", most));
							}
							case "rs_bubble" -> bubbleLifted = torso.y > 203.0;
							default -> {
								// The wings: the body's last part, under the key no model part has, resting on the stage.
								var wings = body.bodies[body.bodies.length - 1];
								wingsOnServer = com.frostfleee.lib.server.ServerRagdolls.WINGS_KEY.equals(body.keys[body.keys.length - 1])
										&& wings.y - wings.halfHeight() > 200.85;
							}
						}
						out.append(String.format(java.util.Locale.ROOT, "%s moved %.2f (%.2f %.2f %.2f) to y %.2f; ", entry.getKey(), moved, dx, dy, dz, torso.y));
					}
					return out.toString();
				});
				log("bodies on the server after the blast, the wind charge, the piston and the bubble column: " + report + " furthest " + FURTHEST);
			}
			// 7. Body Interactions.
			case 800 -> run(server, "summon minecraft:zombie -6 201 8 {NoAI:1b," + uuidOf("rs_reach") + "}");
			case 805 -> {
				reachId = id(server, "rs_reach");
				run(server, "kill " + uuidText("rs_reach"));
			}
			case 815 -> run(server, "attribute @p minecraft:entity_interaction_range base set 12", "attribute @p minecraft:player.entity_interaction_range base set 12");
			case 825 -> {
				log("the body to reach: " + reachId + " at " + (RemoteRagdolls.of(reachId) == null ? "none" : RemoteRagdolls.of(reachId).torso()) + ", eye "
						+ minecraft.player.getEyePosition() + ", look " + minecraft.player.getLookAngle() + ", reach " + minecraft.player.entityInteractionRange());
				reachAimed = reachId >= 0 && com.frostfleee.lib.client.BodyHandling.target() == reachId;
				((com.frostfleee.lib.mixin.MinecraftInputInvoker) minecraft).frostfleeelib$startAttack();
			}
			case 832 -> {
				int rows = com.frostfleee.lib.client.BodyHandling.guideRows();
				double[] held = onServer(server, () -> {
					ServerRagdoll body = body(server, reachId);
					return body == null || body.holder == null ? null : new double[] {body.holdDistance, body.torso().distanceTo(body.holder.getEyePosition())};
				});
				reachHeld = held != null && held[0] > 8.0;
				// On a corpse the guide follows Ragdoll Deaths' switch, not Ragdoll Stuff's: it stays with Ragdoll Stuff's off,
				// hides with Ragdoll Deaths' off, and shows again.
				StuffConfig off = original.copy();
				off.bodyInteractionsGuide = false;
				StuffConfig.save(off);
				int stuffOff = com.frostfleee.lib.client.BodyHandling.guideRows();
				StuffConfig.save(original);
				int hidden = -1;
				if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					com.frostfleee.lib.core.RagdollConfig deathsBefore = com.frostfleee.lib.client.ConfigStore.get().copy();
					com.frostfleee.lib.core.RagdollConfig deathsOff = deathsBefore.copy();
					deathsOff.bodyInteractionsGuide = false;
					com.frostfleee.lib.client.ConfigStore.save(deathsOff);
					hidden = com.frostfleee.lib.client.BodyHandling.guideRows();
					com.frostfleee.lib.client.ConfigStore.save(deathsBefore);
				}
				reachGuide = rows == 4 && stuffOff == 4 && hidden == 0;
				// Two notches of the wheel up: one block closer, on the server too.
				for (int i = 0; i < 2; i++) {
					((com.frostfleee.lib.mixin.MouseScrollInvoker) minecraft.mouseHandler).frostfleeelib$onScroll(0L, 0.0, 1.0);
				}
				reachReport = String.format(java.util.Locale.ROOT, "aimed %b, held on the server at %s (torso %s from the eyes), guide %d, %d with Ragdoll Stuff's off, %d with Ragdoll Deaths' off, wheel to %.2f",
						reachAimed, held == null ? "none" : String.format(java.util.Locale.ROOT, "%.2f", held[0]), held == null ? "-" : String.format(java.util.Locale.ROOT, "%.2f", held[1]),
						rows, stuffOff, hidden, com.frostfleee.lib.client.BodyHandling.holdDistance());
			}
			case 838 -> {
				double client = com.frostfleee.lib.client.BodyHandling.holdDistance();
				double[] now = onServer(server, () -> {
					ServerRagdoll body = body(server, reachId);
					return body == null ? null : new double[] {body.holder == null ? Double.NaN : body.holdDistance, body.torso().x, body.torso().z};
				});
				reachServerDistance = now == null ? Double.NaN : now[0];
				reachScrolled = now != null && client > 0.0 && Math.abs(now[0] - client) < 1e-3;
				if (now != null) {
					reachRestX = now[1];
					reachRestZ = now[2];
				}
				// The right mouse button while holding: let go and pushed.
				((com.frostfleee.lib.mixin.MinecraftInputInvoker) minecraft).frostfleeelib$startUseItem();
			}
			case 842 -> minecraft.options.keyAttack.setDown(false);
			case 850 -> {
				double[] after = onServer(server, () -> {
					ServerRagdoll body = body(server, reachId);
					return body == null ? null : new double[] {body.holder == null ? 1 : 0, Math.hypot(body.torso().x - reachRestX, body.torso().z - reachRestZ)};
				});
				reachLetGo = reachHeld && after != null && after[0] == 1 && !com.frostfleee.lib.client.BodyHandling.holds(reachId);
				reachPushed = after != null && after[1] > 0.3;
				run(server, "attribute @p minecraft:entity_interaction_range base set 3", "attribute @p minecraft:player.entity_interaction_range base set 3", "tp @p 0 201 0 0 0");
				log(String.format(java.util.Locale.ROOT, "body interactions: %s; server distance after the wheel %.2f (%b); pushed while held: let go %b, moved %.2f, arm swing seen by the server %b",
						reachReport, reachServerDistance, reachScrolled, reachLetGo, after == null ? Double.NaN : after[1], reachSwung));
			}
			// 8. Ragdoll Deaths' Knees and Elbows on: a zombie's corpse bends at the knees on the server, and this client draws
			// it with its legs meeting the torso. A skeleton killed with no blow falls whole and comes apart where it lands.
			case 852 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					deathsBeforeKnees = com.frostfleee.lib.client.ConfigStore.get().copy();
					com.frostfleee.lib.core.RagdollConfig knees = deathsBeforeKnees.copy();
					knees.kneesAndElbows = true;
					com.frostfleee.lib.client.ConfigStore.save(knees);
				}
				run(server, "summon minecraft:zombie -4 201 5 {NoAI:1b," + uuidOf("rs_knees") + "}",
						"summon minecraft:skeleton 5 201 5 {NoAI:1b," + uuidOf("rs_skeleton") + "}",
						"summon minecraft:zombie 0 201 8 {NoAI:1b," + uuidOf("rs_mismatch") + "}");
			}
			case 860 -> {
				// As on a dedicated server whose Ragdoll Deaths file has Knees and Elbows off, while this player's is on: the
				// server's corpse has whole limbs, and this client must draw it so (with knees it drew a gap at the waist).
				if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					com.frostfleee.lib.core.RagdollConfig serverSide = com.frostfleee.lib.client.ConfigStore.get().copy();
					serverSide.kneesAndElbows = false;
					com.frostfleee.lib.core.DeathSettings.follow(() -> serverSide);
					mismatchId = id(server, "rs_mismatch");
					run(server, "kill " + uuidText("rs_mismatch"));
					CompletableFuture.runAsync(() -> { }, server).join();
					com.frostfleee.lib.core.DeathSettings.follow(com.frostfleee.lib.client.ConfigStore::get);
				}
			}
			case 854 -> {
				kneesId = id(server, "rs_knees");
				skeletonId = id(server, "rs_skeleton");
				run(server, "kill " + uuidText("rs_knees"), "kill " + uuidText("rs_skeleton"));
			}
			case 900 -> {
				String[] seen = onServer(server, () -> {
					ServerRagdoll knees = body(server, kneesId), skeleton = body(server, skeletonId);
					String keys = knees == null ? "no corpse" : String.join(" ", knees.keys);
					String bones = skeleton == null ? "no corpse" : skeleton.special == null ? "nothing special" : skeleton.special.brokeBy + ", all apart " + skeleton.special.apart(skeleton);
					return new String[] {keys, bones, skeleton != null && skeleton.special != null && skeleton.special.apart(skeleton) ? "y" : "n"};
				});
				kneesOnServer = seen[0].contains("frostfleeelib_lower");
				String mismatchKeys = onServer(server, () -> {
					ServerRagdoll body = body(server, mismatchId);
					return body == null ? "no corpse" : String.join(" ", body.keys);
				});
				mismatchWhole = !mismatchKeys.equals("no corpse") && !mismatchKeys.contains("frostfleeelib_lower");
				mismatchRest = mismatchSeen == null ? null : RagdollTracker.INSTANCE.worstJointGap(mismatchSeen);
				mismatchTogether = mismatchRest != null && gapOf(mismatchRest) < MAX_JOINT_GAP;
				log("server's knees off, this player's on: the corpse's parts on the server: " + mismatchKeys + "; drawn lying, widest joint gap " + mismatchRest
						+ " (while falling " + mismatchGap + ")");
				kneesRest = kneesSeen == null ? null : RagdollTracker.INSTANCE.worstJointGap(kneesSeen);
				kneesTogether = kneesRest != null && gapOf(kneesRest) < MAX_JOINT_GAP;
				skeletonApart = "y".equals(seen[2]);
				log("knees and elbows on: the corpse's parts on the server: " + seen[0] + "; drawn lying, widest joint gap " + kneesRest + " (while falling " + kneesGap + ")"
						+ "; the skeleton's corpse: " + seen[1]);
				if (deathsBeforeKnees != null) {
					com.frostfleee.lib.client.ConfigStore.save(deathsBeforeKnees);
				}
			}
			case 905 -> {
				boolean environment = blastThrew && windThrew && pistonPushed && bubbleLifted && wingsOnServer;
				boolean interactions = reachAimed && reachHeld && reachGuide && reachScrolled && reachLetGo && reachPushed && reachSwung;
				// Ragdoll Deaths installed: the deaths become bodies, and everything done to them is checked. Without it (Ragdoll
				// Stuff alone, as a player may have it) a death must stay the game's own, and the living ragdolls still work.
				boolean deaths = com.frostfleee.lib.client.ConfigStore.enabled();
				boolean playerShape = playerSpan > 0.0 && playerSpan < MAX_PLAYER_SPAN;
				// The view stays put while you are limp: your pose (and so the camera's height) never changes under it.
				boolean viewSteady = poseFlips == 0 && zoomJumps == 0;
				// The corpse's parts meet at their joints as drawn (no gap at the waist).
				boolean deadTogether = deadRest != null && gapOf(deadRest) < MAX_JOINT_GAP;
				boolean knees = kneesOnServer && kneesTogether && skeletonApart && mismatchWhole && mismatchTogether;
				boolean deathChecks = deaths ? deadBody && deadDrawn && deadFollows && deadFell && deadTogether && knees && dropsRode && dropsLanded && carried && environment && interactions : !deadBody;
				boolean pass = problems.isEmpty() && deathChecks && cowLimp && cowDrawnLimp && cowStood && cowAiBack
						&& playerLimp && playerView && playerStood && playerShape && viewSteady && switchedOff && allOff && pigCorpse && deathsExcluded;
				if (!pass) {
					log("what the server did: " + new java.util.TreeSet<>(RagdollStuff.TEST_EVENTS));
				}
				log("RESULT " + (pass ? "PASS" : "FAIL") + ": " + (deaths ? "with Ragdoll Deaths" : "without Ragdoll Deaths") + ", problems " + problems + ", dead body " + deadBody + " drawn " + deadDrawn + " follows the server "
						+ deadFollows + " fell " + deadFell + " joints " + (deaths ? (deadTogether ? "together" : "APART") + " (lying " + deadRest + ", falling " + deadGap + ")" : "-") + " (limp cow widest " + cowGap + "), knees " + (deaths ? kneesOnServer + " on the server, drawn " + (kneesTogether ? "together" : "APART") + " (lying " + kneesRest + ", falling " + kneesGap + "), skeleton apart " + skeletonApart + ", server without knees: whole " + mismatchWhole + " drawn " + (mismatchTogether ? "together" : "APART") + " (lying " + mismatchRest + ", falling " + mismatchGap + ")" : "-") + ", cow limp " + cowLimp + " drawn limp " + cowDrawnLimp + " stood " + cowStood + " AI back " + cowAiBack
						+ ", player limp " + playerLimp + " view behind " + playerView + " stood " + playerStood
						+ String.format(java.util.Locale.ROOT, " %s (parts up to %.2f blocks from the torso)", playerShape ? "in one piece" : "NOT in one piece", playerSpan)
						+ (viewSteady ? ", view steady" : ", view NOT steady (pose changed " + poseFlips + " times: " + posesSeen + ", zoom jumped " + zoomJumps + " times")
						+ String.format(java.util.Locale.ROOT, " (camera %.2f to %.2f blocks away)", leastZoom, mostZoom) + (viewSteady ? "" : ")") + ", drops rode " + dropsRode + " landed " + dropsLanded
						+ ", carried " + carried + (deaths ? ", interactions " + interactions + " (from far " + reachAimed + "/" + reachHeld + ", guide " + reachGuide + ", wheel "
								+ reachScrolled + ", pushed while held " + reachLetGo + "/" + reachPushed + ", swing " + reachSwung + ")" : "") + ", mob switched off " + switchedOff + ", all mobs off " + allOff + ", corpses by Ragdoll Deaths' settings " + pigCorpse + "/" + deathsExcluded + ", blast " + blastThrew + " wind charge " + windThrew
						+ " piston " + pistonPushed + " bubble column " + bubbleLifted + " elytra wings " + wingsOnServer + ", messages heard " + RemoteRagdolls.starts
						+ " starts " + RemoteRagdolls.poses + " poses " + RemoteRagdolls.ends + " ends");
				minecraft.stop();
			}
			default -> {
			}
		}
	}

	/**
	 * Every client tick: what this client draws. The window is kept minimized and the server runs ahead of it, so a
	 * body only seen for a moment must be caught when it is there, not at one step.
	 */
	private static void watch(Minecraft minecraft) {
		if (minecraft.level == null || minecraft.player == null) {
			return;
		}
		if (zombieId >= 0 && !deadFollows) {
			LivingEntity zombie = clientEntity(minecraft, zombieId);
			if (zombie != null && RagdollTracker.INSTANCE.drawsBody(zombie)) {
				deadDrawn = true;
				deadFollows = RagdollTracker.INSTANCE.followsServer(zombie);
			}
		}
		if (zombieId >= 0 && deadFollows) {
			// The corpse drawn from the server's body: its parts must meet at their joints (no gap at the waist).
			LivingEntity zombie = clientEntity(minecraft, zombieId);
			deadGap = widestGap(zombie, deadGap);
			if (deadSeen == null && zombie != null) {
				deadSeen = zombie;
			}
		}
		if (cowId >= 0 && !cowDrawnLimp) {
			LivingEntity cow = clientEntity(minecraft, cowId);
			cowDrawnLimp = cow != null && RemoteRagdolls.isLimp(cowId) && RagdollTracker.INSTANCE.drawsBody(cow);
		}
		if (kneesId >= 0) {
			LivingEntity knees = clientEntity(minecraft, kneesId);
			kneesGap = widestGap(knees, kneesGap);
			if (kneesSeen == null && knees != null) {
				kneesSeen = knees;
			}
		}
		if (mismatchId >= 0) {
			LivingEntity mismatch = clientEntity(minecraft, mismatchId);
			mismatchGap = widestGap(mismatch, mismatchGap);
			if (mismatchSeen == null && mismatch != null) {
				mismatchSeen = mismatch;
			}
		}
		if (cowId >= 0 && RemoteRagdolls.isLimp(cowId)) {
			cowGap = widestGap(clientEntity(minecraft, cowId), cowGap);
		}
		int me = minecraft.player.getId();
		if (RemoteRagdolls.isLimp(me)) {
			playerClientLimp = true;
			playerSpan = Math.max(playerSpan, RagdollTracker.INSTANCE.bodySpan(minecraft.player));
			net.minecraft.world.entity.Pose pose = minecraft.player.getPose();
			if (lastPose != null && pose != lastPose) {
				poseFlips++;
			}
			lastPose = pose;
			posesSeen.add(pose.name());
			if (minecraft.options.getCameraType() == CameraType.THIRD_PERSON_BACK) {
				double zoom = Compat.cameraPosition().distanceTo(minecraft.player.getEyePosition());
				if (lastZoom >= 0.0 && Math.abs(zoom - lastZoom) > ZOOM_JUMP) {
					zoomJumps++;
				}
				lastZoom = zoom;
				leastZoom = Math.min(leastZoom, zoom);
				mostZoom = Math.max(mostZoom, zoom);
			}
			playerView |= minecraft.options.getCameraType() == CameraType.THIRD_PERSON_BACK;
		} else if (playerClientLimp && minecraft.options.getCameraType() != CameraType.THIRD_PERSON_BACK) {
			playerClientUp = true;
		}
	}

	/** The widest joint gap seen on this entity's drawn body so far (the worst of {@code was} and now), logged as it grows. */
	private static String widestGap(LivingEntity entity, String was) {
		String now = entity == null ? null : RagdollTracker.INSTANCE.worstJointGap(entity);
		if (now == null || was != null && gapOf(now) <= gapOf(was)) {
			return was;
		}
		if (gapOf(now) > 0.05) {
			log("joint gap on " + entity.getType().toShortString() + ": " + now);
		}
		return now;
	}

	private static double gapOf(String gap) {
		if (gap == null) {
			return 0.0;
		}
		try {
			return Double.parseDouble(gap.substring(0, gap.indexOf(' ')));
		} catch (RuntimeException e) {
			return 0.0;
		}
	}

	private static boolean seen(String event) {
		return RagdollStuff.TEST_EVENTS.contains(event);
	}

	/**
	 * The test area: the world spawns anywhere, so its chunks are loaded first, and the platform is built (again) until
	 * every part of it is there. Then the steps start.
	 */
	private static void prepare(MinecraftServer server, int step) {
		if (step == 20) {
			// The player waits flying where they are: teleported up before the platform is there, they would fall to the
			// ground, too far from the test to see it.
			run(server, "gamerule doMobSpawning false", "gamerule doDaylightCycle false", "time set noon", "gamemode creative @p",
					"forceload add -16 -16 16 16");
		} else if (step >= 30 && step % 10 == 0) {
			run(server, "fill -12 200 -12 12 200 12 minecraft:stone", "fill -12 201 -12 12 215 12 minecraft:air", "kill @e[type=!minecraft:player]");
			boolean whole = onServer(server, () -> {
				var level = server.overworld();
				for (int x = -12; x <= 12; x += 3) {
					for (int z = -12; z <= 12; z += 3) {
						if (!level.getBlockState(new net.minecraft.core.BlockPos(x, 200, z)).is(net.minecraft.world.level.block.Blocks.STONE)) {
							return false;
						}
					}
				}
				return true;
			});
			if (whole) {
				// Onto the platform only now that it is there; the steps start once the player has arrived.
				run(server, "tp @p 0 201 0 0 0");
				ready = step + 10;
				log("test area ready at step " + step);
			}
		}
	}

	private static ServerRagdoll body(MinecraftServer server, int entityId) {
		for (ServerLevel level : server.getAllLevels()) {
			for (ServerRagdoll ragdoll : ServerRagdolls.in(level)) {
				if (ragdoll.entityId == entityId && !ragdoll.ended) {
					return ragdoll;
				}
			}
		}
		return null;
	}

	private static ItemEntity sword(MinecraftServer server) {
		List<ItemEntity> items = server.overworld().getEntitiesOfClass(ItemEntity.class, new AABB(-20, 150, -20, 20, 230, 20),
				item -> item.getItem().getItem() == net.minecraft.world.item.Items.IRON_SWORD);
		return items.isEmpty() ? null : items.getFirst();
	}

	private static int id(MinecraftServer server, String name) {
		return onServer(server, () -> {
			Entity entity = server.overworld().getEntity(uuid(name));
			if (entity == null) {
				problems.add("no " + name + " entity");
				return -1;
			}
			return entity.getId();
		});
	}

	/** A fixed id for each test mob, so commands and checks can find it. */
	private static java.util.UUID uuid(String name) {
		return java.util.UUID.nameUUIDFromBytes(name.getBytes(java.nio.charset.StandardCharsets.UTF_8));
	}

	private static String uuidText(String name) {
		return uuid(name).toString();
	}

	/** The id as summon's NBT wants it: four ints. */
	private static String uuidOf(String name) {
		java.util.UUID id = uuid(name);
		long hi = id.getMostSignificantBits(), lo = id.getLeastSignificantBits();
		return "UUID:[I;" + (int) (hi >> 32) + "," + (int) hi + "," + (int) (lo >> 32) + "," + (int) lo + "]";
	}

	private static LivingEntity clientEntity(Minecraft minecraft, int id) {
		return minecraft.level.getEntity(id) instanceof LivingEntity living ? living : null;
	}

	/** Runs on the server's thread and waits for it: the server's bodies are only safe to look at there. */
	private static <T> T onServer(MinecraftServer server, Supplier<T> what) {
		return CompletableFuture.supplyAsync(what, server).join();
	}

	private static void run(MinecraftServer server, String... commands) {
		server.execute(() -> {
			for (String command : commands) {
				server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
			}
		});
	}

	private static void log(String message) {
		RagdollStuff.LOGGER.info("SELFTEST {}", message);
	}
}
