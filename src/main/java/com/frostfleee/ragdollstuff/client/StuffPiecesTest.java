package com.frostfleee.ragdollstuff.client;

import com.frostfleee.lib.client.BodyHandling;
import com.frostfleee.lib.client.ConfigStore;
import com.frostfleee.lib.client.RemoteRagdolls;
import com.frostfleee.lib.net.RagdollMessages;
import com.frostfleee.lib.physics.Body;
import com.frostfleee.lib.server.ServerRagdoll;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.phys.Vec3;

/**
 * Part of the self-test (its steps wait while this runs): corpses the server runs that came apart are handled piece by
 * piece. A zombie killed with Dismemberment on, a skeleton, a blaze and a breeze, their torsos put 40 blocks away: each
 * piece left is looked at, held and lifted by this player with the mouse button. This client must know which parts are
 * still joined, only that piece may be outlined and only it may move on the server, and at the end of their time every
 * piece leaves a puff of its own.
 */
final class StuffPiecesTest {
	private static final String[] KINDS = com.frostfleee.lib.client.SelfTest.inGame("minecraft:breeze")
			? new String[] {"zombie", "skeleton", "blaze", "breeze"} : new String[] {"zombie", "skeleton", "blaze"};
	private static final int MOST_TICKS = 3000, MOST_WAIT = 100;
	private static final double Y = 240.0;

	static final List<String> wrong = new ArrayList<>();
	static String report = "not run";
	private static boolean done;

	private static int ticks, stage, inStage, at, held;
	private static final int[] ids = java.util.stream.IntStream.generate(() -> -1).limit(KINDS.length).toArray();
	private static final List<int[]> todo = new ArrayList<>();
	private static final int[] pieceCount = new int[KINDS.length];
	private static double[] hover;
	private static double[][] before;
	/** Where the parts were a tick ago, and for how many ticks no other piece of the corpse has moved. */
	private static double[][] lastTick;
	private static int stillFor;
	/** How long they must lie still before a piece is taken hold of, and how far they may then move, in blocks. */
	private static final int STILL_TICKS = 10;
	private static final double MAY_MOVE = 0.05;
	private static com.frostfleee.lib.core.RagdollConfig original;

	private StuffPiecesTest() {
	}

	static boolean passed() {
		return done && wrong.isEmpty();
	}

	private static void fail(String what) {
		wrong.add(what);
		StuffSelfTest.log("pieces: WRONG: " + what);
	}

	/** From the kill until the last piece is let go. */
	static boolean holding() {
		return !done && stage >= 2 && stage <= 6;
	}

	private static void next(int to) {
		stage = to;
		inStage = 0;
	}

	private static void tune(Consumer<com.frostfleee.lib.core.RagdollConfig> change) {
		com.frostfleee.lib.core.RagdollConfig config = ConfigStore.get().copy();
		change.accept(config);
		ConfigStore.save(config);
	}

