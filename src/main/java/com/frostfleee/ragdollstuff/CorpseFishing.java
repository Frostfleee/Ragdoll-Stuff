package com.frostfleee.ragdollstuff;

import com.frostfleee.lib.physics.Body;
import com.frostfleee.lib.server.ServerRagdoll;
import com.frostfleee.lib.server.ServerRagdolls;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.phys.Vec3;

/**
 * Fishable Corpses: a fishing rod's hook catches on any corpse the server runs (a mob's or a player's) and rides on the
 * part it caught; reeling in pulls the body to the player as the game pulls a hooked mob, the part caught first. With
 * Carry Others' Corpses off, another player's corpse is not caught.
 */
public final class CorpseFishing {
	/** How far outside a part's box the hook still catches on it. */
	private static final double CATCH_MARGIN = 0.15;
	/** Points along the hook's move in a tick tested for a catch (a cast hook moves fast). */
	private static final int CATCH_SAMPLES = 4;
	/** The game pulls a hooked mob by a tenth of the way to the player per tick: in blocks per second, twice the way. */
	private static final double PULL = 2.0;
	/** The part caught gets this much of the pull again on top, so it comes first. */
	private static final double PART_LEAD = 0.5;
	/** A little up, so the body comes off the ground. */
	private static final double PULL_LIFT = 2.0;
	/** The most speed a pull gives, in blocks per second. */
	private static final double MOST_PULL = 25.0;
	/** What reeling in a body costs the rod: what a hooked mob costs it. */
	private static final int ROD_DAMAGE = 5;

	/** A hook caught on a body, by part. */
	private record Caught(ServerRagdoll ragdoll, int part) {
	}

	private static final Map<FishingHook, Caught> CAUGHT = new WeakHashMap<>();

	private CorpseFishing() {
	}

	/** After the hook's own tick: a hook still in flight that touches a corpse part catches on it. */
	public static void afterTick(FishingHook hook) {
		if (!(hook.level() instanceof ServerLevel level) || hook.isRemoved() || CAUGHT.containsKey(hook) || hook.getHookedIn() != null
				|| !StuffConfig.get().fishableCorpses) {
			return;
		}
		Player owner = hook.getPlayerOwner();
		if (owner == null) {
			return;
		}
		Vec3 from = new Vec3(hook.xo, hook.yo, hook.zo);
		Vec3 to = hook.position();
		for (ServerRagdoll ragdoll : ServerRagdolls.in(level)) {
			if (ragdoll.living || ragdoll.ended || !RagdollStuff.mayCarry(owner, ragdoll)) {
				continue;
			}
			for (int i = 0; i < ragdoll.bodies.length; i++) {
				for (int s = 1; s <= CATCH_SAMPLES; s++) {
					if (inside(ragdoll.bodies[i], from.lerp(to, s / (double) CATCH_SAMPLES), CATCH_MARGIN)) {
						CAUGHT.put(hook, new Caught(ragdoll, i));
						// Rides on the part from now on (see ride): no gravity of its own, which its clients see too.
						hook.setNoGravity(true);
						ride(hook, ragdoll.bodies[i]);
						return;
					}
				}
			}
		}
	}

	/**
	 * Instead of the hook's own tick while it is caught on a body: it stays on the part. Returns false when it is not (or
	 * no longer) caught, and the hook ticks as usual.
	 */
	public static boolean tickCaught(FishingHook hook) {
		Caught caught = CAUGHT.get(hook);
		if (caught == null) {
			return false;
		}
		if (caught.ragdoll().ended || !StuffConfig.get().fishableCorpses) {
			// The body is gone (or fishing it was turned off): the hook falls as usual.
			CAUGHT.remove(hook);
			hook.setNoGravity(false);
			return false;
		}
		ride(hook, caught.ragdoll().bodies[caught.part()]);
		return true;
	}

	/** The hook at the part, moving as it moves (its clients carry it on between the server's updates). */
	private static void ride(FishingHook hook, Body part) {
		hook.setPos(part.x, part.y, part.z);
		hook.setDeltaMovement(part.vx / 20.0, part.vy / 20.0, part.vz / 20.0);
	}

	/**
	 * The player reels in: a hook caught on a body pulls it to them and goes, and the rod takes what a hooked mob costs
	 * it. Returns that cost, or -1 when the hook is caught on no body (the game reels in as usual).
	 */
	public static int reelIn(FishingHook hook) {
		Caught caught = CAUGHT.remove(hook);
		if (caught == null) {
			return -1;
		}
		Player owner = hook.getPlayerOwner();
		ServerRagdoll ragdoll = caught.ragdoll();
		if (owner != null && !ragdoll.ended) {
			Body part = ragdoll.bodies[caught.part()];
			double dx = (owner.getX() - part.x) * PULL;
			double dy = (owner.getY() - part.y) * PULL + PULL_LIFT;
			double dz = (owner.getZ() - part.z) * PULL;
			double speed = Math.sqrt(dx * dx + dy * dy + dz * dz);
			if (speed > MOST_PULL) {
				double scale = MOST_PULL / speed;
				dx *= scale;
				dy *= scale;
				dz *= scale;
			}
			part.vx += dx * PART_LEAD;
			part.vy += dy * PART_LEAD;
			part.vz += dz * PART_LEAD;
			ragdoll.push(dx, dy, dz);
			ragdoll.stillTicks = 0;
			pulls++;
		}
		hook.discard();
		return ROD_DAMAGE;
	}

	/** Whether a world point is inside a part's box (turned as the part is), grown by a margin. */
	static boolean inside(Body b, Vec3 point, double margin) {
		double px = point.x - b.x, py = point.y - b.y, pz = point.z - b.z;
		// Into the part's own frame: rotate by the conjugate of its turn.
		double qx = -b.qx, qy = -b.qy, qz = -b.qz, qw = b.qw;
		double tx = 2.0 * (qy * pz - qz * py), ty = 2.0 * (qz * px - qx * pz), tz = 2.0 * (qx * py - qy * px);
		double lx = px + qw * tx + (qy * tz - qz * ty);
		double ly = py + qw * ty + (qz * tx - qx * tz);
		double lz = pz + qw * tz + (qx * ty - qy * tx);
		return Math.abs(lx) <= b.hx + margin && Math.abs(ly) <= b.hy + margin && Math.abs(lz) <= b.hz + margin;
	}

	/** For the self-test: whether this hook is caught on a body, and how many bodies were reeled in so far. */
	public static boolean caught(FishingHook hook) {
		return CAUGHT.containsKey(hook);
	}

	public static int pulls;

	public static void clear() {
		CAUGHT.clear();
	}
}
