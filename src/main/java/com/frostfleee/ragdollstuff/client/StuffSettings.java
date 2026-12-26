package com.frostfleee.ragdollstuff.client;

import com.frostfleee.lib.client.Compat;
import com.frostfleee.lib.client.OreSettings;
import com.frostfleee.lib.client.RagdollSettings;
import com.frostfleee.lib.client.SettingKeys;
import com.frostfleee.lib.client.SettingsTabs;
import com.frostfleee.lib.core.RagdollConfig;
import com.frostfleee.ragdollstuff.RagdollStuff;
import com.frostfleee.ragdollstuff.StuffConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

/**
 * Ragdoll Stuff's part of the settings screen (see RagdollSettings): who goes ragdoll while alive, and players' corpses.
 * They are the settings of the worlds you play yourself; a server keeps its own in its config folder.
 */
public final class StuffSettings implements RagdollSettings.Part {
	private static final String KEY = "ragdollstuff.config.";
	private static final int LIST_WIDTH = 310;

	private final StuffConfig draft;

	private StuffSettings(StuffConfig draft) {
		this.draft = draft;
	}

	static void register() {
		RagdollSettings.add(1, () -> new StuffSettings(StuffConfig.get().copy()), () -> new StuffSettings(new StuffConfig()));
	}

	/** Lists this mod's own keys in the screen, and adds one for each switch it shows, once the first two are made. */
	static void addKeys() {
		SettingKeys.actions(StuffClient.ragdollKey, CorpseClient.lootKey);
		// Asked anew: the answer is only kept once the game runs.
		if (com.frostfleee.lib.Lib.isModLoaded("ragdolldeaths")) {
			SettingKeys.add(StuffClient.ragdollKey, true, KEY, "lootablePlayerCorpses", "lootOthersCorpses", "carryOthersCorpses", "fishableCorpses");
		} else {
			SettingKeys.add(StuffClient.ragdollKey, false, KEY, "bodyInteractions", "bodyInteractionsGuide", "bodyInteractionsOutline", "fightThroughBodies");
		}
		SettingKeys.add(StuffClient.ragdollKey, true, KEY, "livingRagdolls", "players", "allMobs");
	}

	@Override
	public void addTabs(SettingsTabs tabs) {
		StuffConfig c = draft;
		// With Ragdoll Deaths these are its switches, which set these too.
		for (OptionInstance<Boolean> option : java.util.Arrays.asList(
				tabs.join("bodyInteractions", KEY + "bodyInteractions.tooltip", v -> c.bodyInteractions = v) ? null
						: toggle("bodyInteractions", c.bodyInteractions, v -> c.bodyInteractions = v),
				tabs.join("bodyInteractionsGuide", KEY + "bodyInteractionsGuide.tooltip", v -> c.bodyInteractionsGuide = v) ? null
						: toggle("bodyInteractionsGuide", c.bodyInteractionsGuide, v -> c.bodyInteractionsGuide = v),
				tabs.join("bodyInteractionsOutline", KEY + "bodyInteractionsOutline.tooltip", v -> c.bodyInteractionsOutline = v) ? null
						: toggle("bodyInteractionsOutline", c.bodyInteractionsOutline, v -> c.bodyInteractionsOutline = v),
				tabs.join("fightThroughBodies", KEY + "fightThroughBodies.tooltip", v -> c.fightThroughBodies = v) ? null
						: toggle("fightThroughBodies", c.fightThroughBodies, v -> c.fightThroughBodies = v))) {
			if (option != null) {
				tabs.tab(SettingsTabs.INTERACTIONS, SettingsTabs.interactions(), "hand", SettingsTabs.BODIES, option);
			}
		}

		// Only Ragdoll Deaths makes corpses. These are the server's switches, kept by whoever hosts the world.
		if (RagdollStuff.deathBodiesAvailable()) {
			tabs.tab(130, section("section.corpses"), "chest", SettingsTabs.BODIES,
					toggle("lootablePlayerCorpses", c.lootablePlayerCorpses, v -> c.lootablePlayerCorpses = v),
					toggle("lootOthersCorpses", c.lootOthersCorpses, v -> c.lootOthersCorpses = v),
					toggle("carryOthersCorpses", c.carryOthersCorpses, v -> c.carryOthersCorpses = v),
					toggle("fishableCorpses", c.fishableCorpses, v -> c.fishableCorpses = v));
		}

		tabs.tab(200, section("section.living"), "heart", SettingsTabs.LIVING,
				toggle("livingRagdolls", c.livingRagdolls, v -> c.livingRagdolls = v),
				slider("hitShare", 5, 100, (int) Math.round(c.hitShare * 100.0), v -> Component.literal(v + "%"), v -> c.hitShare = v / 100.0),
				slider("fallBlocks", 3, 64, c.fallBlocks, v -> Component.translatable(KEY + "blocks", v), v -> c.fallBlocks = v),
				toggle("players", c.players, v -> c.players = v),
				toggle("allMobs", c.allMobs, v -> c.allMobs = v));

		// The mobs that never go ragdoll: with Ragdoll Deaths, a second choice in its grid.
		tabs.tab(tabs.alone() ? 210 : SettingsTabs.MOBS, section("disabledMobs"), "mobs", SettingsTabs.LIVING,
				idList("disabledMobs", c.disabledMobs, ids -> c.disabledMobs = ids));
	}

	@Override
	public void save() {
		StuffConfig.save(draft);
	}

	private static Component section(String name) {
		return Component.translatable(KEY + name);
	}

	private EditBox idList(String name, List<String> ids, Consumer<List<String>> setter) {
		EditBox box = new EditBox(net.minecraft.client.Minecraft.getInstance().font, 0, 0, LIST_WIDTH, 20, Component.translatable(KEY + name));
		box.setMaxLength(4096);
		box.setValue(String.join(", ", ids));
		box.setHint(Component.translatable(KEY + name + ".hint"));
		box.setTooltip(Tooltip.create(Component.translatable(KEY + name + ".tooltip")));
		box.setResponder(text -> setter.accept(new ArrayList<>(RagdollConfig.splitIds(text))));
		// Shown in the settings screen as a grid of every mob, each with its two choices.
		OreSettings.mobGrid(box, Component.translatable(KEY + name + ".in"), Component.translatable(KEY + name + ".out"),
				Component.translatable("frostfleeelib.settings.choice.alive"));
		return box;
	}

	private static OptionInstance<Boolean> toggle(String name, boolean value, Consumer<Boolean> setter) {
		return OptionInstance.createBoolean(KEY + name, OptionInstance.cachedConstantTooltip(Component.translatable(KEY + name + ".tooltip")), value, setter::accept);
	}

	private static OptionInstance<Integer> slider(String name, int min, int max, int value, IntFunction<Component> label, IntConsumer setter) {
		return new OptionInstance<>(
				KEY + name,
				OptionInstance.cachedConstantTooltip(Component.translatable(KEY + name + ".tooltip")),
				(caption, v) -> Options.genericValueLabel(caption, label.apply(v)),
				Compat.intRange(min, max),
				Math.max(min, Math.min(value, max)),
				setter::accept);
	}
}