	/** Once a step until it returns true. */
	static boolean tick(Minecraft minecraft, MinecraftServer server) {
		if (done) {
			return true;
		}
		if (++ticks > MOST_TICKS) {
			fail("took too long, at stage " + stage + " piece " + at);
			return finish(minecraft, server);
		}
		inStage++;
		if (hover != null) {
			minecraft.player.setPos(hover[0], hover[1], hover[2]);
			minecraft.player.setDeltaMovement(Vec3.ZERO);
		}
		switch (stage) {
			case 0 -> {
				original = ConfigStore.get().copy();
				tune(c -> {
					c.dismemberment = true;
					c.bodyLifetimeTicks = 12000;
				});
				StuffSelfTest.run(server, "gamemode creative @p", "fill -14 239 -4 14 239 14 minecraft:stone", "tp @p 0 240 0 0 0");
				next(1);
			}
			case 1 -> {
				if (inStage == 10) {
					for (int i = 0; i < KINDS.length; i++) {
						StuffSelfTest.run(server, String.format(Locale.ROOT, "summon minecraft:%s %.1f 240 12 {NoAI:1b,Tags:[\"rs_pieces\"],%s}", KINDS[i], -9.0 + i * 6.0,
								StuffSelfTest.uuidOf("rs_pieces_" + KINDS[i])));
					}
				} else if (inStage == 25) {
					for (int i = 0; i < KINDS.length; i++) {
						ids[i] = StuffSelfTest.id(server, "rs_pieces_" + KINDS[i]);
					}
					StuffSelfTest.run(server, "kill @e[tag=rs_pieces]");
					next(2);
				}
			}
			// Until they came apart on the server, and this client heard so.
			case 2 -> {
				boolean all = true;
				for (int id : ids) {
					int[] there = pieces(server, id);
					RemoteRagdolls.Remote remote = RemoteRagdolls.of(id);
					all &= there != null && count(there) > 1 && remote != null && Arrays.equals(there, remote.pieces());
				}
				if (all && inStage > 60 || inStage > 260) {
					for (int i = 0; i < KINDS.length; i++) {
						int[] there = pieces(server, ids[i]);
						RemoteRagdolls.Remote remote = RemoteRagdolls.of(ids[i]);
						if (there == null || count(there) < 2) {
							fail("the " + KINDS[i] + (there == null ? " has no corpse" : " did not come apart"));
						} else if (remote == null || !Arrays.equals(there, remote.pieces())) {
							fail("the " + KINDS[i] + "'s pieces are " + Arrays.toString(there) + " on the server, " + (remote == null ? "no body" : Arrays.toString(remote.pieces())) + " here");
						}
					}
					if (!wrong.isEmpty()) {
						return finish(minecraft, server);
					}
					// Each of these leaves a puff, also one that vanishes before the others: a torso may land in a lake of lava.
					for (int i = 0; i < ids.length; i++) {
						pieceCount[i] = count(pieces(server, ids[i]));
					}
					layOut(server);
					next(3);
				}
			}
			case 3 -> {
				if (inStage == 40) {
					next(4);
				}
			}
			case 4 -> {
				int id = ids[todo.get(at)[0]], piece = todo.get(at)[1];
				double[][] places = places(server, id);
				if (places == null) {
					fail(name(at) + ": its corpse is gone");
					return finish(minecraft, server);
				}
				double[] b = places[piece];
				if (hover == null || inStage <= 1) {
					hover = new double[] {b[0], b[1] + 2.2 - minecraft.player.getEyeHeight(), b[2] - 0.5};
					minecraft.player.setPos(hover[0], hover[1], hover[2]);
				}
				com.frostfleee.lib.client.SelfTest.face(minecraft, b[0], b[1], b[2]);
				int[] joined = pieces(server, id);
				int part = BodyHandling.targetPart();
				boolean aimed = BodyHandling.target() == id && part >= 0 && joined[part] == joined[piece];
				if (inStage == 4) {
					BodyHandling.clearOutlinedForTest();
				}
				// The piece let go before this one still tumbles for a while after it lands: how far the others move is measured
				// once they all lie still. (The torso, put off the platform, goes on falling.)
				boolean still = inStage > 1 && lastTick != null && lastTick.length == places.length;
				for (int i = 0; still && i < places.length; i++) {
					still = joined[i] == joined[piece] || joined[i] == joined[0] || distance(places[i], lastTick[i]) < 0.002;
				}
				stillFor = still ? stillFor + 1 : 0;
				lastTick = places;
				if (inStage > 6 && aimed && stillFor >= STILL_TICKS && BodyHandling.outlinedForTest(id) != null || inStage > MOST_WAIT) {
					if (stillFor < STILL_TICKS) {
						fail("the other pieces of " + name(at) + " never lay still");
					}
					if (!aimed) {
						fail(name(at) + " cannot be looked at (target " + BodyHandling.target() + " part " + part + ")");
						next(6);
						return false;
					}
					outlined(id, joined, piece, "looked at");
					before = places;
					minecraft.options.keyAttack.setDown(true);
					((com.frostfleee.lib.mixin.MinecraftInputInvoker) minecraft).frostfleeelib$startAttack();
					BodyHandling.clearOutlinedForTest();
					next(5);
				}
			}
			case 5 -> {
				int id = ids[todo.get(at)[0]], piece = todo.get(at)[1];
				if (inStage <= 16) {
					hover[1] += 0.1;
				}
				// Until the server, which may be behind, has carried it up.
				double[][] carried = places(server, id);
				if (inStage >= 16 && carried != null && distance(carried[piece], before[piece]) >= 0.5 && BodyHandling.outlinedForTest(id) != null || inStage > MOST_WAIT) {
					int[] joined = pieces(server, id);
					outlined(id, joined, piece, "held");
					java.util.UUID me = minecraft.player.getUUID();
					String holds = StuffSelfTest.onServer(server, () -> {
						ServerRagdoll body = StuffSelfTest.body(server, id);
						if (body == null) {
							return "no corpse";
						}
						for (int i = 0; i < body.bodies.length; i++) {
							boolean mine = body.holderOf(i) != null && body.holderOf(i).getUUID().equals(me);
							if (mine != (joined[i] == joined[piece])) {
								return "part " + i + (mine ? " held too" : " not held");
							}
						}
						return null;
					});
					if (holds != null) {
						fail(name(at) + " held: " + holds);
					}
					double[][] now = places(server, id);
					for (int i = 0; now != null && i < now.length; i++) {
						double far = distance(now[i], before[i]);
						if (i == piece && far < 0.5) {
							fail(String.format(Locale.ROOT, "%s held moved only %.2f blocks", name(at), far));
						} else if (joined[i] != joined[piece] && joined[i] != joined[0] && far > MAY_MOVE) {
							fail(String.format(Locale.ROOT, "%s held, and part %d moved %.2f blocks", name(at), i, far));
						}
					}
					held++;
					next(6);
				}
			}
			// Let go; the server must hear of it before the next one is taken.
			case 6 -> {
				if (inStage == 1) {
					minecraft.options.keyAttack.setDown(false);
				}
				int id = ids[todo.get(at)[0]];
				boolean free = StuffSelfTest.onServer(server, () -> {
					ServerRagdoll body = StuffSelfTest.body(server, id);
					return body == null || body.anyGrip() == null;
				});
				if (inStage > 2 && free || inStage > MOST_WAIT) {
					if (!free) {
						fail(name(at) + " was not let go");
					}
					at++;
					if (at < todo.size()) {
						next(4);
					} else {
						// Their time is up.
						tune(c -> c.bodyLifetimeTicks = 20);
						next(7);
					}
				}
			}
			case 7 -> {
				boolean over = true;
				for (int id : ids) {
					over &= RemoteRagdolls.of(id) == null || RemoteRagdolls.of(id).ended();
				}
				if (over && inStage > 20 || inStage > 200) {
					StringBuilder puffs = new StringBuilder();
					for (int i = 0; i < ids.length; i++) {
						int had = BodyHandling.puffsForTest(ids[i]);
						puffs.append(i == 0 ? "" : ", ").append(KINDS[i]).append(' ').append(had);
						if (had != pieceCount[i] || had < 3) {
							fail("the " + KINDS[i] + "'s corpse left " + had + " puffs for " + pieceCount[i] + " pieces");
						}
					}
					report = held + " pieces held each on its own, puffs: " + puffs;
					return finish(minecraft, server);
				}
			}
			default -> {
			}
		}
		return false;
	}

