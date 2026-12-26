package com.frostfleee.ragdollstuff;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The server's settings for living ragdolls, in {@code config/ragdollstuff.json}. Death bodies (corpses) follow Ragdoll
 * Deaths' settings alone (see {@code com.frostfleee.lib.core.DeathSettings}). In single player the settings screen edits them; on a
 * server its owner edits the file, and the server reads it again when it starts.
 */
public final class StuffConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
	private static final String FILE_NAME = "ragdollstuff.json";

	/**
	 * Body Interactions: players can hold bodies (left mouse button), push them (right mouse button) and move a held body
	 * closer or further (scroll wheel). Saved as {@code bodyInteractions}; a file from before 1.0.0's release named it
	 * {@code handleBodies}, which is still read.
	 */
	@com.google.gson.annotations.SerializedName(value = "bodyInteractions", alternate = "handleBodies")
	public boolean bodyInteractions = true;
	/** Body Interactions Guide: this player sees the controls for handling a body by the crosshair. Only for this player's own screen. */
	public boolean bodyInteractionsGuide = true;
	/** Body Interactions Outline: this player sees the edge round the body looked at or held. Only for this player's own screen. */
	public boolean bodyInteractionsOutline = true;
	/** Fight Through Bodies: while this player fights, their mouse buttons go past limp bodies. Only for this player's own clicks. */
	public boolean fightThroughBodies = true;
	/** Living mobs and players go limp from a huge hit, an explosion or a long fall, then get back up. */
	public boolean livingRagdolls = true;
	/** A hit that takes at least this share of the mob's health makes it go limp (0.4 is 40%). */
	public double hitShare = 0.4;
	/** A fall of at least this many blocks that the mob survives makes it go limp. */
	public int fallBlocks = 8;
	/** Players can go ragdoll (from a hit, a fall or the ragdoll key). */
	public boolean players = true;
	/**
	 * Lootable Player Corpses: with keepInventory off, a dead player's items stay in their corpse, in the same slots, for
	 * 5 minutes (only with Ragdoll Deaths; see PlayerCorpses).
	 */
	public boolean lootablePlayerCorpses = true;
	/** Loot Others' Corpses: a player may loot a corpse that is not their own. */
	public boolean lootOthersCorpses = false;
	/** Carry Others' Corpses: a player may hold another player's corpse. Off: only its owner may. */
	public boolean carryOthersCorpses = true;
	/** Fishable Corpses: a fishing rod's hook catches on any corpse and reels it in. */
	public boolean fishableCorpses = true;
	/** Mobs can go ragdoll. Off leaves only player physics. */
	public boolean allMobs = true;
	/**
	 * Mobs that never go ragdoll, by id ({@code minecraft:zombie}, a mod's {@code mod_id:mob}). The sulfur cube is in it
	 * by default: minigames use it to hit hard, and a ragdoll would take it out of play.
	 */
	public List<String> disabledMobs = new ArrayList<>(DEFAULT_DISABLED);
	/** Which defaults this file has had (see {@link #upgrade}); a file from before this has none. */
	public int configVersion = VERSION;

	static final List<String> DEFAULT_DISABLED = List.of("minecraft:sulfur_cube");
	/** 2: the sulfur cube is off by default. */
	static final int VERSION = 2;

	private static volatile StuffConfig current = new StuffConfig();
	private static Path directory;

	public static StuffConfig get() {
		return current;
	}

	/** Whether this kind of mob (or a player) can go ragdoll. */
	public boolean allows(String id, boolean player) {
		if (player) {
			return players;
		}
		return allMobs && !disabledMobs.contains(id);
	}

	public static void setDirectory(Path configDirectory) {
		directory = configDirectory;
	}

	public static void load() {
		if (directory == null) {
			return;
		}
		Path path = directory.resolve(FILE_NAME);
		StuffConfig loaded = new StuffConfig();
		if (Files.exists(path)) {
			try {
				String text = Files.readString(path);
				StuffConfig read = GSON.fromJson(text, StuffConfig.class);
				if (read != null) {
					var json = com.google.gson.JsonParser.parseString(text);
					read.upgrade(json.isJsonObject() && json.getAsJsonObject().has("configVersion") ? read.configVersion : 1);
					loaded = read;
				}
			} catch (IOException | JsonParseException e) {
				RagdollStuff.LOGGER.warn("Could not read {}, using the defaults until it is fixed: {}", path, e.getMessage());
				current = new StuffConfig().sanitize();
				return;
			}
		}
		current = loaded.sanitize();
		save(current);
	}

	public static void save(StuffConfig config) {
		current = config.sanitize();
		if (directory == null) {
			return;
		}
		Path path = directory.resolve(FILE_NAME);
		try {
			Files.createDirectories(path.getParent());
			Files.writeString(path, GSON.toJson(current));
		} catch (IOException e) {
			RagdollStuff.LOGGER.warn("Could not write {}: {}", path, e.getMessage());
		}
	}

	/** A file written by an older version gets the defaults added since (once: it then has this version). */
	void upgrade(int from) {
		if (from < 2 && disabledMobs != null) {
			for (String id : DEFAULT_DISABLED) {
				if (!disabledMobs.contains(id)) {
					disabledMobs.add(id);
				}
			}
		}
		configVersion = VERSION;
	}

	public StuffConfig copy() {
		return GSON.fromJson(GSON.toJson(this), StuffConfig.class).sanitize();
	}

	StuffConfig sanitize() {
		hitShare = Math.max(0.05, Math.min(Double.isNaN(hitShare) ? 0.4 : hitShare, 1.0));
		fallBlocks = Math.max(3, Math.min(fallBlocks, 64));
		List<String> ids = new ArrayList<>();
		if (disabledMobs != null) {
			for (String id : disabledMobs) {
				if (id != null && !id.isBlank()) {
					String clean = id.trim().toLowerCase(Locale.ROOT);
					if (!clean.equals(com.frostfleee.lib.core.RagdollConfig.PLAYER_CORPSE)) {
						ids.add(clean.contains(":") ? clean : "minecraft:" + clean);
					}
				}
			}
		}
		disabledMobs = ids;
		return this;
	}
}
