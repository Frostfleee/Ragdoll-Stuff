package com.frostfleee.ragdollstuff;

import net.minecraft.network.syncher.EntityDataAccessor;

/** Adds one piece of synced entity data to a player corpse's entity, on the server and on a client. */
public interface CorpseData {
	<T> void define(EntityDataAccessor<T> key, T value);
}
