package com.frostfleee.ragdollstuff;

import com.frostfleee.lib.net.RagdollMessages;
import com.frostfleee.lib.server.ServerRagdoll;
import com.frostfleee.lib.server.ServerRagdolls;
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The server half of Ragdoll Stuff: it decides when mobs and players become bodies, runs them through the library,
 * and tells every player with the mod where they are. Each loader's entrypoint forwards its server events here and
 * gives {@link #sender} a way to send a message to a player.
 */
public final class RagdollStuff {
	public static final String MOD_ID = "ragdollstuff";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
	/** How far from a body a player is still told about it, in blocks. */
	private static final double SYNC_DISTANCE = 128.0;
	/** A body lies still this long before a limp mob gets up, in ticks. */
	private static final int STAND_AFTER_STILL = 20;
	/** A mob stays limp at least this long, in ticks. */
	private static final int MIN_LIMP_TICKS = 30;
	/** Drops ride the body at most this long before they are let go where it is, in ticks. */
	private static final int DROPS_MAX_TICKS = 100;

	/** Sends a message to one player; set by the loader's entrypoint. */
	public static BiConsumer<ServerPlayer, byte[]> sender;

	/**
	 * For the self-test only (-Dragdollstuff.selftest=true): what happened, as "dead <entity id>", "limp <id>" and
	 * "up <id>", so a check made a little late still sees a state that has already passed.
	 */
	public static final java.util.Set<String> TEST_EVENTS = java.util.concurrent.ConcurrentHashMap.newKeySet();
	private static final boolean TESTING = Boolean.getBoolean("ragdollstuff.selftest");

	private static void note(String event) {
		if (TESTING) {
			TEST_EVENTS.add(event);
		}
	}

	/** The players who said hello: they have the mod, and see bodies. */
	private static final Set<UUID> MODDED = new HashSet<>();

	/** What the mod keeps on each body. */
	private static final class State {
		/** The players told about this body, who must hear when it ends. */
		final Set<ServerPlayer> told = new HashSet<>();
		final List<Entity> drops = new ArrayList<>();
		/** Who the players were last told holds each part (an entity id, or -1), or null for nobody. */
		int[] toldHolders;
		/** Which parts they were last told are still joined (see ServerRagdoll.pieces). */
		int[] toldPieces;
		/** A player who asked to stand up: they do once the body settles. */
		boolean wantsUp;
		/** Where a dead mob stood when it died: drops that land there in the next ticks ride the body. */
		Vec3 diedAt;
	}

	private RagdollStuff() {
	}

	public static void init(Path configDirectory) {
		StuffConfig.setDirectory(configDirectory);
		StuffConfig.load();
		// The corpses follow Ragdoll Deaths' settings, never this mod's (whose settings are for living ragdolls only). In the
		// game Ragdoll Deaths hands them over live; on a dedicated server they are read from its file here.
		if (deathBodiesAvailable() && !com.frostfleee.lib.core.DeathSettings.available()) {
			LOGGER.info(com.frostfleee.lib.core.DeathSettings.loadFile(configDirectory));
		}
		// A player corpse brought back (saved, its owner away) is made from its own entity, which has a player's shape.
		com.frostfleee.lib.rig.RigBook.shapedLikeAPlayer(GameApi.PLAYER_CORPSE.toString());
		// A corpse with a player's items is safe in lava, whole or in parts.
		ServerRagdolls.lavaproof = ragdoll -> PlayerCorpses.of(ragdoll) != null;
		ServerRagdolls.listener = new ServerRagdolls.Listener() {
			@Override
			public void started(ServerRagdoll ragdoll) {
				ragdoll.user = new State();
			}

			@Override
			public void moved(ServerRagdoll ragdoll) {
			}

			@Override
			public void ended(ServerRagdoll ragdoll) {
				State state = state(ragdoll);
				byte[] message = RagdollMessages.end(ragdoll.entityId);
				for (ServerPlayer player : state.told) {
					send(player, message);
				}
				state.told.clear();
				releaseDrops(ragdoll, state);
				PlayerCorpses.ended(ragdoll);
				if (ragdoll.living) {
					restore(ragdoll, state);
				}
			}
		};
	}

	private static State state(ServerRagdoll ragdoll) {
		if (ragdoll.user instanceof State state) {
			return state;
		}
		State state = new State();
		ragdoll.user = state;
		return state;
	}

	private static String idOf(Entity entity) {
		return BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
	}

	private static boolean allowed(LivingEntity entity) {
		return StuffConfig.get().allows(idOf(entity), entity instanceof Player);
	}

	/** The vanilla deaths these mobs keep: the dragon and the wither have their own, an armor stand is not a mob. */
	private static boolean keepsVanillaDeath(LivingEntity entity) {
		String id = idOf(entity);
		return id.equals("minecraft:ender_dragon") || id.equals("minecraft:wither") || id.equals("minecraft:armor_stand")
				|| id.equals("minecraft:creaking") || id.equals("minecraft:creaking_transient");
	}

	/** Whether any player who would see the body has the mod: without one, the body is not worth simulating. */
	private static boolean watched(LivingEntity entity) {
		if (!(entity.level() instanceof ServerLevel level)) {
			return false;
		}
		if (SERVER_TEST) {
			// No player is on the test server; its bodies are made all the same, for the check.
			return true;
		}
		for (ServerPlayer player : level.players()) {
			if (MODDED.contains(player.getUUID()) && player.distanceToSqr(entity) < SYNC_DISTANCE * SYNC_DISTANCE) {
				return true;
			}
		}
		return false;
	}

	// ---- events, forwarded by each loader --------------------------------------------------------------------------

	/** Whether Ragdoll Deaths is installed here; asked once. */
	private static Boolean deathsInstalled;

	/**
	 * Whether dead mobs and players become bodies here: only with Ragdoll Deaths installed alongside, on the server (in
	 * single player, in the game). Without it a death stays the game's own; living ragdolls work either way.
	 */
	public static boolean deathBodiesAvailable() {
		if (deathsInstalled == null) {
			deathsInstalled = com.frostfleee.lib.Lib.isModLoaded("ragdolldeaths");
			LOGGER.info(deathsInstalled ? "Ragdoll Deaths is installed: dead mobs and players become bodies"
					: "Ragdoll Deaths is not installed: deaths stay the game's own (living ragdolls still work)");
		}
		return deathsInstalled;
	}

	/** Whether this dead mob or player gets a corpse: by Ragdoll Deaths' settings alone (see the library's Corpses). */
	private static boolean corpseAllowed(LivingEntity entity) {
		return com.frostfleee.lib.server.Corpses.allowed(entity, com.frostfleee.lib.core.DeathSettings.get());
	}

	/**
	 * Whether this dying player's items go into their corpse (Lootable Player Corpses): they will get a corpse here,
	 * which a player with the mod sees. Asked as the game is about to drop their inventory (keepInventory off).
	 */
	public static boolean lootableCorpse(ServerPlayer player) {
		return StuffConfig.get().lootablePlayerCorpses && deathBodiesAvailable() && player.level() instanceof ServerLevel
				&& corpseAllowed(player) && watched(player);
	}

	/** A mob or player died (after its drops were made). */
	public static void onDeath(LivingEntity entity, DamageSource source) {
		// A player's items taken for their corpse (see PlayerCorpses): they go on the ground after all if no corpse is made.
		net.minecraft.world.item.ItemStack[] taken = entity instanceof Player dead ? PlayerCorpses.claim(dead) : null;
		if (!deathBodiesAvailable() || !(entity.level() instanceof ServerLevel) || keepsVanillaDeath(entity) || !corpseAllowed(entity) || !watched(entity)) {
			if (taken != null) {
				PlayerCorpses.spill((Player) entity, taken);
			}
			ServerRagdoll limp = ServerRagdolls.of(entity);
			if (limp != null) {
				ServerRagdolls.end(limp);
			}
			return;
		}
		ServerRagdoll limp = ServerRagdolls.of(entity);
		Vec3 limpAt = null;
		float[] pose = null;
		String[] limpKeys = null;
		if (limp != null) {
			// Dies while limp: the dead body starts where the limp one lies.
			pose = limp.pose();
			limpKeys = limp.keys;
			limpAt = limp.torso();
			ServerRagdolls.end(limp);
		}
		makeRoom(entity.level(), com.frostfleee.lib.core.DeathSettings.get().maxActiveRagdolls);
		// A corpse with items is a mannequin of its own (it outlives the player, who respawns with the same entity id):
		// the body takes the mannequin's id.
		PlayerCorpses.Corpse corpse = taken != null ? PlayerCorpses.prepare((Player) entity, taken) : null;
		if (taken != null && corpse == null) {
			PlayerCorpses.spill((Player) entity, taken);
		}
		ServerRagdoll ragdoll = corpse != null ? ServerRagdolls.start(entity, false, corpse.mannequin().getId()) : ServerRagdolls.start(entity, false);
		if (ragdoll == null) {
			if (corpse != null) {
				PlayerCorpses.abandon(corpse, (Player) entity);
			}
			return;
		}
		if (corpse != null) {
			PlayerCorpses.attach(corpse, ragdoll);
		}
		if (pose != null) {
			// Each part where the limp body's lies (a corpse with knees has its limbs in halves: each half where its limb was).
			ServerRagdolls.continueFrom(ragdoll, limpKeys, pose);
		}
		// Thrown as Ragdoll Deaths throws its own bodies (its Hit Strength and Explosion Strength).
		String blow = com.frostfleee.lib.server.Corpses.blow(ragdoll, source, com.frostfleee.lib.core.DeathSettings.get());
		note("blow " + ragdoll.entityId + " " + blow);
		note("dead " + ragdoll.entityId);
		State state = state(ragdoll);
		state.diedAt = limpAt != null ? limpAt : entity.position();
		// Drops always ride the corpse (there is no setting for it).
		catchDrops(ragdoll, state);
		announce(ragdoll, state);
	}

	/** A mob or player was hurt and lived: a huge hit, an explosion or a long fall makes it go limp. */
	public static void onHurt(LivingEntity entity, DamageSource source, float amount) {
		StuffConfig config = StuffConfig.get();
		if (TESTING) {
			note("hurt " + entity.getId() + " " + amount + " alive " + entity.isAlive() + " watched " + watched(entity) + " allowed " + allowed(entity)
					+ " living " + config.livingRagdolls);
		}
		if (!config.livingRagdolls || !entity.isAlive() || amount <= 0.0F || !(entity.level() instanceof ServerLevel) || keepsVanillaDeath(entity)
				|| !allowed(entity)) {
			return;
		}
		ServerRagdoll existing = ServerRagdolls.of(entity);
		if (existing != null) {
			// Hit again while limp: the blow moves the body.
			blow(existing, source, entity, 0.6);
			existing.stillTicks = 0;
			return;
		}
		boolean explosion = source.is(DamageTypeTags.IS_EXPLOSION);
		boolean fall = source.is(DamageTypeTags.IS_FALL);
		boolean huge = amount >= entity.getMaxHealth() * config.hitShare;
		boolean longFall = fall && entity.fallDistance >= config.fallBlocks;
		if (!(explosion && amount >= 2.0F || huge || longFall)) {
			return;
		}
		goLimp(entity, source);
	}

	/** Makes a living mob or player go limp. */
	static ServerRagdoll goLimp(LivingEntity entity, DamageSource source) {
		if (entity instanceof Player player && (!MODDED.contains(player.getUUID()) || player.isSpectator() || player.getAbilities().flying)) {
			// A player without the mod could not see it or be held still; a flying or spectating one has nothing to fall from.
			return null;
		}
		if (!watched(entity)) {
			return null;
		}
		// Room among the corpses (there are none without Ragdoll Deaths), by Ragdoll Deaths' own limit.
		makeRoom(entity.level(), com.frostfleee.lib.core.DeathSettings.get().maxActiveRagdolls);
		ServerRagdoll ragdoll = ServerRagdolls.start(entity, true);
		if (ragdoll == null) {
			return null;
		}
		State state = state(ragdoll);
		Limp.set(entity, true);
		if (source != null) {
			blow(ragdoll, source, entity, 1.0);
		}
		note("limp " + ragdoll.entityId);
		announce(ragdoll, state);
		return ragdoll;
	}

	/** A limp mob thinks and moves again, on its feet where its body lies. */
	private static void restore(ServerRagdoll ragdoll, State state) {
		LivingEntity entity = ragdoll.entity;
		Limp.set(entity, false);
		note("up " + ragdoll.entityId);
		if (entity.isAlive() && !entity.isRemoved()) {
			Vec3 feet = standingPlace(entity, ragdoll.feet());
			entity.teleportTo(feet.x, feet.y, feet.z);
			entity.setDeltaMovement(Vec3.ZERO);
			entity.fallDistance = 0.0F;
		}
	}

	/**
	 * Where a mob getting up stands: under its body, raised until its hitbox is clear of blocks. The body's lowest point
	 * can rest a hair inside the ground, and a mob put there would fall through it as soon as it has gravity again.
	 */
	private static Vec3 standingPlace(LivingEntity entity, Vec3 feet) {
		AABB box = entity.getBoundingBox().move(feet.x - entity.getX(), feet.y - entity.getY(), feet.z - entity.getZ());
		double raised = 0.0;
		while (raised < 2.0 && !entity.level().noCollision(entity, box)) {
			box = box.move(0.0, 0.05, 0.0);
			raised += 0.05;
		}
		return new Vec3(feet.x, feet.y + raised, feet.z);
	}

	/** The killing blow (or the hit that made it go limp) throws the body: away from whoever hit it, harder for a harder hit. */
	private static void blow(ServerRagdoll ragdoll, DamageSource source, LivingEntity entity, double strength) {
		Vec3 from = source.getSourcePosition();
		Vec3 torso = ragdoll.torso();
		double speed;
		Vec3 direction;
		if (from != null) {
			direction = torso.subtract(from);
			direction = new Vec3(direction.x, 0.0, direction.z);
			double length = direction.length();
			direction = length < 1.0e-4 ? Vec3.ZERO : direction.scale(1.0 / length);
			speed = source.is(DamageTypeTags.IS_EXPLOSION) ? 9.0 : 4.0;
		} else {
			// No one struck it (/kill, poison, starving): it still tips over, a little, in a direction of its own, so a
			// four-legged body does not stay standing on its stiff legs.
			java.util.Random random = new java.util.Random(entity.getUUID().getLeastSignificantBits());
			double angle = random.nextDouble() * Math.PI * 2.0;
			direction = new Vec3(Math.cos(angle), 0.0, Math.sin(angle));
			speed = 3.0;
			from = torso.subtract(direction);
		}
		speed *= strength;
		double up = source.is(DamageTypeTags.IS_EXPLOSION) ? 6.0 * strength : source.getSourcePosition() != null ? 1.5 * strength : 0.0;
		ragdoll.push(direction.x * speed, up, direction.z * speed);
		if (from != null) {
			// A little spin from the hit landing above the middle: the body tips back as it is thrown.
			double mass = 0.0;
			for (var b : ragdoll.bodies) {
				mass += b.mass;
			}
			ragdoll.hit(direction.x * speed * mass * 0.15, 0.0, direction.z * speed * mass * 0.15, torso.x, torso.y + 0.4, torso.z);
		}
	}

	/** Lets the oldest dead bodies go until there is room for one more. */
	private static void makeRoom(net.minecraft.world.level.Level level, int maxBodies) {
		List<ServerRagdoll> all = new ArrayList<>(ServerRagdolls.in(level));
		int count = all.size();
		for (ServerRagdoll ragdoll : all) {
			if (count < maxBodies) {
				return;
			}
			if (!ragdoll.living && PlayerCorpses.of(ragdoll) == null) {
				// Never a corpse with a player's items: it lasts its own time.
				ServerRagdolls.end(ragdoll);
				count--;
			}
		}
	}

	/** A corpse with items came back (its chunk loaded again): every player with the mod near it hears of it. */
	static void announceCorpse(ServerRagdoll ragdoll) {
		announce(ragdoll, state(ragdoll));
	}

	/** Who holds the body, part by part. */
	private static byte[] held(ServerRagdoll ragdoll, int[] holders) {
		ServerRagdoll.Grip any = ragdoll.anyGrip();
		return RagdollMessages.held(ragdoll.entityId, any == null ? -1 : any.player.getId(), holders);
	}

	/** Tells every player with the mod near the body that it starts. */
	private static void announce(ServerRagdoll ragdoll, State state) {
		if (!(ragdoll.entity.level() instanceof ServerLevel level)) {
			return;
		}
		byte[] message = RagdollMessages.start(ragdoll.entityId, ragdoll.living, ragdoll.keys, ragdoll.pose());
		// Parts that came off (Ragdoll Deaths' Dismemberment): each player bleeds from them by their own Blood setting.
		byte[] cut = ragdoll.cuts.length > 0 ? RagdollMessages.cut(ragdoll.entityId, ragdoll.partsOff()) : null;
		byte[] apart = null;
		if (!ragdoll.living) {
			state.toldPieces = ragdoll.pieces();
			apart = RagdollMessages.apart(ragdoll.entityId, state.toldPieces);
		}
		PlayerCorpses.Corpse corpse = PlayerCorpses.of(ragdoll);
		for (ServerPlayer player : level.players()) {
			if (MODDED.contains(player.getUUID()) && ragdoll.distanceToSqr(player.position()) < SYNC_DISTANCE * SYNC_DISTANCE) {
				if (corpse != null) {
					// Who the corpse is, first: the client makes the player it is drawn as.
					send(player, PlayerCorpses.message(corpse, player));
				}
				send(player, message);
				if (cut != null) {
					send(player, cut);
				}
				if (apart != null) {
					send(player, apart);
				}
				state.told.add(player);
			}
		}
	}

	/**
	 * The dedicated server check (-Dragdollstuff.servertest=true), on a server with no players: a zombie is made a body
	 * high up and must fall; once it lies on the ground, an explosion beside it must throw it; then a second zombie is killed, and must
	 * become a body if, and only if, Ragdoll Deaths is installed on the server. The result is logged as a SERVERTEST
	 * line, and the server stops. It shows the mod and the library load and run on a server, where the game's client
	 * half does not exist; the gate runs it once without Ragdoll Deaths and once with it.
	 */
	private static final boolean SERVER_TEST = Boolean.getBoolean("ragdollstuff.servertest");
	private static int serverTestTicks, serverTestWaits;
	private static ServerRagdoll serverTestBody;
	private static double serverTestStartY, serverTestFell, serverTestThrown, serverTestLyingAt = Double.NaN;
	private static net.minecraft.world.phys.Vec3 serverTestBlastFrom;
	/** The second zombie, killed: whether a body of its own is made. */
	private static LivingEntity serverTestVictim;
	private static int serverTestGround;
	/** The tick the explosion went off (0 before). */
	private static int serverTestBlastTick;

	private static void serverTestCommand(ServerLevel level, String command) {
		var server = level.getServer();
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command);
	}

	private static void serverTest(ServerLevel level) {
		if (!SERVER_TEST || level != level.getServer().overworld()) {
			return;
		}
		serverTestTicks++;
		if (serverTestBody != null && serverTestTicks % 10 == 0) {
			// Where the body is, every half second: a body that stops in the air shows where and how.
			var t = serverTestBody.bodies[0];
			LOGGER.info("SERVERTEST trace tick {}: torso ({}, {}, {}) speed {} still {} ticks, ended {}, ground y {}", serverTestTicks,
					String.format(java.util.Locale.ROOT, "%.2f", t.x), String.format(java.util.Locale.ROOT, "%.2f", t.y), String.format(java.util.Locale.ROOT, "%.2f", t.z),
					String.format(java.util.Locale.ROOT, "%.2f", Math.sqrt(t.vx * t.vx + t.vy * t.vy + t.vz * t.vz)), serverTestBody.stillTicks,
					!com.frostfleee.lib.server.ServerRagdolls.in(level).contains(serverTestBody), serverTestGround);
		}
		if (serverTestTicks == 20) {
			// No player is on the test server: nothing keeps the chunk loaded, and a summon outside loaded chunks fails.
			serverTestCommand(level, "forceload add 0 0");
			// The test world is saved: zombies left from an earlier run are not this run's.
			serverTestCommand(level, "kill @e[tag=ragdollstuff_servertest]");
		} else if (serverTestTicks == 40 && serverTestWaits < 600 && !level.isPositionEntityTicking(new net.minecraft.core.BlockPos(0, 0, 0))) {
			// A new world: the forced chunk's mobs are not loaded yet, and a zombie summoned there was not found where it was
			// put (the gate of 2026-12-18). The test waits for them, at most 30 seconds, and the steps after keep their spacing.
			if (serverTestWaits++ == 0) {
				LOGGER.info("SERVERTEST waiting for the world's centre to load");
			}
			serverTestTicks--;
		} else if (serverTestTicks == 40) {
			// A zombie high above the ground at the world's centre, so its body has a long way to fall. Summoned by
			// command, which reads the same on every game version; it cannot be hurt, so the explosion leaves it be.
			level.getChunk(0, 0);
			serverTestGround = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, 0, 0);
			// Tagged, not given an id: an id in the summon's data is not kept on every game version.
			serverTestCommand(level, "summon minecraft:zombie 0.5 " + (serverTestGround + 40) + " 0.5 {NoAI:1b,Invulnerable:1b,Tags:[\"ragdollstuff_servertest\"]}");
			// Found where it was put (older ones were killed above; the tag's accessor is named differently on 26.x).
			LivingEntity zombie = serverTestZombie(level, 0.5, serverTestGround + 40, 0.5);
			if (zombie == null) {
				LOGGER.info("SERVERTEST RESULT FAIL: no zombie could be summoned");
				level.getServer().halt(false);
				return;
			}
			serverTestBody = com.frostfleee.lib.server.ServerRagdolls.start(zombie, false);
			serverTestStartY = serverTestBody == null ? Double.NaN : serverTestBody.torso().y;
		} else if (serverTestTicks == 80) {
			serverTestFell = serverTestBody == null ? 0.0 : serverTestStartY - serverTestBody.torso().y;
		} else if (serverTestBlastTick == 0 && serverTestTicks >= 100
				&& (serverTestTicks == 140 || serverTestBody != null && serverTestBody.stillTicks >= 5)) {
			// Once the body lies still on the ground (at the fall's measure it is still a few blocks up), and at the latest
			// three seconds after that measure. Not later: a limp mob gets up 20 ticks after it settles (STAND_AFTER_STILL),
			// and a body that settled at tick 121 stood up on tick 140, as the explosion went off (2026-12-03).
			serverTestBlastTick = serverTestTicks;
			if (serverTestBody != null) {
				// An explosion a block and a half beside the lying body, breaking nothing: the body is thrown away from it.
				serverTestBlastFrom = serverTestBody.torso();
				serverTestLyingAt = serverTestBlastFrom.y - serverTestGround;
				// On a side with open air where it goes off and two blocks of room the other way: a body that rolled down
				// the test world's slope came to rest beside an oak, the explosion east of it threw it into the trunk,
				// and it came back 0.9 blocks (2026-12-03).
				var from = serverTestBlastFrom;
				int[][] sides = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};
				int[] side = sides[0];
				for (int[] s : sides) {
					if (serverTestOpen(level, from.x + 1.5 * s[0], from.y + 0.3, from.z + 1.5 * s[1]) && serverTestOpen(level, from.x - s[0], from.y, from.z - s[1])
							&& serverTestOpen(level, from.x - 2.0 * s[0], from.y, from.z - 2.0 * s[1])) {
						side = s;
						break;
					}
				}
				LOGGER.info("SERVERTEST explosion at tick {}, the body still {} ticks, on its side {} {}", serverTestTicks, serverTestBody.stillTicks, side[0], side[1]);
				level.explode(null, from.x + 1.5 * side[0], from.y + 0.3, from.z + 1.5 * side[1], 3.0F,
						net.minecraft.world.level.Level.ExplosionInteraction.NONE);
			}
		} else if (serverTestBlastTick > 0 && serverTestTicks == serverTestBlastTick + 20) {
			if (serverTestBody != null && serverTestBlastFrom != null) {
				var now = serverTestBody.torso();
				serverTestThrown = Math.hypot(now.x - serverTestBlastFrom.x, now.z - serverTestBlastFrom.z);
			}
			// A second zombie, on the ground a few blocks away, killed: a dead body only with Ragdoll Deaths installed.
			serverTestCommand(level, "summon minecraft:zombie 6.5 " + (serverTestGround + 1) + " 6.5 {NoAI:1b,Tags:[\"ragdollstuff_servertest\"]}");
			// Looked for by the body's own mob, not by how many bodies there are: the first zombie gets up 20 ticks after
			// it settles, which can be just after this kill, and its body ending hid the new one (2026-12-03).
			serverTestVictim = serverTestZombie(level, 6.5, serverTestGround + 1, 6.5);
			// Killed by command: the method to kill an entity takes other arguments on other game versions.
			serverTestCommand(level, "kill @e[type=minecraft:zombie,x=6.5,y=" + (serverTestGround + 1) + ",z=6.5,distance=..3]");
		} else if (serverTestBlastTick > 0 && serverTestTicks == serverTestBlastTick + 30) {
			boolean deathBody = serverTestVictim != null && com.frostfleee.lib.server.ServerRagdolls.in(level).stream().anyMatch(body -> body.entity == serverTestVictim);
			boolean installed = deathBodiesAvailable();
			boolean fell = serverTestFell > 5.0;
			boolean thrown = serverTestThrown > 1.0;
			int rigs = com.frostfleee.lib.rig.RigBook.all().size();
			LOGGER.info("SERVERTEST RESULT {}: {} rigs, a zombie body with {} parts fell {} blocks in two seconds, an explosion threw it {} blocks (lying {} above the ground); "
					+ "Ragdoll Deaths installed: {}, a killed zombie became a body: {}",
					fell && thrown && rigs > 100 && deathBody == installed ? "PASS" : "FAIL", rigs, serverTestBody == null ? 0 : serverTestBody.bodies.length,
					String.format(java.util.Locale.ROOT, "%.1f", serverTestFell), String.format(java.util.Locale.ROOT, "%.1f", serverTestThrown), String.format(java.util.Locale.ROOT, "%.1f", serverTestLyingAt),
					installed ? "yes" : "no", deathBody ? "yes" : "no");
			serverTestCommand(level, "kill @e[tag=ragdollstuff_servertest]");
			serverTestCommand(level, "forceload remove 0 0");
			level.getServer().halt(false);
		}
	}

	/** Whether the block at this point lets a body through (air, grass, leaf litter). */
	private static boolean serverTestOpen(ServerLevel level, double x, double y, double z) {
		net.minecraft.core.BlockPos at = new net.minecraft.core.BlockPos(net.minecraft.util.Mth.floor(x), net.minecraft.util.Mth.floor(y), net.minecraft.util.Mth.floor(z));
		return level.getBlockState(at).getCollisionShape(level, at).isEmpty();
	}

	/** The living test zombie near this point, or null. */
	private static LivingEntity serverTestZombie(ServerLevel level, double x, double y, double z) {
		var near = level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(x - 1.5, y - 2.0, z - 1.5, x + 1.5, y + 3.0, z + 1.5),
				e -> e.isAlive() && "minecraft:zombie".equals(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString()));
		return near.isEmpty() ? null : near.get(0);
	}

	/** Every server tick, for each level: the bodies move, limp mobs follow their bodies, and players hear of it. */
	public static void onLevelTick(ServerLevel level) {
		serverTest(level);
		tellRulesIfChanged(level);
		PlayerCorpses.bringBack(level);
		List<ServerRagdoll> ragdolls = ServerRagdolls.in(level);
		if (ragdolls.isEmpty()) {
			return;
		}
		ServerRagdolls.tick(level);
		List<ServerRagdoll> ending = new ArrayList<>();
		Map<ServerPlayer, List<ServerRagdoll>> moved = new HashMap<>();
		for (ServerRagdoll ragdoll : List.copyOf(ragdolls)) {
			State state = state(ragdoll);
			LivingEntity entity = ragdoll.entity;
			if (ragdoll.living) {
				if (!entity.isAlive() || entity.isRemoved() || entity.level() != level) {
					ending.add(ragdoll);
					continue;
				}
				// The mob's hitbox goes where its body lies, so it can be hit there and its name tag follows.
				Vec3 feet = standingPlace(entity, ragdoll.feet());
				if (!(entity instanceof Player)) {
					entity.setPos(feet.x, feet.y, feet.z);
				}
				entity.setDeltaMovement(Vec3.ZERO);
				boolean settled = ragdoll.stillTicks >= STAND_AFTER_STILL && ragdoll.age >= MIN_LIMP_TICKS;
				// A player stands when they ask (once settled); a mob, and a player knocked limp by a hit, stand on their own.
				boolean player = entity instanceof Player;
				if (settled && (!player || state.wantsUp || ragdoll.age > 20 * 8)) {
					ending.add(ragdoll);
					continue;
				}
			} else if (PlayerCorpses.of(ragdoll) != null) {
				// A corpse with a player's items lasts its own time, whatever Ragdoll Deaths' lifetimes say; safe in lava.
				if (PlayerCorpses.tick(PlayerCorpses.of(ragdoll))) {
					ending.add(ragdoll);
					continue;
				}
			} else if (com.frostfleee.lib.server.Corpses.expired(ragdoll, com.frostfleee.lib.core.DeathSettings.get())) {
				// Ragdoll Deaths' Body Lifetime, Player Body Until Respawn and Sink in Lava.
				ending.add(ragdoll);
				continue;
			}
			// Who holds it: everyone near hears when that changes (picked up, let go, or dropped by walking away).
			int[] holders = ragdoll.holders();
			if (!java.util.Arrays.equals(holders, state.toldHolders)) {
				state.toldHolders = holders;
				byte[] message = held(ragdoll, holders);
				for (ServerPlayer player : state.told) {
					send(player, message);
				}
			}
			// A corpse that came apart (a skeleton landing), or lost a part for good: each part is on its own from now on.
			if (!ragdoll.living) {
				int[] pieces = ragdoll.pieces();
				if (!java.util.Arrays.equals(pieces, state.toldPieces)) {
					state.toldPieces = pieces;
					byte[] message = RagdollMessages.apart(ragdoll.entityId, pieces);
					for (ServerPlayer player : state.told) {
						send(player, message);
					}
				}
			}
			// A corpse lit or put out: everyone told of it hears (a dead player watching it gets no entity data).
			PlayerCorpses.Corpse burnt = PlayerCorpses.of(ragdoll);
			if (burnt != null && burnt.burning != burnt.toldBurning) {
				for (ServerPlayer player : state.told) {
					send(player, PlayerCorpses.message(burnt, player));
				}
				burnt.toldBurning = burnt.burning;
			}
			followDrops(ragdoll, state);
			if (!ragdoll.asleep() || ragdoll.age <= 2) {
				// Players who came near since it started hear of it now; everyone near gets its pose.
				for (ServerPlayer player : level.players()) {
					boolean near = ragdoll.distanceToSqr(player.position()) < SYNC_DISTANCE * SYNC_DISTANCE;
					if (!near || !MODDED.contains(player.getUUID())) {
						continue;
					}
					if (state.told.add(player)) {
						PlayerCorpses.Corpse corpse = PlayerCorpses.of(ragdoll);
						if (corpse != null) {
							send(player, PlayerCorpses.message(corpse, player));
						}
						send(player, RagdollMessages.start(ragdoll.entityId, ragdoll.living, ragdoll.keys, ragdoll.pose()));
						if (state.toldPieces != null) {
							send(player, RagdollMessages.apart(ragdoll.entityId, state.toldPieces));
						}
						if (state.toldHolders != null) {
							send(player, held(ragdoll, state.toldHolders));
						}
					} else {
						moved.computeIfAbsent(player, p -> new ArrayList<>()).add(ragdoll);
					}
				}
			}
		}
		for (ServerRagdoll ragdoll : ending) {
			ServerRagdolls.end(ragdoll);
		}
		for (Map.Entry<ServerPlayer, List<ServerRagdoll>> entry : moved.entrySet()) {
			List<ServerRagdoll> list = entry.getValue();
			int[] ids = new int[list.size()];
			float[][] poses = new float[list.size()][];
			for (int i = 0; i < ids.length; i++) {
				ids[i] = list.get(i).entityId;
				poses[i] = list.get(i).pose();
			}
			send(entry.getKey(), RagdollMessages.poses(ids, poses));
		}
	}

	// ---- drops -----------------------------------------------------------------------------------------------------

	/** The items and experience the mob just dropped ride its body until it settles. */
	private static void catchDrops(ServerRagdoll ragdoll, State state) {
		// Where it died; a dead body started some other way than by a death (the server test does) has no such place.
		Vec3 at = state.diedAt != null ? state.diedAt : ragdoll.entity.position();
		AABB around = new AABB(at.x - 1.5, at.y - 1.5, at.z - 1.5, at.x + 1.5, at.y + 3.0, at.z + 1.5);
		for (Entity drop : ragdoll.entity.level().getEntities((Entity) null, around, e -> e instanceof ItemEntity || e instanceof ExperienceOrb)) {
			if (drop.tickCount <= 1 && !state.drops.contains(drop)) {
				state.drops.add(drop);
				if (drop instanceof ItemEntity item) {
					item.setPickUpDelay(DROPS_MAX_TICKS + 20);
				}
			}
		}
	}

	private static void followDrops(ServerRagdoll ragdoll, State state) {
		if (!ragdoll.living && ragdoll.age < 25) {
			// Experience comes a moment after the items, when the dead mob is removed.
			catchDrops(ragdoll, state);
		}
		if (state.drops.isEmpty()) {
			return;
		}
		if (ragdoll.stillTicks >= 10 || ragdoll.age > DROPS_MAX_TICKS) {
			releaseDrops(ragdoll, state);
			return;
		}
		Vec3 torso = ragdoll.torso();
		for (Entity drop : state.drops) {
			if (!drop.isRemoved()) {
				drop.setPos(torso.x, torso.y, torso.z);
				drop.setDeltaMovement(Vec3.ZERO);
			}
		}
	}

	private static void releaseDrops(ServerRagdoll ragdoll, State state) {
		if (!state.drops.isEmpty()) {
			note("released " + ragdoll.entityId);
		}
		Vec3 torso = ragdoll.torso();
		for (Entity drop : state.drops) {
			if (drop.isRemoved()) {
				continue;
			}
			drop.setPos(torso.x, torso.y + 0.2, torso.z);
			drop.setDeltaMovement((Math.random() - 0.5) * 0.15, 0.2, (Math.random() - 0.5) * 0.15);
			if (drop instanceof ItemEntity item) {
				item.setPickUpDelay(10);
			}
		}
		state.drops.clear();
	}

	// ---- players ---------------------------------------------------------------------------------------------------

	/** A message from a player's client. Runs on the server thread. */
	public static void onMessage(ServerPlayer player, byte[] message) {
		try {
			DataInputStream in = RagdollMessages.read(message);
			switch (in.readByte()) {
				case RagdollMessages.HELLO -> {
					if (in.readInt() == RagdollMessages.VERSION) {
						MODDED.add(player.getUUID());
						send(player, RagdollMessages.rules(rules()));
					}
				}
				case RagdollMessages.TOGGLE -> toggle(player);
				case RagdollMessages.GRAB -> {
					int id = in.readInt();
					int body = in.readUnsignedShort();
					float distance = in.readFloat();
					grab(player, id, body, distance);
				}
				case RagdollMessages.PUSH -> {
					int id = in.readInt();
					int body = in.readUnsignedShort();
					push(player, id, body, in.readFloat(), in.readFloat(), in.readFloat());
				}
				case RagdollMessages.LOOT -> PlayerCorpses.loot(player, in.readInt());
				case RagdollMessages.DROP -> {
					for (ServerRagdoll ragdoll : ServerRagdolls.in(player.level())) {
						ServerRagdolls.drop(ragdoll, player);
					}
				}
				default -> {
				}
			}
		} catch (IOException | RuntimeException e) {
			LOGGER.warn("A bad Ragdoll Stuff message from {}: {}", player.getName().getString(), e.toString());
		}
	}

	/** The ragdoll key: go limp, or (once the body has settled) get back up. */
	private static void toggle(ServerPlayer player) {
		StuffConfig config = StuffConfig.get();
		ServerRagdoll ragdoll = ServerRagdolls.of(player);
		if (ragdoll != null) {
			if (ragdoll.living) {
				state(ragdoll).wantsUp = true;
			}
			return;
		}
		if (config.players && player.isAlive()) {
			goLimp(player, null);
		}
	}

	/**
	 * How far past a player's reach for mobs (their entity interaction range) a body they hold or push may be, for lag;
	 * the client checks the reach itself more closely. Never less than 8 blocks in all.
	 */
	private static final double HANDLE_SLACK = 2.0;

	/**
	 * The body with this id that the player may handle: not their own, and within reach. Body Interactions decides, by
	 * this mod's setting for a living ragdoll and by Ragdoll Deaths' for a corpse.
	 */
	private static ServerRagdoll handled(ServerPlayer player, int entityId, int body) {
		if (player.isSpectator()) {
			return null;
		}
		for (ServerRagdoll ragdoll : ServerRagdolls.in(player.level())) {
			if (ragdoll.entityId == entityId && ragdoll.entity != player && body >= 0 && body < ragdoll.bodies.length && !ragdoll.bodies[body].gone) {
				if (!(ragdoll.living ? StuffConfig.get().bodyInteractions : com.frostfleee.lib.core.DeathSettings.get().bodyInteractions)) {
					return null;
				}
				var b = ragdoll.bodies[body];
				double reach = Math.max(8.0, ServerRagdolls.reach(player) + HANDLE_SLACK);
				return player.getEyePosition().distanceToSqr(b.x, b.y, b.z) < reach * reach ? ragdoll : null;
			}
		}
		return null;
	}

	/** The rules that each modded client is told (see RagdollMessages.Rules). */
	private static RagdollMessages.Rules rules() {
		// The corpses follow the server's Ragdoll Deaths settings, and so do the arrows in them.
		com.frostfleee.lib.core.RagdollConfig deaths = deathBodiesAvailable() && com.frostfleee.lib.core.DeathSettings.available()
				? com.frostfleee.lib.core.DeathSettings.get() : null;
		return new RagdollMessages.Rules(StuffConfig.get().carryOthersCorpses, deaths == null ? null : (Boolean) deaths.arrowSync,
				deaths == null ? null : (Boolean) deaths.nailsBodies());
	}

	/** The rules each modded player was last told. */
	private static RagdollMessages.Rules toldRules;

	/** The settings changed (in the game's settings screen, on a server only by a restart): every modded player is told. */
	private static void tellRulesIfChanged(ServerLevel level) {
		if (level != level.getServer().overworld() || level.getGameTime() % 20 != 0) {
			return;
		}
		RagdollMessages.Rules now = rules();
		if (now.equals(toldRules)) {
			return;
		}
		toldRules = now;
		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
			if (MODDED.contains(player.getUUID())) {
				send(player, RagdollMessages.rules(now));
			}
		}
	}

	/**
	 * Whose corpse this is, if a player's: a corpse with items (its owner), or a dead player's own body. Null for a mob's
	 * corpse and for anyone alive (a living ragdoll).
	 */
	static java.util.UUID corpseOwner(ServerRagdoll ragdoll) {
		PlayerCorpses.Corpse corpse = PlayerCorpses.of(ragdoll);
		if (corpse != null) {
			return corpse.owner;
		}
		return !ragdoll.living && ragdoll.entity instanceof Player dead ? dead.getUUID() : null;
	}

	/** Carry Others' Corpses: whether this player may hold this body (off: another player's corpse is not theirs to hold). */
	static boolean mayCarry(Player player, ServerRagdoll ragdoll) {
		return mayCarry(player.getUUID(), ragdoll);
	}

	/** The same, by the player's UUID (public for the self-test, which asks it for a player who is not there). */
	public static boolean mayCarry(java.util.UUID player, ServerRagdoll ragdoll) {
		java.util.UUID owner = corpseOwner(ragdoll);
		return owner == null || owner.equals(player) || StuffConfig.get().carryOthersCorpses;
	}

	/** Left mouse button held on a body: the player holds it by that part, unless someone else already does (a part that came off has a holder of its own). */
	private static void grab(ServerPlayer player, int entityId, int body, float distance) {
		ServerRagdoll ragdoll = handled(player, entityId, body);
		if (ragdoll != null && mayCarry(player, ragdoll)) {
			for (ServerRagdoll other : ServerRagdolls.in(player.level())) {
				if (other != ragdoll) {
					ServerRagdolls.drop(other, player);
				}
			}
			ServerRagdolls.hold(ragdoll, player, body, distance);
		}
	}

	/** Right mouse button on a body: that part is shoved the way the player looks. Not a body someone else holds. */
	private static void push(ServerPlayer player, int entityId, int body, float dx, float dy, float dz) {
		ServerRagdoll ragdoll = handled(player, entityId, body);
		double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
		Player holder = ragdoll == null ? null : ragdoll.holderOf(body);
		if (ragdoll == null || holder != null && holder != player || !(length > 0.5 && length < 1.5)) {
			return;
		}
		// The body is lifted a little and sent the way the player looks; the part pushed takes a hit on top, so the body
		// turns and tumbles. Parts that came off stay where they lie. The same shove as on a body a client runs.
		ragdoll.shove(body, dx / length, dy / length, dz / length);
		ragdoll.stillTicks = 0;
	}

	/** A player left: forget them, and let go of anything they held. */
	public static void onLeave(ServerPlayer player) {
		MODDED.remove(player.getUUID());
		// Their corpses with items go with them, and come back when they do.
		PlayerCorpses.ownerLeft(player);
		for (ServerRagdoll ragdoll : List.copyOf(ServerRagdolls.in(player.level()))) {
			state(ragdoll).told.remove(player);
			ServerRagdolls.drop(ragdoll, player);
			if (ragdoll.entity == player && PlayerCorpses.of(ragdoll) == null) {
				ServerRagdolls.end(ragdoll);
			}
		}
	}

	public static void onLevelUnload(ServerLevel level) {
		ServerRagdolls.clear(level);
	}

	public static void onServerStop() {
		toldRules = null;
		// Saved first, and forgotten: ending their bodies below must not drop what they hold.
		PlayerCorpses.stop();
		CorpseFishing.clear();
		ServerRagdolls.clearAll();
		MODDED.clear();
	}

	private static void send(ServerPlayer player, byte[] message) {
		if (sender != null && !player.hasDisconnected()) {
			sender.accept(player, message);
		}
	}
}
