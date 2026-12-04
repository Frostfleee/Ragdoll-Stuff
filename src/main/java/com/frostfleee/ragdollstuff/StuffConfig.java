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
 * Deaths' settings alone (owner, 2026-12-01; see {@code com.frostfleee.lib.core.DeathSettings}). In single player the settings screen edits them; on a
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
	/** Living mobs and players go limp from a huge hit, an explosion or a long fall, then get back up. */
	public boolean livingRagdolls = true;
	/** A hit that takes at least this share of the mob's health makes it go limp (0.4 is 40%). */
	public double hitShare = 0.4;
	/** A fall of at least this many blocks that the mob survives makes it go limp. */
	public int fallBlocks = 8;
	/** Players can go limp with the ragdoll key (R). */
	public boolean ragdollKey = true;
	/** Players can go ragdoll (from a hit, a fall or the ragdoll key). */
	public boolean players = true;
	/** Mobs can go ragdoll. Off leaves only player physics. */
	public boolean allMobs = true;
	/** Mobs that never go ragdoll, by id ({@code minecraft:zombie}). */
	public List<String> disabledMobs = new ArrayList<>();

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
				StuffConfig read = GSON.fromJson(Files.readString(path), StuffConfig.class);
				if (read != null) {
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
					ids.add(clean.contains(":") ? clean : "minecraft:" + clean);
				}
			}
		}
		disabledMobs = ids;
		return this;
	}
}
