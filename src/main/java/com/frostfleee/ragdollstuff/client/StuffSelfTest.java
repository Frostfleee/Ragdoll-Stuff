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
import com.frostfleee.ragdollstuff.PlayerCorpses;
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
	/** Ticks a step waited for an answer from the server (the steps after it move on by as many). */
	private static int waited;
	/** The most a step waits for the server's answer: the server thread can be some ticks behind this client. */
	private static final int MOST_WAITED = 40;
	/** The fewest pixels of the loot screen's model box a drawn model covers (it covers some thousands). */
	private static final int MODEL_PIXELS = 300;
	/** The server tick the world started on, the last step taken, and the step the test area was ready on (or -1). */
	private static int startServerTick = -1, done, ready = -1;
	/** The last step the server has done and this client has heard back from. */
	private static volatile int answered;
	/** For each corpse, the step it was first there at less its age then. Used on the server only. */
	private static final java.util.Map<ServerRagdoll, Integer> BORN = new java.util.WeakHashMap<>();
	private static boolean opened, created, confirmed;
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
	/** Corpses follow only Ragdoll Deaths' settings: one Ragdoll Stuff switched off, one Ragdoll Deaths left out. */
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
	/** Ragdoll Deaths' settings before Body Interactions made the body to reach last long enough (see step 800). */
	private static com.frostfleee.lib.core.RagdollConfig deathsBeforeReach;
	/** 9. With Ragdoll Deaths' Dismemberment on: the server's corpse loses its head, arms and legs, and this client hears which. */
	private static int cutId = -1;
	private static boolean cutOnServer, cutHeard;
	private static String cutReport = "not checked";
	/** Lootable Player Corpses: the corpse's body id, its slots on the server, items left on the ground, and each check. */
	private static int lootId = -1, lootDropped = -1;
	private static String lootSlots = "not checked", lootReport = "not checked";
	/** The player's corpse kept burning past their fire time and water put it out; what was seen; where the water went. */
	private static boolean corpseBurned;
	private static String corpseFireReport = "not checked";
	private static net.minecraft.core.BlockPos corpseFireAt;
	private static boolean deadSeesCorpse;
	/** While-dead samples (of 5) in which the player was dead on this client, and in how many the corpse was not seen. */
	private static int deadSamples, deadMisses;
	/** The entity this client's player is drawn as (-1 for none), and how many frames had been drawn when it came. */
	private static int ownBody = -1, ownBodyFrame;
	/** Pixels of the loot screen's model box that are not black (the model drawn in it); -1 until read. */
	private static volatile int lootModelPixels = -1;
	/** Of the loot screen's empty chest slot, the share of its pixels (percent) unlike its plainest color: its outline; -1 until read. */
	private static volatile int lootOutline = -1;
	/** The least share (percent) of an empty armor slot that its outline covers (the chestplate's icon covers 38 of 256 pixels, 15%). */
	private static final int OUTLINE_PERCENT = 8;
	private static volatile String lootKind = "not checked";
	private static boolean lootStandIn, lootScreen, lootTook, lootKeys, lootOk, lootLayers, lootPutBack, lootKilled;
	// 1.0.1: a corpse goes and comes back with its owner, is saved with the world, Carry Others' Corpses, Fishable Corpses.
	private static boolean awayOk, savedOk, carryOk, fishCaught, fishOk;
	private static int nailId = -1;
	private static boolean arrowRulesTold;
	/** How far a player walking into the nailed corpse pushed what hangs from it, and where its parts were before. */
	private static double[] hung;
	/** How far the player carried along what hangs from the nail, starting from a corpse hanging still: the part that went furthest. */
	private static double hungPushed, hungGap, hungFeet;
	private static int hungWaited, hungTick, hungLifetime;
	/** The server's tick the rod was cast at, then the one it was reeled in at. */
	private static int fishTick;
	/** Where the server had the player at each step of that walk, for the log. */
	private static String hungWay = "";
	private static Vec3 hungFrom;
	private static String nailReport = "not checked";
	private static String awayReport = "not checked", savedReport = "not checked", carryReport = "not checked", fishReport = "not checked";
	private static int awayTicks, fishId = -1;
	/** Ticks the step now waiting has waited, for its own limit (waited counts every step's). */
	private static int stepWaits;
	/** Ticks in a row the server has had the player beside their corpse, and how many before they loot it. */
	private static int besideTicks;
	private static final int BESIDE_TICKS = 5;
	/** The server tick a click the next check waits on was sent at (-1: none). */
	private static int sentAt = -1;
	/**
	 * Server ticks a click needs before its answer is checked: a server short of time runs a player's packet up to 4 ticks
	 * after it came (MinecraftServer.shouldRun), and one more for its tick to end.
	 */
	private static final int SERVER_ANSWER_TICKS = 5;

	/**
	 * Whether this step must wait for the server to have handled the last click sent (it then comes again next tick). The
	 * steps follow the server's ticks, but a client catching up runs several steps between two server ticks.
	 */
	private static boolean waitForServer(MinecraftServer server) {
		if (sentAt >= 0 && server.getTickCount() < sentAt + SERVER_ANSWER_TICKS && stepWaits < MOST_WAITED) {
			waited++;
			stepWaits++;
			return true;
		}
		stepWaits = 0;
		sentAt = -1;
		return false;
	}

	/** The server's last shift-click before the test sent one (null: none sent), to wait for the server to handle it. */
	private static String clickSent;
	private static double fishBefore;
	private static StuffConfig carryBefore;
	private static net.minecraft.world.entity.projectile.FishingHook fishHook;
	/** How much nearer a reeled-in corpse must come (a mob a hook pulls comes most of the way). */
	private static final double FISH_PULLED = 1.0;
	/** What the corpse holds after the apples went back in: its helmet, the stick, the 7 apples and the shield. */
	private static final String CORPSE_HOLDS = "holds 4 stacks, 7 apples";

	/** This player's corpse with items (on the server thread), or null. */
	private static PlayerCorpses.Corpse mine(java.util.UUID me) {
		for (PlayerCorpses.Corpse corpse : PlayerCorpses.all()) {
			if (corpse.owner.equals(me) && !corpse.ended()) {
				return corpse;
			}
		}
		return null;
	}

	/** What a corpse holds, for the checks: "holds N stacks, A apples", or "none". */
	/** The item's id, such as minecraft:stick: before 1.21 an item's own text leaves the minecraft: out. */
	private static String itemId(net.minecraft.world.item.ItemStack stack) {
		return String.valueOf(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(stack.getItem()));
	}

	/** Whether the corpse's last part is still on its own, some blocks from the torso, as it was put. */
	private static String inTwoPieces(MinecraftServer server, PlayerCorpses.Corpse corpse) {
		ServerRagdoll body = corpse == null ? null : body(server, corpse.bodyId());
		if (body == null) {
			return "no body";
		}
		int[] pieces = body.pieces();
		var b = body.bodies[pieces.length - 1];
		double far = body.torso().distanceTo(new Vec3(b.x, b.y, b.z));
		boolean two = java.util.Arrays.stream(pieces).distinct().count() == 2 && pieces[pieces.length - 1] == pieces.length - 1 && far > 2.0;
		return (two ? "in two pieces" : "NOT in two pieces " + java.util.Arrays.toString(pieces)) + String.format(java.util.Locale.ROOT, ", %.1f blocks apart", far);
	}

	private static String describeCorpse(PlayerCorpses.Corpse corpse) {
		if (corpse == null) {
			return "none";
		}
		int stacks = 0, apples = 0;
		for (int i = 0; i < PlayerCorpses.SLOTS; i++) {
			var stack = corpse.items.getItem(i);
			if (!stack.isEmpty()) {
				stacks++;
			}
			if (stack.is(net.minecraft.world.item.Items.APPLE)) {
				apples += stack.getCount();
			}
		}
		return "holds " + stacks + " stacks, " + apples + " apples";
	}
	private static String lootPutBackReport = "not checked", lootWorn = "not checked", lootUuid = "", lootTakenReport = "not checked";
	/** The ragdoll key: blood blows before and after going limp unhurt, previews drawn standing, and each check. */
	private static int limpBlowsStart, blowsAfterKey, previewsBefore;
	private static boolean limpBlood, limpPreview;
	private static com.frostfleee.lib.core.RagdollConfig limpBloodBefore;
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

	private static boolean settingsChecked;
	private static com.frostfleee.lib.client.RagdollSettings settings;
	private static boolean titleReached;
	/** RAGDOLL_SETTINGS_PICTURE=n,n.p: a screenshot of these sections of the settings screen (at page p), after its check. */
	private static final String[] PICTURES = System.getenv("RAGDOLL_SETTINGS_PICTURE") == null ? new String[0] : System.getenv("RAGDOLL_SETTINGS_PICTURE").split(",");

	private StuffSelfTest() {
	}

	/** The settings screen, with this mod's sections and Ragdoll Deaths' when it is installed; closed without saving. It pauses the game, so it comes before the steps. */
	private static void checkSettings(int tick) {
		if (tick == 40) {
			settings = new com.frostfleee.lib.client.RagdollSettings(null);
			Compat.setScreen(settings);
		} else if (tick == 60) {
			String wrong = Compat.screen() == settings ? settings.wrong(RagdollStuff.deathBodiesAvailable() ? 13 : 3) : " it did not stay open";
			log("settings screen answers clicks and keys: " + (wrong.isEmpty() ? "yes" : "NO," + wrong));
			if (!wrong.isEmpty()) {
				problems.add("settings screen:" + wrong);
			}
			Compat.setScreen(null);
			settingsChecked = PICTURES.length == 0;
		} else if (tick >= 80) {
			int picture = (tick - 80) / 20;
			if (tick % 20 == 0) {
				if (picture == PICTURES.length) {
					com.frostfleee.lib.client.RagdollSettings.openAt(1, -1);
					Compat.setScreen(null);
					settingsChecked = true;
				} else {
					String[] place = PICTURES[picture].trim().split("\\.");
					com.frostfleee.lib.client.RagdollSettings.openAt(Integer.parseInt(place[0]), place.length > 1 ? Integer.parseInt(place[1]) : 0);
					Compat.setScreen(new com.frostfleee.lib.client.RagdollSettings(null));
				}
			} else if (tick % 20 == 15) {
				com.frostfleee.lib.client.RagdollSettings.picture();
				log("settings screen picture taken of section " + PICTURES[picture]);
			}
		}
	}

	public static void tick(Minecraft minecraft) {
		if (!ENABLED) {
			return;
		}
		ticks++;
		// The frame this client's player got the body they are drawn as.
		int drawnAs = minecraft.player == null ? -1 : RemoteRagdolls.drawnAs(minecraft.player.getId());
		if (drawnAs != ownBody && (drawnAs < 0 || minecraft.level.getEntity(drawnAs) != null)) {
			ownBody = drawnAs;
			ownBodyFrame = com.frostfleee.lib.client.BodyHud.frames;
		}
		minecraft.options.pauseOnLostFocus = false;
		if (minecraft.level == null || minecraft.player == null) {
			if (!opened && (titleReached || Compat.screen() instanceof TitleScreen || ticks > 600 && !(Compat.screen() instanceof CreateWorldScreen))) {
				titleReached = true;
				if (!com.frostfleee.lib.client.RagdollSettings.checkedAtTitle()) {
					return;
				}
				log("settings screen without a world: " + (com.frostfleee.lib.client.RagdollSettings.wrongAtTitle.isEmpty() ? "fine" : "WRONG," + com.frostfleee.lib.client.RagdollSettings.wrongAtTitle));
				if (!com.frostfleee.lib.client.RagdollSettings.wrongAtTitle.isEmpty()) {
					problems.add("settings screen without a world:" + com.frostfleee.lib.client.RagdollSettings.wrongAtTitle);
				}
				opened = true;
				log("title screen reached; creating a world");
				Compat.openCreateWorld(minecraft);
			} else if (!created && Compat.screen() instanceof CreateWorldScreen screen && ++createScreenTicks > 20) {
				created = true;
				((CreateWorldScreenAccessor) screen).frostfleeelib$create();
			} else if (created && !confirmed && Compat.screen() instanceof net.minecraft.client.gui.screens.ConfirmScreen screen) {
				// The game's question about experimental settings, which NeoForge's own data brings up on 1.20.5
				confirmed = true;
				log("the game asks before creating the world: " + screen.getTitle().getString());
				proceed(screen);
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
		if (!settingsChecked) {
			checkSettings(ticks - start);
			return;
		}
		watch(minecraft);
		// The steps follow the server's own ticks, one step a client tick at most: on a busy machine the server can fall
		// behind the client, and a check must not run before the server has done what it checks. Each waits until the server
		// has done the step before and this client has handled what it was sent: after a stall the game runs up to ten client
		// ticks in one frame, and hears nothing between them.
		if (startServerTick < 0) {
			startServerTick = server.getTickCount();
		}
		int now = server.getTickCount() - startServerTick;
		// Steps missed in a stall are not made up for beyond two, so that the ones after it keep their spacing.
		if (now > done + 2) {
			startServerTick = server.getTickCount() - done - 2;
			now = done + 2;
		}
		if (done >= now || answered < done) {
			return;
		}
		done++;
		int asked = done;
		server.execute(() -> {
			ageBySteps(server, asked);
			minecraft.execute(() -> answered = asked);
		});
		if (ready < 0) {
			prepare(server, done);
			if (ready < 0 && done > 600) {
				problems.add("the test area was never ready");
				log("RESULT FAIL: problems " + problems);
				minecraft.stop();
			}
			return;
		}
		int t = done - ready + 38 - waited;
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

	/**
	 * Looks for the swing of the push on each of the server's own ticks, up to step 846. A swing lasts six of them: a client
	 * that stood still for half a second found it over when it looked itself (Ragdoll Deaths gate of 2026-12-17).
	 */
	private static void watchSwing(MinecraftServer server, java.util.UUID id) {
		swingWatched = true;
		server.addTickable(() -> {
			if (swingWatched && !reachSwung) {
				reachSwung = swinging(server.getPlayerList().getPlayer(id));
			}
		});
	}

	/** Whether the server's copy of a player is swinging its arm (a method on 26.3, a field before, under Forge's own name on Forge up to 1.20.4). */
	private static boolean swinging(LivingEntity player) {
		if (player == null) {
			return false;
		}
		try {
			return (boolean) LivingEntity.class.getMethod("isSwinging").invoke(player);
		} catch (ReflectiveOperationException | RuntimeException e) {
			for (String name : new String[] {"swinging", "f_20911_"}) {
				try {
					return LivingEntity.class.getField(name).getBoolean(player);
				} catch (ReflectiveOperationException | RuntimeException f) {
					// The other name.
				}
			}
			return false;
		}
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
	private static boolean reachAimed, reachHeld, reachScrolled, reachGuide, reachLetGo, reachPushed;
	private static volatile boolean reachSwung, swingWatched;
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
				var grip = body.anyGrip();
				int gripped = grip == null ? -1 : grip.body;
				var part = body.bodies[Math.max(0, gripped)];
				Vec3 torso = body.torso();
				return String.format(java.util.Locale.ROOT, " | t%d server tick %d holder %s part %d at (%.2f %.2f %.2f) torso (%.2f %.2f %.2f) %.2f from the player at (%.2f %.2f %.2f) yaw %.0f pitch %.0f, client at (%.2f %.2f %.2f), hold %.2f, speed %.1f",
						t, server.getTickCount(), grip == null ? "none" : "player", gripped, part.x, part.y, part.z, torso.x, torso.y, torso.z,
						Math.sqrt(player.distanceToSqr(torso)), player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot(),
						clientAt.x, clientAt.y, clientAt.z, grip == null ? -1.0 : grip.distance, body.speed());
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
			if (t > 846) {
				swingWatched = false;
			}
		}
		switch (t) {
			// Ragdoll Deaths' settings as they come: a run stopped halfway leaves the ones it was trying in the file.
			case 38 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					com.frostfleee.lib.client.ConfigStore.save(new com.frostfleee.lib.core.RagdollConfig());
				}
			}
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
			case 270 -> {
				// Survival, to be hurt while limp below; Blood on (Ragdoll Deaths), to see that the key alone draws none.
				run(server, "tp @p 0 201 -6 0 0", "gamemode survival @p", "effect give @p minecraft:resistance 30 0 true");
				if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					limpBloodBefore = com.frostfleee.lib.client.ConfigStore.get().copy();
					com.frostfleee.lib.core.RagdollConfig blood = limpBloodBefore.copy();
					blood.blood = true;
					com.frostfleee.lib.client.ConfigStore.save(blood);
				}
			}
			// Looking a little up, as a player watching their own fall does: the view behind them then sits low, near the
			// ground, where a body that keeps moving the player under it would make it hit the ground and snap in and out.
			case 280 -> {
				limpBlowsStart = com.frostfleee.lib.client.RagdollTracker.bloodBlows();
				minecraft.player.setXRot(-15.0F);
				StuffClient.press(RagdollMessages.toggle());
				// Survival for the inventory at step 300: in creative the game swaps it for the creative inventory, whose
				// preview shows only on one of its tabs (whether it was drawn then hung on the tab last open).
				run(server, "gamemode survival @p");
			}
			case 300 -> {
				playerLimp = seen("limp " + minecraft.player.getId()) && playerClientLimp;
				log("player limp: " + playerLimp + ", view behind: " + playerView);
				// The ragdoll key alone (no hurt): no blood. Then the inventory, while limp: its preview is drawn standing.
				blowsAfterKey = com.frostfleee.lib.client.RagdollTracker.bloodBlows();
				previewsBefore = com.frostfleee.lib.client.RagdollTracker.previewsStanding;
				com.frostfleee.lib.client.Compat.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(minecraft.player));
			}
			case 306 -> {
				limpPreview = com.frostfleee.lib.client.RagdollTracker.previewsStanding > previewsBefore;
				log("inventory preview: screen " + (com.frostfleee.lib.client.Compat.screen() == null ? "none" : com.frostfleee.lib.client.Compat.screen().getClass().getSimpleName()) + ", creative " + minecraft.player.isCreative()
						+ ", previews drawn standing " + (com.frostfleee.lib.client.RagdollTracker.previewsStanding - previewsBefore) + ", fps " + minecraft.getFps());
				com.frostfleee.lib.client.Compat.setScreen(null);
				// Hurt while limp: now it bleeds.
				run(server, "damage @p 2 minecraft:generic");
			}
			case 320 -> {
				int blows = com.frostfleee.lib.client.RagdollTracker.bloodBlows();
				limpBlood = !com.frostfleee.lib.client.ConfigStore.enabled() || blowsAfterKey == limpBlowsStart && blows > blowsAfterKey;
				log("ragdoll key: blood from the key alone " + (blowsAfterKey - limpBlowsStart) + ", from a hit while limp " + (blows - blowsAfterKey)
						+ "; inventory preview drawn standing " + limpPreview + "; sent back by the server while limp " + StuffClient.snapBacks + " times");
			}
			case 350 -> StuffClient.press(RagdollMessages.toggle());
			case 400 -> {
				int me = minecraft.player.getId();
				playerStood = seen("up " + me) && onServer(server, () -> body(server, me) == null) && playerClientUp;
				log("player stood up: " + playerStood);
				run(server, "tp @p 0 201 0 0 0", "gamemode creative @p", "effect clear @p");
				if (limpBloodBefore != null) {
					com.frostfleee.lib.client.ConfigStore.save(limpBloodBefore);
				}
			}
			// 4. A dead mob's drops ride its body and land where it lies.
			case 410 -> run(server, "gamerule doMobLoot true", "summon minecraft:zombie 3 203 4 {NoAI:1b," + uuidOf("rs_drops") + ",HandItems:[{id:\"minecraft:iron_sword\",count:1,Count:1b}],HandDropChances:[2.0f],equipment:{mainhand:{id:\"minecraft:iron_sword\",count:1}},drop_chances:{mainhand:2.0f}}");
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
					log("could not pick the body up: the ray from the eye " + eye + " through the server's torso " + torso + " missed it; this client: " + RemoteRagdolls.describe(carryZombieId));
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
				carried = body != null && body.anyGrip() != null && moved > 2.0;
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
							case "rs_wind" -> windThrew = FURTHEST.getOrDefault("rs_wind", 0.0) > 0.5 || !com.frostfleee.lib.client.SelfTest.inGame("minecraft:wind_charge");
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
			case 800 -> {
				// The body to reach is used until step 850, and a corpse lasts Ragdoll Deaths' Body Lifetime (5 seconds by
				// default) in the server's ticks. The steps go one a client tick at most, so when the game stalls the server
				// runs on without them: once (2026-12-11, Fabric 1.21.5) a 5 second stall used the corpse's whole lifetime
				// and it went away in the middle of being held. It lasts as long as it can until step 850.
				if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					deathsBeforeReach = com.frostfleee.lib.client.ConfigStore.get().copy();
					com.frostfleee.lib.core.RagdollConfig longer = deathsBeforeReach.copy();
					longer.bodyLifetimeTicks = com.frostfleee.lib.core.RagdollConfig.MAX_BODY_LIFETIME_TICKS;
					com.frostfleee.lib.client.ConfigStore.save(longer);
				}
				run(server, "summon minecraft:zombie -6 201 8 {NoAI:1b," + uuidOf("rs_reach") + "}");
			}
			case 805 -> {
				reachId = id(server, "rs_reach");
				run(server, "kill " + uuidText("rs_reach"));
			}
			case 815 -> {
				com.frostfleee.lib.world.TestReach.blocks = 12.0;
				run(server, "attribute @p minecraft:entity_interaction_range base set 12", "attribute @p minecraft:player.entity_interaction_range base set 12");
			}
			case 825 -> {
				log("the body to reach: " + reachId + " at " + (RemoteRagdolls.of(reachId) == null ? "none" : RemoteRagdolls.of(reachId).torso()) + ", eye "
						+ minecraft.player.getEyePosition() + ", look " + minecraft.player.getLookAngle() + ", reach " + com.frostfleee.lib.world.WorldCompat.reach(minecraft.player));
				reachAimed = reachId >= 0 && com.frostfleee.lib.client.BodyHandling.target() == reachId;
				((com.frostfleee.lib.mixin.MinecraftInputInvoker) minecraft).frostfleeelib$startAttack();
				sentAt = server.getTickCount();
			}
			case 832 -> {
				if (waitForServer(server)) {
					return;
				}
				int rows = com.frostfleee.lib.client.BodyHandling.guideRows();
				double[] held = onServer(server, () -> {
					ServerRagdoll body = body(server, reachId);
					var grip = body == null ? null : body.anyGrip();
					return grip == null ? null : new double[] {grip.distance, body.torso().distanceTo(grip.player.getEyePosition())};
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
				sentAt = server.getTickCount();
				reachReport = String.format(java.util.Locale.ROOT, "aimed %b, held on the server at %s (torso %s from the eyes), guide %d, %d with Ragdoll Stuff's off, %d with Ragdoll Deaths' off, wheel to %.2f",
						reachAimed, held == null ? "none" : String.format(java.util.Locale.ROOT, "%.2f", held[0]), held == null ? "-" : String.format(java.util.Locale.ROOT, "%.2f", held[1]),
						rows, stuffOff, hidden, com.frostfleee.lib.client.BodyHandling.holdDistance());
			}
			case 838 -> {
				if (waitForServer(server)) {
					return;
				}
				double client = com.frostfleee.lib.client.BodyHandling.holdDistance();
				double[] now = onServer(server, () -> {
					ServerRagdoll body = body(server, reachId);
					return body == null ? null : new double[] {body.anyGrip() == null ? Double.NaN : body.anyGrip().distance, body.torso().x, body.torso().z};
				});
				reachServerDistance = now == null ? Double.NaN : now[0];
				reachScrolled = now != null && client > 0.0 && Math.abs(now[0] - client) < 1e-3;
				if (now != null) {
					reachRestX = now[1];
					reachRestZ = now[2];
				}
				watchSwing(server, minecraft.player.getUUID());
				// The right mouse button while holding: let go and pushed.
				((com.frostfleee.lib.mixin.MinecraftInputInvoker) minecraft).frostfleeelib$startUseItem();
			}
			case 842 -> {
				minecraft.options.keyAttack.setDown(false);
				sentAt = server.getTickCount();
			}
			case 850 -> {
				if (waitForServer(server)) {
					return;
				}
				double[] after = onServer(server, () -> {
					ServerRagdoll body = body(server, reachId);
					return body == null ? null : new double[] {body.anyGrip() == null ? 1 : 0, Math.hypot(body.torso().x - reachRestX, body.torso().z - reachRestZ)};
				});
				reachLetGo = reachHeld && after != null && after[0] == 1 && !com.frostfleee.lib.client.BodyHandling.holds(reachId);
				reachPushed = after != null && after[1] > 0.3;
				com.frostfleee.lib.world.TestReach.blocks = 0.0;
				run(server, "attribute @p minecraft:entity_interaction_range base set 3", "attribute @p minecraft:player.entity_interaction_range base set 3", "tp @p 0 201 0 0 0");
				if (deathsBeforeReach != null) {
					com.frostfleee.lib.client.ConfigStore.save(deathsBeforeReach);
					deathsBeforeReach = null;
				}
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
			// 9. Ragdoll Deaths' Dismemberment on: a zombie's corpse loses five parts on the server (head, arms, legs), and
			// this player is told which, to bleed from them.
			case 870 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					com.frostfleee.lib.core.RagdollConfig cut = com.frostfleee.lib.client.ConfigStore.get().copy();
					cut.dismemberment = true;
					com.frostfleee.lib.client.ConfigStore.save(cut);
					run(server, "summon minecraft:zombie 6 201 10 {NoAI:1b," + uuidOf("rs_cut") + "}");
				}
			}
			case 872 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					cutId = id(server, "rs_cut");
					run(server, "kill " + uuidText("rs_cut"));
				}
			}
			case 880 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					String onServer = onServer(server, () -> {
						ServerRagdoll body = body(server, cutId);
						return body == null ? "no corpse" : body.cuts.length + " parts off, all let go " + java.util.Arrays.stream(body.cuts).allMatch(j -> j.broken);
					});
					cutOnServer = onServer.equals("5 parts off, all let go true");
					RemoteRagdolls.Remote remote = RemoteRagdolls.of(cutId);
					int heard = remote == null ? -1 : remote.partsOff().length;
					cutHeard = heard == 5;
					cutReport = "on the server " + onServer + ", this player heard of " + heard;
					log("dismemberment: " + cutReport);
					com.frostfleee.lib.core.RagdollConfig back = com.frostfleee.lib.client.ConfigStore.get().copy();
					back.dismemberment = false;
					com.frostfleee.lib.client.ConfigStore.save(back);
				}
			}
			// 10. Lootable Player Corpses: the player dies with items in a few slots; their corpse holds them in the same
			// slots and nothing drops; this client draws the corpse as a stand-in player; after respawning, Loot opens the
			// corpse's own screen, and a shift-click takes an item from it.
			case 882 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					run(server, "kill @e[type=minecraft:item]", "clear @p", "gamemode survival @p", "gamerule keepInventory false", "gamerule keep_inventory false",
							"item replace entity @p armor.head with minecraft:iron_helmet", "item replace entity @p hotbar.3 with minecraft:stick",
							"item replace entity @p inventory.4 with minecraft:apple 7", "item replace entity @p weapon.offhand with minecraft:shield",
							"tp @p 0 201 0 0 0");
					// Held: the hotbar slot with the stick, which the corpse's mannequin then holds.
					java.util.UUID me = minecraft.player.getUUID();
					onServer(server, () -> {
						var player = server.getPlayerList().getPlayer(me);
						if (player != null) {
							com.frostfleee.ragdollstuff.GameApi.selectSlot(player.getInventory(), 3);
						}
						return null;
					});
				}
			}
			case 884 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					// The player dies burning, with 60 ticks of fire left: their corpse must keep the flames long after.
					java.util.UUID me = minecraft.player.getUUID();
					onServer(server, () -> {
						var player = server.getPlayerList().getPlayer(me);
						if (player != null) {
							player.setRemainingFireTicks(60);
						}
						return null;
					});
					run(server, "kill @p");
				}
			}
			// 1.0.1: 111 ticks after the death (51 past the player's own fire time) the corpse still burns, on the server and
			// as this client draws it; then water in the block its mannequin stands in, for 6 ticks, puts it out.
			case 995 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					java.util.UUID me = minecraft.player.getUUID();
					Object[] seen = onServer(server, () -> {
						for (var corpse : com.frostfleee.ragdollstuff.PlayerCorpses.all()) {
							if (corpse.owner.equals(me) && corpse.mannequin() != null) {
								// The block the body's torso lies in, on the floor (the mannequin's own place is lower, in the floor).
								var at = net.minecraft.core.BlockPos.containing(corpse.torso());
								return new Object[] {corpse.burning && corpse.mannequin().isOnFire(), corpse.mannequin().getId(), at};
							}
						}
						return null;
					});
					if (seen != null) {
						var at = (net.minecraft.core.BlockPos) seen[2];
						var drawn = minecraft.level.getEntity((Integer) seen[1]);
						corpseFireAt = at;
						corpseBurned = (Boolean) seen[0] && drawn != null && drawn.isOnFire();
						corpseFireReport = "burning past the player's fire time " + seen[0] + ", drawn burning " + (drawn != null && drawn.isOnFire()) + ", water at " + at.toShortString();
						run(server, "setblock " + at.getX() + " " + at.getY() + " " + at.getZ() + " minecraft:water");
					} else {
						corpseFireReport = "no corpse";
					}
				}
			}
			case 998 -> {
				if (corpseFireAt != null) {
					java.util.UUID me = minecraft.player.getUUID();
					log("player corpse in the water: " + onServer(server, () -> {
						for (var corpse : com.frostfleee.ragdollstuff.PlayerCorpses.all()) {
							if (corpse.owner.equals(me) && corpse.mannequin() != null) {
								var m = corpse.mannequin();
								return "box " + m.getBoundingBox() + ", in water " + m.isInWater() + ", water or rain " + m.isInWaterOrRain() + ", fire ticks " + m.getRemainingFireTicks()
										+ ", burning " + corpse.burning + ", block " + m.level().getBlockState(corpseFireAt) + ", torso " + corpse.torso();
							}
						}
						return "no corpse";
					}));
				}
			}
			case 1001 -> {
				if (corpseFireAt != null) {
					run(server, "setblock " + corpseFireAt.getX() + " " + corpseFireAt.getY() + " " + corpseFireAt.getZ() + " minecraft:air");
				}
			}
			case 1007 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					java.util.UUID me = minecraft.player.getUUID();
					Object[] seen = onServer(server, () -> {
						for (var corpse : com.frostfleee.ragdollstuff.PlayerCorpses.all()) {
							if (corpse.owner.equals(me) && corpse.mannequin() != null) {
								return new Object[] {corpse.burning || corpse.mannequin().isOnFire(), corpse.mannequin().getId(),
										"server: corpse burning " + corpse.burning + ", mannequin on fire " + corpse.mannequin().isOnFire() + " (" + corpse.mannequin().getRemainingFireTicks() + " ticks)"};
							}
						}
						return null;
					});
					var drawn = seen == null ? null : minecraft.level.getEntity((Integer) seen[1]);
					boolean out = seen != null && !(Boolean) seen[0] && drawn != null && !drawn.isOnFire();
					corpseFireReport += ", put out by water " + out + (seen == null ? "" : " (" + seen[2] + "; this client: " + (drawn == null ? "no mannequin" : "on fire " + drawn.isOnFire()) + ")");
					corpseBurned &= out;
					log("player corpse fire: " + corpseFireReport);
				}
			}
			// While dead: the player sees their corpse (the death camera follows its body, which is drawn).
			case 886, 901, 930, 960, 990 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					int body = RemoteRagdolls.drawnAs(minecraft.player.getId());
					var corpse = body < 0 ? null : minecraft.level.getEntity(body);
					var head = com.frostfleee.lib.client.RagdollTracker.INSTANCE.bodyHead(minecraft.player, 1.0F);
					boolean drawn = corpse instanceof LivingEntity living && com.frostfleee.lib.client.RagdollTracker.INSTANCE.drawsBody(living);
					// Each sample once this client knows the player died (the death reaches it a tick or two after the server's),
					// and once a frame was drawn since the corpse came: a busy computer runs several ticks between two frames
					// (one that is late or missing still counts).
					boolean noFrameYet = corpse != null && ownBody == body && com.frostfleee.lib.client.BodyHud.frames == ownBodyFrame;
					if (minecraft.player.isDeadOrDying() && !noFrameYet) {
						deadSamples++;
						if (!drawn || head == null) {
							deadMisses++;
						}
					}
					deadSeesCorpse = deadSamples >= 4 && deadMisses == 0;
					log("dead, step " + t + ": player dead " + minecraft.player.isDeadOrDying() + ", drawn as " + body + " = " + (corpse == null ? "nothing" : corpse.getClass().getSimpleName() + " " + corpse.getType().toShortString())
							+ (corpse == null ? "" : " (on this client " + corpse.tickCount + " ticks, " + (com.frostfleee.lib.client.BodyHud.frames - ownBodyFrame) + " frames)") + ", its body drawn " + drawn + ", death camera head " + head
							+ ", " + CorpseClient.describe() + ", on the server: " + onServer(server, () -> {
								java.util.UUID me = minecraft.player.getUUID();
								var player = server.getPlayerList().getPlayer(me);
								StringBuilder out = new StringBuilder();
								for (com.frostfleee.ragdollstuff.PlayerCorpses.Corpse c : com.frostfleee.ragdollstuff.PlayerCorpses.all()) {
									var m = c.mannequin();
									out.append("mannequin ").append(m == null ? "none" : m.getId() + " removed " + m.getRemovalReason() + " at " + m.position()
											+ " seen by player " + (player != null && m.broadcastToPlayer(player)) + ", player at " + (player == null ? "?" : player.position()));
								}
								return out.toString();
							}));
					if (t == 990) {
						CorpseScreen.saveScreenshot(minecraft);
					}
				}
			}
			case 1010 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					java.util.UUID me = minecraft.player.getUUID();
					Object[] seen = onServer(server, () -> {
						for (com.frostfleee.ragdollstuff.PlayerCorpses.Corpse corpse : com.frostfleee.ragdollstuff.PlayerCorpses.all()) {
							if (corpse.owner.equals(me)) {
								var items = corpse.items;
								String slots = itemId(items.getItem(com.frostfleee.ragdollstuff.PlayerCorpses.HEAD)) + " " + itemId(items.getItem(3)) + " "
										+ itemId(items.getItem(13)) + "x" + items.getItem(13).getCount() + " " + itemId(items.getItem(com.frostfleee.ragdollstuff.PlayerCorpses.OFFHAND));
								int dropped = server.overworld().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(-12, 195, -12, 12, 215, 12)).size();
								var m = corpse.mannequin();
								var dead = server.getPlayerList().getPlayer(me);
								String worn = m == null ? "no mannequin" : itemId(m.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD)) + " "
										+ itemId(m.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND)) + " " + itemId(m.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND));
								boolean layers = m != null && dead != null;
								for (var part : net.minecraft.world.entity.player.PlayerModelPart.values()) {
									layers &= m != null && dead != null && m.isModelPartShown(part) == dead.isModelPartShown(part);
								}
								// A real entity of its own type: the selector finds it by type, and it is named Player Corpse.
								String kind = "none";
								if (m != null) {
									m.removeTag("rs_found");
									// On the server thread already (onServer): run at once.
									server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), "tag @e[type=ragdollstuff:player_corpse] add rs_found");
									kind = (kind.equals("none") ? "" : kind) + net.minecraft.world.entity.EntityType.getKey(m.getType()) + " named " + m.getDisplayName().getString()
											+ ", found by @e[type=] " + com.frostfleee.ragdollstuff.GameApi.tags(m).contains("rs_found");
								}
								lootKind = kind;
								return new Object[] {corpse.bodyId(), slots, dropped, worn, layers, m == null ? "" : m.getStringUUID()};
							}
						}
						return new Object[] {-1, "no corpse", -1, "no corpse", false, ""};
					});
					lootWorn = (String) seen[3];
					lootLayers = (Boolean) seen[4];
					lootUuid = (String) seen[5];
					lootId = (Integer) seen[0];
					lootSlots = (String) seen[1];
					lootDropped = (Integer) seen[2];
					var drawnAs = minecraft.level.getEntity(lootId);
					lootStandIn = lootId >= 0 && com.frostfleee.ragdollstuff.StuffEntities.isCorpse(drawnAs) && RemoteRagdolls.isBodyEntity(lootId)
							&& RemoteRagdolls.drawnAs(minecraft.player.getId()) == lootId;
					log("corpse on this client: " + CorpseClient.describe() + ", drawn as " + RemoteRagdolls.drawnAs(minecraft.player.getId()) + " (player " + minecraft.player.getId() + ")");
					minecraft.player.respawn();
				}
			}
			case 1015 -> {
				java.util.UUID me = minecraft.player.getUUID();
				boolean back = !minecraft.player.isDeadOrDying() && Boolean.TRUE.equals(onServer(server, () -> {
					var player = server.getPlayerList().getPlayer(me);
					return player != null && !player.isDeadOrDying();
				}));
				if (com.frostfleee.lib.client.ConfigStore.enabled() && !back && waited < MOST_WAITED) {
					// The respawn asked for above: the server may handle it a tick or more later (NeoForge does), and a
					// teleport before it is undone by it (the player was back at the world's spawn, far from their corpse).
					waited++;
				} else if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					// Beside the corpse on the server before looting: a teleport given just after a respawn can be undone by
					// it (once on Quilt 1.21.10 the player was back at the world's spawn when the Loot came). Teleported, and
					// again while the server has them elsewhere; this step comes again next tick until they are there.
					String where = onServer(server, () -> {
						var player = server.getPlayerList().getPlayer(me);
						return player == null ? "no player" : player.position().distanceTo(new net.minecraft.world.phys.Vec3(0, 201, -2)) < 2.0 ? "beside"
								: String.format(java.util.Locale.ROOT, "at %.1f %.1f %.1f", player.getX(), player.getY(), player.getZ());
					});
					besideTicks = where.equals("beside") ? besideTicks + 1 : 0;
					if (besideTicks < BESIDE_TICKS && stepWaits < 2 * MOST_WAITED) {
						if (besideTicks == 0 && stepWaits % 10 == 0) {
							log("respawned before looting: " + back + ", the server has the player " + where + ": teleported beside the corpse");
							run(server, "gamemode creative @p", "tp @p 0 201 -2 0 30");
						}
						waited++;
						stepWaits++;
					} else {
						stepWaits = 0;
						log("looting, the server has the player " + where + " (there " + besideTicks + " ticks in a row)");
						CorpseClient.lootForTest(lootId);
					}
				}
			}
			case 1018 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled() && !(com.frostfleee.lib.client.Compat.screen() instanceof CorpseScreen) && waited < MOST_WAITED) {
					// The loot screen is the server's answer to Loot: wait for it (this step comes again next tick).
					waited++;
				} else if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					log("screen after Loot (waited " + waited + " ticks): " + com.frostfleee.lib.client.Compat.screen() + ", the server's last Loot: " + com.frostfleee.ragdollstuff.PlayerCorpses.lastLoot
							+ ", its game time now " + server.overworld().getGameTime());
					if (com.frostfleee.lib.client.Compat.screen() instanceof CorpseScreen screen) {
						com.frostfleee.ragdollstuff.CorpseMenu menu = screen.getMenu();
						lootScreen = menu.corpseItem(com.frostfleee.ragdollstuff.PlayerCorpses.HEAD).is(net.minecraft.world.item.Items.IRON_HELMET)
								&& menu.corpseItem(13).is(net.minecraft.world.item.Items.APPLE);
						log("loot screen preview: " + screen.describeModel() + " (" + CorpseClient.lastOpen + ")");
						// The apple (inventory slot 13: the fifth slot of the corpse's main inventory, after 4 armor and the offhand).
						clickSent = com.frostfleee.ragdollstuff.CorpseMenu.lastQuickMove;
						CorpseScreen.quickMove(minecraft, menu.containerId, 5 + 13 - 9);
						log("shift-clicked the apples: screen menu " + menu.containerId + ", the player's open menu " + minecraft.player.containerMenu.containerId + " (state " + minecraft.player.containerMenu.getStateId() + "), slot 9 now " + menu.slots.get(9).getItem()
								+ ", game time " + server.overworld().getGameTime());
					}
				}
			}
			case 1019 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled() && com.frostfleee.lib.client.Compat.screen() instanceof CorpseScreen waiting && !waiting.modelReady()
						&& waited < 2 * MOST_WAITED) {
					// The corpse may come to this client a moment after its loot screen opened: wait for its model.
					waited++;
				} else if (com.frostfleee.lib.client.ConfigStore.enabled() && com.frostfleee.lib.client.Compat.screen() instanceof CorpseScreen screen) {
					log("loot screen model ready after waiting " + waited + " ticks in all");
					// For a look by hand: the loot screen with an empty chest, legs and feet slot (their outlines show).
					CorpseScreen.saveScreenshot(minecraft);
					// The model box is black: the dead player drawn in it makes some of its pixels not black.
					int[] box = screen.modelBox();
					double guiWidth = minecraft.getWindow().getGuiScaledWidth();
					CorpseScreen.readScreen(minecraft, image -> {
						double scale = image.getWidth() / guiWidth;
						int drawn = 0;
						for (int py = (int) (box[1] * scale) + 2; py < (int) (box[3] * scale) - 2; py++) {
							for (int px = (int) (box[0] * scale) + 2; px < (int) (box[2] * scale) - 2; px++) {
								if (px >= 0 && py >= 0 && px < image.getWidth() && py < image.getHeight() && (CorpseScreen.pixel(image, px, py) & 0xFFFFFF) > 0x101010) {
									drawn++;
								}
							}
						}
						lootModelPixels = drawn;
						// The empty chest slot (x 8, the second armor row): 18 GUI pixels left of the model box, 18 below its top.
						java.util.Map<Integer, Integer> colors = new java.util.HashMap<>();
						int x0 = (int) Math.ceil((box[0] - 18) * scale), y0 = (int) Math.ceil((box[1] + 18) * scale);
						int x1 = (int) ((box[0] - 2) * scale), y1 = (int) ((box[1] + 34) * scale), all = 0;
						for (int py = y0; py < y1; py++) {
							for (int px = x0; px < x1; px++) {
								if (px >= 0 && py >= 0 && px < image.getWidth() && py < image.getHeight()) {
									colors.merge(CorpseScreen.pixel(image, px, py) & 0xFFFFFF, 1, Integer::sum);
									all++;
								}
							}
						}
						int plain = colors.values().stream().mapToInt(Integer::intValue).max().orElse(0);
						lootOutline = all == 0 ? 0 : 100 * (all - plain) / all;
						image.close();
					});
				}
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
			case 1021 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled() && clickSent != null && clickSent.equals(com.frostfleee.ragdollstuff.CorpseMenu.lastQuickMove)
						&& stepWaits < MOST_WAITED) {
					// The server has not handled the shift-click yet: a server short of time runs a player's packet up to 4
					// ticks after it came (MinecraftServer.shouldRun). Wait for it (this step comes again next tick).
					waited++;
					stepWaits++;
				} else if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					log("the server handled the shift-click after " + stepWaits + " more ticks: " + com.frostfleee.ragdollstuff.CorpseMenu.lastQuickMove);
					stepWaits = 0;
					clickSent = null;
					java.util.UUID me = minecraft.player.getUUID();
					lootTakenReport = onServer(server, () -> {
						var player = server.getPlayerList().getPlayer(me);
						for (com.frostfleee.ragdollstuff.PlayerCorpses.Corpse corpse : com.frostfleee.ragdollstuff.PlayerCorpses.all()) {
							if (corpse.owner.equals(me)) {
								return corpse.items.getItem(13).isEmpty() + " " + (player == null ? -1 : player.getInventory().countItem(net.minecraft.world.item.Items.APPLE));
							}
						}
						return "no corpse";
					});
					lootTook = lootTakenReport.equals("true 7");
					if (!lootTook) {
						String serverMenu = onServer(server, () -> {
							var player = server.getPlayerList().getPlayer(me);
							var open = player == null ? null : player.containerMenu;
							return open == null ? "no player" : open.getClass().getSimpleName() + " " + open.containerId + " still valid " + open.stillValid(player) + ", game time " + server.overworld().getGameTime();
						});
						var clientMenu = minecraft.player.containerMenu;
						log("shift-click took nothing: the server's last shift-click " + com.frostfleee.ragdollstuff.CorpseMenu.lastQuickMove + "; the server's open menu " + serverMenu
								+ "; this client's screen " + com.frostfleee.lib.client.Compat.screen() + ", its menu " + clientMenu.getClass().getSimpleName() + " " + clientMenu.containerId
								+ " (slot 9 " + (clientMenu.slots.size() > 9 ? clientMenu.slots.get(9).getItem() : "-") + ", apples " + minecraft.player.getInventory().countItem(net.minecraft.world.item.Items.APPLE) + ")");
					}
					// And back in: the corpse is a storage. Shift-click the apples from the looter's inventory into it.
					if (com.frostfleee.lib.client.Compat.screen() instanceof CorpseScreen screen) {
						var menu = screen.getMenu();
						for (int i = com.frostfleee.ragdollstuff.PlayerCorpses.SLOTS; i < menu.slots.size(); i++) {
							if (menu.slots.get(i).getItem().is(net.minecraft.world.item.Items.APPLE)) {
								clickSent = com.frostfleee.ragdollstuff.CorpseMenu.lastQuickMove;
								CorpseScreen.quickMove(minecraft, menu.containerId, i);
								break;
							}
						}
					}
				}
			}
			case 1026 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled() && clickSent != null && clickSent.equals(com.frostfleee.ragdollstuff.CorpseMenu.lastQuickMove)
						&& stepWaits < MOST_WAITED) {
					// The server has not handled the shift-click yet: a server short of time runs a player's packet up to 4
					// ticks after it came (MinecraftServer.shouldRun). Wait for it (this step comes again next tick).
					waited++;
					stepWaits++;
				} else if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					log("the server handled the shift-click back after " + stepWaits + " more ticks: " + com.frostfleee.ragdollstuff.CorpseMenu.lastQuickMove);
					stepWaits = 0;
					clickSent = null;
					java.util.UUID me = minecraft.player.getUUID();
					String after = onServer(server, () -> {
						var player = server.getPlayerList().getPlayer(me);
						for (com.frostfleee.ragdollstuff.PlayerCorpses.Corpse corpse : com.frostfleee.ragdollstuff.PlayerCorpses.all()) {
							if (corpse.owner.equals(me)) {
								int apples = 0;
								for (int i = 0; i < com.frostfleee.ragdollstuff.PlayerCorpses.SLOTS; i++) {
									if (corpse.items.getItem(i).is(net.minecraft.world.item.Items.APPLE)) {
										apples += corpse.items.getItem(i).getCount();
									}
								}
								return apples + " " + (player == null ? -1 : player.getInventory().countItem(net.minecraft.world.item.Items.APPLE));
							}
						}
						return "no corpse";
					});
					lootPutBack = after.equals("7 0");
					lootPutBackReport = after;
					minecraft.player.closeContainer();
					// Its owner leaves the game: the corpse goes with them, its time paused, and comes back when they do (here at
					// once, as they never left: it is brought back where it lay on the next check).
					awayReport = onServer(server, () -> {
						var player = server.getPlayerList().getPlayer(me);
						PlayerCorpses.Corpse corpse = mine(me);
						if (player == null || corpse == null) {
							return "no corpse";
						}
						awayTicks = corpse.ticksLeftForTest();
						// In two pieces, the second 3 blocks from the torso: it must come back so, from being away and from the file.
						ServerRagdoll body = body(server, corpse.bodyId());
						if (body != null) {
							int[] pieces = new int[body.bodies.length];
							pieces[pieces.length - 1] = 1;
							com.frostfleee.lib.server.ServerRagdolls.comeApart(body, body.keys, pieces);
							StuffPiecesTest.move(body, body.pieces(), pieces.length - 1, 3.0, 0.5, 0.0);
						}
						var entity = corpse.mannequin();
						PlayerCorpses.ownerLeftForTest(player);
						return "left: corpse gone " + (mine(me) == null) + ", its entity removed " + entity.isRemoved() + ", waiting " + PlayerCorpses.waiting();
					});
				}
			}
			case 1030 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					java.util.UUID me = minecraft.player.getUUID();
					String back = onServer(server, () -> describeCorpse(mine(me)));
					if (back.startsWith("none") && stepWaits < MOST_WAITED) {
						// Not back yet: this step comes again next tick (the steps after it move on by as many).
						waited++;
						stepWaits++;
					} else {
						stepWaits = 0;
						int ticksBack = onServer(server, () -> mine(me) == null ? -1 : mine(me).ticksLeftForTest());
						// Paused while away: back with the time it had (a few ticks may have passed since it came back).
						awayOk = awayReport.startsWith("left: corpse gone true, its entity removed true, waiting 1 away") && back.startsWith(CORPSE_HOLDS)
								&& ticksBack <= awayTicks && ticksBack > awayTicks - 20;
						String parts = onServer(server, () -> inTwoPieces(server, mine(me)));
						awayOk &= parts.startsWith("in two pieces");
						awayReport += "; " + parts + "; back: " + back + ", time left " + awayTicks + " then " + ticksBack;
						log("player corpse away with its owner: " + awayReport);
						// The world closes and opens again, as far as the corpses know: saved to the world's folder and read back.
						savedReport = onServer(server, () -> PlayerCorpses.reopenForTest(server));
					}
				}
			}
			case 1034 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					java.util.UUID me = minecraft.player.getUUID();
					String back = onServer(server, () -> describeCorpse(mine(me)));
					if (back.startsWith("none") && stepWaits < MOST_WAITED) {
						// Not back yet: this step comes again next tick (the steps after it move on by as many).
						waited++;
						stepWaits++;
					} else {
						stepWaits = 0;
						String look = onServer(server, () -> {
							PlayerCorpses.Corpse corpse = mine(me);
							var player = server.getPlayerList().getPlayer(me);
							if (corpse == null || player == null) {
								return "none";
							}
							var m = corpse.mannequin();
							boolean layers = true;
							for (var part : net.minecraft.world.entity.player.PlayerModelPart.values()) {
								layers &= m.isModelPartShown(part) == player.isModelPartShown(part);
							}
							lootUuid = m.getStringUUID();
							return corpse.name + " with the player's layers " + layers + ", wearing " + itemId(m.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD));
						});
						String myName = minecraft.player.getName().getString();
						savedOk = savedReport.equals("file saved, read back 1") && back.startsWith(CORPSE_HOLDS)
								&& look.equals(myName + " with the player's layers true, wearing minecraft:iron_helmet");
						String parts = onServer(server, () -> inTwoPieces(server, mine(me)));
						savedOk &= parts.startsWith("in two pieces");
						savedReport += "; " + parts + "; back: " + back + ", " + look;
						log("player corpse saved with the world and read back: " + savedReport);
						// Carry Others' Corpses off: another player may not hold this corpse, its owner may; the client is told.
						carryBefore = StuffConfig.get().copy();
						StuffConfig noCarry = carryBefore.copy();
						noCarry.carryOthersCorpses = false;
						StuffConfig.save(noCarry);
						carryReport = onServer(server, () -> {
							PlayerCorpses.Corpse corpse = mine(me);
							if (corpse == null) {
								return "no corpse";
							}
							var body = corpse.mannequin() == null ? null : com.frostfleee.lib.server.ServerRagdolls.of(corpse.mannequin());
							return body == null ? "no body" : "off: another may " + com.frostfleee.ragdollstuff.RagdollStuff.mayCarry(java.util.UUID.randomUUID(), body)
									+ ", its owner may " + com.frostfleee.ragdollstuff.RagdollStuff.mayCarry(me, body);
						});
						lootId = onServer(server, () -> mine(me) == null ? -1 : mine(me).bodyId());
					}
				}
			}
			case 1060 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					// Told within a second of the change (the server checks its rules every second).
					boolean told = !CorpseClient.rules.carryOthersCorpses();
					boolean ownHoldable = CorpseClient.mayCarry(lootId);
					StuffConfig.save(carryBefore);
					carryOk = carryReport.equals("off: another may false, its owner may true") && told && ownHoldable;
					carryReport += ", this client told " + told + ", may hold its own " + ownHoldable;
					log("carry others' corpses: " + carryReport);
					// A real entity: /kill by its UUID ends the corpse, and what it holds drops.
					run(server, "kill " + lootUuid);
				}
			}
			case 1064 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					java.util.UUID me = minecraft.player.getUUID();
					String after = onServer(server, () -> {
						boolean gone = com.frostfleee.ragdollstuff.PlayerCorpses.all().stream().noneMatch(c -> c.owner.equals(me));
						var items = server.overworld().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(-40, 150, -40, 40, 260, 40));
						StringBuilder what = new StringBuilder();
						for (var item : items) {
							what.append(' ').append(item.getItem().getItem()).append('x').append(item.getItem().getCount())
									.append(String.format(java.util.Locale.ROOT, "@%.1f,%.1f,%.1f", item.getX(), item.getY(), item.getZ()));
						}
						var player = server.getPlayerList().getPlayer(me);
						// The player stands by, and picks up what lay there long enough while the machine stalled.
						int stacks = items.size();
						for (var kind : new net.minecraft.world.item.Item[] {net.minecraft.world.item.Items.APPLE, net.minecraft.world.item.Items.STICK, net.minecraft.world.item.Items.IRON_HELMET, net.minecraft.world.item.Items.SHIELD}) {
							stacks += player != null && player.getInventory().countItem(kind) > 0 ? 1 : 0;
						}
						return gone + " " + stacks + " [" + what.toString().trim() + "] player has " + (player == null ? "?" : player.getInventory().countItem(net.minecraft.world.item.Items.APPLE) + " apples, " + player.getInventory().countItem(net.minecraft.world.item.Items.STICK) + " sticks, " + player.getInventory().countItem(net.minecraft.world.item.Items.IRON_HELMET) + " helmets, " + player.getInventory().countItem(net.minecraft.world.item.Items.SHIELD) + " shields");
					});
					lootKilled = after.startsWith("true 4 ");
					// The keys' defaults are R and E on every game version (26.3 numbers keys anew; once they came out as Up and F12).
					String keys = StuffClient.ragdollKey.getDefaultKey().getName() + " " + CorpseClient.lootKey.getDefaultKey().getName();
					lootKeys = keys.equals("key.keyboard.r key.keyboard.e");
					boolean worn = lootWorn.equals("minecraft:iron_helmet minecraft:stick minecraft:shield");
					lootOk = awayOk && savedOk && carryOk && corpseBurned && deadSeesCorpse && lootModelPixels > MODEL_PIXELS && lootOutline >= OUTLINE_PERCENT && lootKind.equals("ragdollstuff:player_corpse named Player Corpse, found by @e[type=] true") && lootKeys && lootSlots.equals("minecraft:iron_helmet minecraft:stick minecraft:applex7 minecraft:shield") && lootDropped == 0 && lootStandIn
							&& worn && lootLayers && lootScreen && lootTook && lootPutBack && lootKilled;
					lootReport = "away with its owner " + awayOk + " (" + awayReport + "), saved with the world " + savedOk + " (" + savedReport + "), carry others' corpses " + carryOk + " (" + carryReport + "); fire: " + corpseFireReport + "; seen while dead " + deadSeesCorpse + " (dead in " + deadSamples + " of 5 samples, not seen in " + deadMisses + "), loot screen model drawn " + (lootModelPixels > MODEL_PIXELS) + " (" + lootModelPixels + " pixels), the empty chest slot's outline drawn " + (lootOutline >= OUTLINE_PERCENT) + " (" + lootOutline + "% of it), corpse " + lootId + " (" + lootKind + ")" + " holds " + lootSlots + ", items on the ground " + lootDropped + ", a mannequin drawn as the body " + lootStandIn
							+ " (" + CorpseClient.describe() + "), wearing/holding " + lootWorn + ", skin layers as the player's " + lootLayers + ", loot screen " + lootScreen
							+ ", shift-click took the apples " + lootTook + " (" + lootTakenReport + ") and put them back " + lootPutBack + " (" + lootPutBackReport + "), /kill by UUID ended it and dropped its 4 stacks "
							+ lootKilled + " (" + after + "), default keys " + keys;
					log("lootable player corpses: " + lootReport);
					// Fishable Corpses: a zombie's corpse, out of the way, to be hooked and reeled in.
					run(server, "summon minecraft:zombie 5 201 3 {NoAI:1b," + uuidOf("rs_fish") + "}", "item replace entity @p weapon.mainhand with minecraft:fishing_rod");
				}
			}
			case 1068 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					fishId = id(server, "rs_fish");
					run(server, "kill " + uuidText("rs_fish"));
				}
			}
			// Once it lies still: a hook comes down on it, as if cast.
			// 13. The arrow settings are the server's: with Arrow Sync off in its Ragdoll Deaths file and on here, this client is told.
			case 1070 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					com.frostfleee.lib.core.RagdollConfig serverSide = com.frostfleee.lib.client.ConfigStore.get().copy();
					serverSide.arrowSync = false;
					com.frostfleee.lib.core.DeathSettings.follow(() -> serverSide);
				}
			}
			case 1105 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					com.frostfleee.lib.core.RagdollConfig own = com.frostfleee.lib.client.ConfigStore.get();
					arrowRulesTold = own.arrowSync && !com.frostfleee.lib.core.ArrowRules.sync(own) && !com.frostfleee.lib.core.ArrowRules.nails(own);
					com.frostfleee.lib.core.DeathSettings.follow(com.frostfleee.lib.client.ConfigStore::get);
				}
			}
			// A husk shot in front of a wall hangs nailed to it on the server, for every player.
			case 1119 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					// It stays as long as it takes to hang still, which is about as long as bodies last by default.
					hungLifetime = com.frostfleee.lib.client.ConfigStore.get().bodyLifetimeTicks;
					hungKept(12000);
					run(server, "fill -11 201 -8 -8 206 -8 minecraft:stone", "summon minecraft:husk -9.5 202.2 -8.9 {NoAI:1b,Rotation:[180f,0f]," + uuidOf("rs_nail") + "}");
				}
			}
			case 1123 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					nailId = id(server, "rs_nail");
					run(server, "summon minecraft:arrow -9.5 203.5 -11.5 {Motion:[0.0d,0.0d,3.0d],NoGravity:1b,crit:1b,damage:30.0d}");
				}
			}
			case 1139 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					nailReport = onServer(server, () -> {
						ServerRagdoll body = body(server, nailId);
						if (body == null) {
							return "no body";
						}
						if (body.pin == null || !body.pin.holds()) {
							return "not nailed";
						}
						double gap = body.pin.gap(body.bodies);
						return gap < 0.05 ? "nailed" : String.format(java.util.Locale.ROOT, "%.2f blocks off its place", gap);
					});
				}
			}
			case 1110 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					fishTick = server.getTickCount();
					java.util.UUID me = minecraft.player.getUUID();
					fishReport = onServer(server, () -> {
						var player = server.getPlayerList().getPlayer(me);
						ServerRagdoll fish = body(server, fishId);
						if (player == null || fish == null) {
							return "no corpse to fish";
						}
						var torso = fish.torso();
						// What the zombie dropped (rotten flesh, sometimes) lies on its corpse: the hook would catch that first, as
						// the game's hook catches items.
						for (var item : server.overworld().getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class,
								new net.minecraft.world.phys.AABB(torso.x - 8, torso.y - 8, torso.z - 8, torso.x + 8, torso.y + 8, torso.z + 8))) {
							item.discard();
						}
						// The player casts the rod they hold, as a click would (the game makes the hook its own way on each version:
						// its constructors and the place of its entity type differ), and the hook is moved over the corpse.
						player.getMainHandItem().use(server.overworld(), player, net.minecraft.world.InteractionHand.MAIN_HAND);
						var hook = player.fishing;
						if (hook == null) {
							return "the rod cast no hook";
						}
						hook.setPos(torso.x, torso.y + 1.2, torso.z);
						hook.setDeltaMovement(0.0, -0.4, 0.0);
						fishHook = hook;
						return "hook cast at the corpse";
					});
				}
			}
			case 1118 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled() && server.getTickCount() - fishTick < 8) {
					// The hook takes a few of the server's own ticks to fall: the steps can run ahead of a server that is behind.
					waited++;
				} else if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					fishTick = server.getTickCount();
					java.util.UUID me = minecraft.player.getUUID();
					fishReport += onServer(server, () -> {
						var player = server.getPlayerList().getPlayer(me);
						ServerRagdoll fish = body(server, fishId);
						var hook = fishHook;
						if (player == null || fish == null || hook == null) {
							return ", nothing to reel in";
						}
						boolean caught = com.frostfleee.ragdollstuff.CorpseFishing.caught(hook);
						fishBefore = fish.torso().distanceTo(player.position());
						int pulls = com.frostfleee.ragdollstuff.CorpseFishing.pulls;
						int damage = hook.retrieve(player.getMainHandItem());
						fishCaught = caught && com.frostfleee.ragdollstuff.CorpseFishing.pulls == pulls + 1 && hook.isRemoved();
						return String.format(java.util.Locale.ROOT, ", caught on its body %b (hook at %s), reeled in: pulled %b, rod damage %d, %.2f blocks away", caught,
								hook.position(), fishCaught, damage, fishBefore);
					});
				}
			}
			case 1140 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled() && server.getTickCount() - fishTick < 20) {
					// As the corpse does to get here: the steps can run ahead of a server that is behind.
					waited++;
				} else if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					java.util.UUID me = minecraft.player.getUUID();
					double after = onServer(server, () -> {
						var player = server.getPlayerList().getPlayer(me);
						ServerRagdoll fish = body(server, fishId);
						return player == null || fish == null ? -1.0 : fish.torso().distanceTo(player.position());
					});
					fishOk = fishCaught && after >= 0.0 && after < fishBefore - FISH_PULLED;
					fishReport += String.format(java.util.Locale.ROOT, ", then %.2f blocks away", after);
					log("fishable corpses: " + fishReport);
					run(server, "item replace entity @p weapon.mainhand with minecraft:air");
				}
			}
			// The player walks into the corpse hanging there, its feet off the ground: what hangs from the nail swings along.
			case 1141 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					// Once it hangs still: how far a part is carried depends on where it is in its swing.
					double swinging = onServer(server, () -> {
						ServerRagdoll body = body(server, nailId);
						return body == null ? 9.0 : java.util.Arrays.stream(body.bodies).mapToDouble(b -> Math.sqrt(b.vx * b.vx + b.vy * b.vy + b.vz * b.vz)).max().orElse(0.0);
					});
					if (swinging > 0.1 && hungWaited < 200) {
						hungWaited++;
						waited++;
					} else {
						log(String.format(java.util.Locale.ROOT, "the nailed corpse hangs still after %d more ticks, at %.2f blocks a second", hungWaited, swinging));
						hungFrom = minecraft.player.position();
						hungTick = server.getTickCount();
						run(server, "tp @p -10.3 201 -8.55 -90 0");
					}
				}
			}
			case 1142, 1143, 1144, 1145, 1146, 1147, 1148 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled()) {
					onServer(server, () -> {
						ServerRagdoll body = body(server, nailId);
						if (body == null || body.pin == null) {
							return 0;
						}
						if (hung == null) {
							hung = java.util.Arrays.stream(body.bodies).mapToDouble(b -> b.x).toArray();
							hungFeet = java.util.Arrays.stream(body.bodies).mapToDouble(b -> b.y - b.hy).min().orElse(0.0);
						}
						for (int i = 0; i < hung.length; i++) {
							if (i != body.pin.part) {
								hungPushed = Math.max(hungPushed, body.bodies[i].x - hung[i]);
							}
						}
						hungGap = Math.max(hungGap, body.pin.gap(body.bodies));
						hungWay += String.format(java.util.Locale.ROOT, " %d: %.2f%s", server.getTickCount() - hungTick, server.getPlayerList().getPlayers().get(0).getX(), body.asleep() ? " asleep" : "");
						return 0;
					});
					Vec3 speed = minecraft.player.getDeltaMovement();
					minecraft.player.setDeltaMovement(0.21, speed.y, 0.0);
					if (t == 1148 && server.getTickCount() - hungTick < 10) {
						// The server is still to run what the player walked.
						waited++;
					} else if (t == 1148) {
						log(String.format(java.util.Locale.ROOT, "a player walked into the corpse hanging %.2f blocks off the ground, to x %.2f: carried what hangs %.2f blocks, the nailed part %.3f; the player on the server, by tick:%s",
								hungFeet - 201.0, minecraft.player.getX(), hungPushed, hungGap, hungWay));
						hungKept(hungLifetime);
						run(server, String.format(java.util.Locale.ROOT, "tp @p %.3f %.3f %.3f", hungFrom.x, hungFrom.y, hungFrom.z));
					}
				}
			}
			// Corpses that came apart, handled piece by piece: this step comes again until that is through.
			case 1149 -> {
				if (com.frostfleee.lib.client.ConfigStore.enabled() && !StuffPiecesTest.tick(minecraft, server)) {
					waited++;
				}
			}
			case 1150 -> {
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
				boolean knees = kneesOnServer && kneesTogether && skeletonApart && mismatchWhole && mismatchTogether && cutOnServer && cutHeard && StuffPiecesTest.passed();
				boolean deathChecks = deaths ? arrowRulesTold && nailReport.equals("nailed") && hungFeet > 201.2 && hungPushed > 0.2 && hungGap < 0.05 && lootOk && fishOk && deadBody && deadDrawn && deadFollows && deadFell && deadTogether && knees && dropsRode && dropsLanded && carried && environment && interactions : !deadBody;
				boolean limpChecks = limpBlood && limpPreview && StuffClient.snapBacks == 0;
				boolean pass = problems.isEmpty() && deathChecks && limpChecks && cowLimp && cowDrawnLimp && cowStood && cowAiBack
						&& playerLimp && playerView && playerStood && playerShape && viewSteady && switchedOff && allOff && pigCorpse && deathsExcluded;
				if (!pass) {
					log("what the server did: " + new java.util.TreeSet<>(RagdollStuff.TEST_EVENTS));
				}
				log("RESULT " + (pass ? "PASS" : "FAIL") + ": " + (deaths ? "with Ragdoll Deaths" : "without Ragdoll Deaths") + ", problems " + problems + ", dead body " + deadBody + " drawn " + deadDrawn + " follows the server "
						+ deadFollows + " fell " + deadFell + " joints " + (deaths ? (deadTogether ? "together" : "APART") + " (lying " + deadRest + ", falling " + deadGap + ")" : "-") + " (limp cow widest " + cowGap + "), knees " + (deaths ? kneesOnServer + " on the server, drawn " + (kneesTogether ? "together" : "APART") + " (lying " + kneesRest + ", falling " + kneesGap + "), skeleton apart " + skeletonApart + ", server without knees: whole " + mismatchWhole + " drawn " + (mismatchTogether ? "together" : "APART") + " (lying " + mismatchRest + ", falling " + mismatchGap + ")" + ", dismemberment " + (cutOnServer && cutHeard ? "cuts off heads and limbs" : "WRONG (" + cutReport + ")") + ", loose parts " + (StuffPiecesTest.passed() ? "each a thing of their own (" + StuffPiecesTest.report + ")" : "NOT on their own " + StuffPiecesTest.wrong) + ", player corpse " + (lootOk ? "lootable, burns until water, kept with its owner and the world" : "WRONG (" + lootReport + ")") + ", fishing " + (fishOk ? "reels corpses in" : "WRONG (" + fishReport + ")") : "-") + ", cow limp " + cowLimp + " drawn limp " + cowDrawnLimp + " stood " + cowStood + " AI back " + cowAiBack
						+ ", player limp " + playerLimp + " view behind " + playerView + " stood " + playerStood + (limpChecks ? ", key limp: no blood until hurt, preview, no snap-backs"
								: ", key limp WRONG (blood until hurt " + limpBlood + ", preview " + limpPreview + ", snap-backs " + StuffClient.snapBacks + ")")
						+ String.format(java.util.Locale.ROOT, " %s (parts up to %.2f blocks from the torso)", playerShape ? "in one piece" : "NOT in one piece", playerSpan)
						+ (viewSteady ? ", view steady" : ", view NOT steady (pose changed " + poseFlips + " times: " + posesSeen + ", zoom jumped " + zoomJumps + " times")
						+ String.format(java.util.Locale.ROOT, " (camera %.2f to %.2f blocks away)", leastZoom, mostZoom) + (viewSteady ? "" : ")") + ", drops rode " + dropsRode + " landed " + dropsLanded
						+ ", carried " + carried + (deaths ? ", interactions " + interactions + " (from far " + reachAimed + "/" + reachHeld + ", guide " + reachGuide + ", wheel "
								+ reachScrolled + ", pushed while held " + reachLetGo + "/" + reachPushed + ", swing " + reachSwung + ")" : "") + ", mob switched off " + switchedOff + ", all mobs off " + allOff + ", corpses by Ragdoll Deaths' settings " + pigCorpse + "/" + deathsExcluded + ", blast " + blastThrew + " wind charge " + windThrew
						+ " piston " + pistonPushed + " bubble column " + bubbleLifted + " elytra wings " + wingsOnServer + (deaths ? ", server's arrow settings " + (arrowRulesTold ? "followed" : "NOT followed") + ", corpse shot by a wall " + nailReport + String.format(java.util.Locale.ROOT, ", a player pushed it hanging %.2f", hungPushed) : "") + ", messages heard " + RemoteRagdolls.starts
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
			// The camera is where the last frame put it: the first tick after the view turns to third person can come
			// before a frame is drawn from there, still at the eyes (0.15 blocks), which is no jump anyone sees.
			if (minecraft.options.getCameraType() == CameraType.THIRD_PERSON_BACK && Compat.cameraDetached()) {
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

	/**
	 * Corpses last 100 server ticks unless set otherwise, and on a machine that stalls the steps take more of them: a corpse
	 * went away in the middle of the scene it was for. So none is older than the steps since it was made. While its pieces are
	 * held one by one none passes half of the longest lifetime there is: that scene takes nearly all of it.
	 */
	private static void ageBySteps(MinecraftServer server, int step) {
		for (ServerLevel level : server.getAllLevels()) {
			for (ServerRagdoll ragdoll : ServerRagdolls.in(level)) {
				if (!ragdoll.living && !ragdoll.ended) {
					int most = step - BORN.computeIfAbsent(ragdoll, r -> step - r.age) + 2;
					ragdoll.age = Math.min(ragdoll.age, StuffPiecesTest.holding() ? Math.min(most, com.frostfleee.lib.core.RagdollConfig.MAX_BODY_LIFETIME_TICKS / 2) : most);
				}
			}
		}
	}

	private static void hungKept(int ticks) {
		com.frostfleee.lib.core.RagdollConfig config = com.frostfleee.lib.client.ConfigStore.get().copy();
		config.bodyLifetimeTicks = ticks;
		com.frostfleee.lib.client.ConfigStore.save(config);
	}

	static ServerRagdoll body(MinecraftServer server, int entityId) {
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
		return items.isEmpty() ? null : items.get(0);
	}

	static int id(MinecraftServer server, String name) {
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
	static String uuidOf(String name) {
		java.util.UUID id = uuid(name);
		long hi = id.getMostSignificantBits(), lo = id.getLeastSignificantBits();
		return "UUID:[I;" + (int) (hi >> 32) + "," + (int) hi + "," + (int) (lo >> 32) + "," + (int) lo + "]";
	}

	private static LivingEntity clientEntity(Minecraft minecraft, int id) {
		return minecraft.level.getEntity(id) instanceof LivingEntity living ? living : null;
	}

	/** Runs on the server's thread and waits for it: the server's bodies are only safe to look at there. */
	static <T> T onServer(MinecraftServer server, Supplier<T> what) {
		return CompletableFuture.supplyAsync(what, server).join();
	}

	static void run(MinecraftServer server, String... commands) {
		server.execute(() -> {
			for (String command : commands) {
				server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), command);
			}
		});
	}

	/** Answers yes. The answer's field is found by its type: its name differs between the loaders. */
	private static void proceed(net.minecraft.client.gui.screens.ConfirmScreen screen) {
		try {
			for (java.lang.reflect.Field field : net.minecraft.client.gui.screens.ConfirmScreen.class.getDeclaredFields()) {
				if (field.getType() == it.unimi.dsi.fastutil.booleans.BooleanConsumer.class) {
					field.setAccessible(true);
					((it.unimi.dsi.fastutil.booleans.BooleanConsumer) field.get(screen)).accept(true);
					return;
				}
			}
			log("FAILED: the question has no answer to give");
		} catch (ReflectiveOperationException e) {
			log("FAILED: could not answer the question: " + e);
		}
	}

	static void log(String message) {
		RagdollStuff.LOGGER.info("SELFTEST {}", message);
	}
}
