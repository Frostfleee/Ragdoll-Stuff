package com.frostfleee.ragdollstuff;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import net.minecraft.world.entity.Entity;

/**
 * Which mobs and players are limp right now. A limp mob thinks nothing and does not move by itself: its body moves it.
 * Nothing about it is saved with the mob, so a mob that is limp when its chunk unloads or the server stops is just a
 * mob again when it comes back.
 */
public final class Limp {
	private static final Set<Entity> ON_SERVER = Collections.newSetFromMap(new WeakHashMap<>());
	/** On a client: whether the server holds this entity limp (set by the client half). */
	public static Predicate<Entity> onClient = entity -> false;

	private Limp() {
	}

	public static boolean is(Entity entity) {
		return entity.level().isClientSide() ? onClient.test(entity) : ON_SERVER.contains(entity);
	}

	static void set(Entity entity, boolean limp) {
		if (limp) {
			ON_SERVER.add(entity);
		} else {
			ON_SERVER.remove(entity);
		}
	}
}