	private static boolean finish(Minecraft minecraft, MinecraftServer server) {
		minecraft.options.keyAttack.setDown(false);
		hover = null;
		ConfigStore.save(original);
		StuffSelfTest.run(server, "tp @p 0 201 0 0 0");
		StuffSelfTest.log("pieces: " + report + (wrong.isEmpty() ? "" : "; WRONG: " + wrong) + " (" + ticks + " ticks)");
		done = true;
		return true;
	}

	/** The torsos 40 blocks away (as if carried there), every other piece in a place of its own on the platform. */
	private static void layOut(MinecraftServer server) {
		for (int i = 0; i < ids.length; i++) {
			int row = i, id = ids[i];
			int[] joined = pieces(server, id);
			List<Integer> there = StuffSelfTest.onServer(server, () -> {
				List<Integer> out = new ArrayList<>();
				ServerRagdoll body = StuffSelfTest.body(server, id);
				int column = 0;
				for (int k = 0; body != null && k < joined.length; k++) {
					if (joined[k] != k) {
						continue;
					}
					Body b = body.bodies[k];
					if (k == 0) {
						move(body, joined, k, 40.0, 0.0, 0.0);
					} else {
						move(body, joined, k, -12.0 + (column % 12) * 2.0 - b.x, Y + 0.8 - b.y, row * 2.4 + (column / 12) * 1.2 - b.z);
						column++;
						out.add(k);
					}
				}
				return out;
			});
			for (int k : there) {
				todo.add(new int[] {i, k});
			}
		}
	}

	static void move(ServerRagdoll body, int[] joined, int piece, double dx, double dy, double dz) {
		for (int i = 0; i < joined.length; i++) {
			if (joined[i] == joined[piece]) {
				Body b = body.bodies[i];
				b.x += dx;
				b.y += dy;
				b.z += dz;
				b.vx = b.vy = b.vz = 0.0;
			}
		}
		body.push(0.0, 0.0, 0.0);
	}

	private static void outlined(int id, int[] joined, int piece, String when) {
		int[] parts = BodyHandling.outlinedForTest(id);
		boolean only = parts != null && parts.length > 0;
		for (int i = 0; parts != null && i < parts.length; i++) {
			only &= parts[i] >= 0 && joined[parts[i]] == joined[piece];
		}
		if (!only) {
			fail(name(at) + " " + when + ", but outlined were the parts " + Arrays.toString(parts));
		}
	}

	private static int[] pieces(MinecraftServer server, int id) {
		return StuffSelfTest.onServer(server, () -> {
			ServerRagdoll body = StuffSelfTest.body(server, id);
			return body == null ? null : body.pieces();
		});
	}

	private static double[][] places(MinecraftServer server, int id) {
		return StuffSelfTest.onServer(server, () -> {
			ServerRagdoll body = StuffSelfTest.body(server, id);
			return body == null ? null : Arrays.stream(body.bodies).map(b -> new double[] {b.x, b.y, b.z}).toArray(double[][]::new);
		});
	}

	private static double distance(double[] a, double[] b) {
		return Math.sqrt(Math.pow(a[0] - b[0], 2) + Math.pow(a[1] - b[1], 2) + Math.pow(a[2] - b[2], 2));
	}

	private static int count(int[] pieces) {
		return (int) Arrays.stream(pieces).filter(p -> p != RagdollMessages.GONE).distinct().count();
	}

	private static String name(int index) {
		return "the " + KINDS[todo.get(index)[0]] + "'s part " + todo.get(index)[1];
	}
}
