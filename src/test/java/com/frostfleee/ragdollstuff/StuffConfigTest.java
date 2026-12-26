package com.frostfleee.ragdollstuff;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The settings: who gets bodies, values kept in range, and the file read back. */
class StuffConfigTest {
	@Test
	void theSwitchesDecideWhoGetsBodies() {
		StuffConfig config = new StuffConfig();
		assertTrue(config.allows("minecraft:zombie", false));
		assertTrue(config.allows("minecraft:player", true));
		config.disabledMobs = List.of("minecraft:pig");
		assertFalse(config.allows("minecraft:pig", false));
		assertTrue(config.allows("minecraft:cow", false));
		config.allMobs = false;
		assertFalse(config.allows("minecraft:cow", false), "All Mobs off: no mob gets a body");
		assertTrue(config.allows("minecraft:player", true), "All Mobs off keeps player physics");
		config.players = false;
		assertFalse(config.allows("minecraft:player", true));
	}

	@Test
	void valuesAreKeptInRange() {
		StuffConfig config = new StuffConfig();
		config.hitShare = Double.NaN;
		config.fallBlocks = 1;
		config.disabledMobs = new java.util.ArrayList<>(java.util.Arrays.asList(" Zombie ", "", null, "othermod:Blob"));
		config.sanitize();
		assertEquals(0.4, config.hitShare);
		assertEquals(3, config.fallBlocks);
		assertEquals(List.of("minecraft:zombie", "othermod:blob"), config.disabledMobs);
	}

	@Test
	void theFileIsWrittenAndReadBack() throws Exception {
		Path folder = Files.createTempDirectory("ragdollstuff-test");
		StuffConfig.setDirectory(folder);
		StuffConfig config = new StuffConfig();
		config.allMobs = false;
		config.disabledMobs = new java.util.ArrayList<>(List.of("minecraft:pig"));
		StuffConfig.save(config);
		StuffConfig.load();
		assertFalse(StuffConfig.get().allMobs);
		assertEquals(List.of("minecraft:pig"), StuffConfig.get().disabledMobs);
		// A broken file falls back to the defaults and is not overwritten.
		Files.writeString(folder.resolve("ragdollstuff.json"), "{ not json");
		StuffConfig.load();
		assertTrue(StuffConfig.get().allMobs);
		assertEquals("{ not json", Files.readString(folder.resolve("ragdollstuff.json")));
	}

	@Test
	void theCorpseSwitchesDefaultAndAreReadBack() throws Exception {
		StuffConfig defaults = new StuffConfig();
		assertTrue(defaults.lootablePlayerCorpses);
		assertFalse(defaults.lootOthersCorpses, "a corpse is its owner's to loot by default");
		assertTrue(defaults.carryOthersCorpses);
		assertTrue(defaults.fishableCorpses);
		Path folder = Files.createTempDirectory("ragdollstuff-test");
		StuffConfig.setDirectory(folder);
		StuffConfig config = new StuffConfig();
		config.carryOthersCorpses = false;
		config.fishableCorpses = false;
		StuffConfig.save(config);
		StuffConfig.load();
		assertFalse(StuffConfig.get().carryOthersCorpses);
		assertFalse(StuffConfig.get().fishableCorpses);
		assertFalse(StuffConfig.get().copy().carryOthersCorpses, "the settings screen's copy keeps them");
		// A file from before these switches gets their defaults.
		Files.writeString(folder.resolve("ragdollstuff.json"), "{ \"allMobs\": true }");
		StuffConfig.load();
		assertTrue(StuffConfig.get().carryOthersCorpses);
		assertTrue(StuffConfig.get().fishableCorpses);
	}

	@Test
	void theSulfurCubeIsOffByDefaultAndAddedToOldFilesOnce() throws Exception {
		assertFalse(new StuffConfig().allows("minecraft:sulfur_cube", false), "off by default");
		assertTrue(new StuffConfig().allows("minecraft:zombie", false));
		Path folder = Files.createTempDirectory("ragdollstuff-test");
		StuffConfig.setDirectory(folder);
		// A file from before the setting had a version: the sulfur cube is added to what it turned off.
		Files.writeString(folder.resolve("ragdollstuff.json"), "{ \"disabledMobs\": [\"minecraft:pig\"] }");
		StuffConfig.load();
		assertEquals(List.of("minecraft:pig", "minecraft:sulfur_cube"), StuffConfig.get().disabledMobs);
		// Turned back on by the player: it stays on (the file has the version now).
		StuffConfig turnedOn = StuffConfig.get().copy();
		turnedOn.disabledMobs = new java.util.ArrayList<>(List.of("minecraft:pig"));
		StuffConfig.save(turnedOn);
		StuffConfig.load();
		assertEquals(List.of("minecraft:pig"), StuffConfig.get().disabledMobs);
	}

	@Test
	void theOldHoldAndPushKeyIsReadAsBodyInteractions() throws Exception {
		Path folder = Files.createTempDirectory("ragdollstuff-test");
		StuffConfig.setDirectory(folder);
		// A file written before the setting was renamed: Hold and Push Bodies off.
		Files.writeString(folder.resolve("ragdollstuff.json"), "{ \"handleBodies\": false, \"allMobs\": true }");
		StuffConfig.load();
		assertFalse(StuffConfig.get().bodyInteractions, "the old key is still read");
		assertTrue(StuffConfig.get().bodyInteractionsGuide, "the guide is on by default");
		assertTrue(StuffConfig.get().bodyInteractionsOutline, "the outline is on by default");
		String saved = Files.readString(folder.resolve("ragdollstuff.json"));
		assertTrue(saved.contains("\"bodyInteractions\": false"), saved);
		assertFalse(saved.contains("handleBodies"), "it is saved under the new name: " + saved);
	}

	@Test
	void thePlayerCorpseIsNoMobToSwitchOff() {
		StuffConfig config = new StuffConfig();
		config.disabledMobs = new java.util.ArrayList<>(java.util.List.of("zombie", "RagdollStuff:player_corpse"));
		config.sanitize();
		assertEquals(java.util.List.of("minecraft:zombie"), config.disabledMobs);
	}
}
