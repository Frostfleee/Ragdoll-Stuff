package com.frostfleee.ragdollstuff.client;

import com.frostfleee.lib.client.Compat;
import com.frostfleee.lib.core.RagdollConfig;
import com.frostfleee.ragdollstuff.StuffConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.layouts.LinearLayout;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/**
 * Ragdoll Stuff's settings: who goes ragdoll while alive, and the mobs that never do (a list of ids). Death bodies follow Ragdoll
 * Deaths' settings, not these. They are the settings of the worlds you
 * play yourself; a server keeps its own in its config folder.
 */
public final class StuffConfigScreen extends OptionsSubScreen {
	private static final String KEY = "ragdollstuff.config.";
	private static final int BUTTON_WIDTH = 150;
	private static final int LIST_WIDTH = 310;

	private final StuffConfig draft;

	public StuffConfigScreen(Screen parent) {
		this(parent, StuffConfig.get().copy());
	}

	private StuffConfigScreen(Screen parent, StuffConfig draft) {
		super(parent, Minecraft.getInstance().options, Component.translatable(KEY + "title"));
		this.draft = draft;
	}

	@Override
	protected void addOptions() {
		StuffConfig c = draft;
		Compat.addHeader(list, Component.translatable(KEY + "section.bodies"), font);
		list.addSmall(
				toggle("bodyInteractions", c.bodyInteractions, v -> c.bodyInteractions = v),
				toggle("bodyInteractionsGuide", c.bodyInteractionsGuide, v -> c.bodyInteractionsGuide = v),
				toggle("ragdollKey", c.ragdollKey, v -> c.ragdollKey = v));

		Compat.addHeader(list, Component.translatable(KEY + "section.living"), font);
		list.addSmall(
				toggle("livingRagdolls", c.livingRagdolls, v -> c.livingRagdolls = v),
				slider("hitShare", 5, 100, (int) Math.round(c.hitShare * 100.0), v -> Component.literal(v + "%"), v -> c.hitShare = v / 100.0),
				slider("fallBlocks", 3, 64, c.fallBlocks, v -> Component.translatable(KEY + "blocks", v), v -> c.fallBlocks = v));

		Compat.addHeader(list, Component.translatable(KEY + "section.who"), font);
		list.addSmall(
				toggle("players", c.players, v -> c.players = v),
				toggle("allMobs", c.allMobs, v -> c.allMobs = v));

		// Player Corpses (with Ragdoll Deaths): the server's switches, kept by whoever hosts the world.
		Compat.addHeader(list, Component.translatable(KEY + "section.corpses"), font);
		list.addSmall(
				toggle("lootablePlayerCorpses", c.lootablePlayerCorpses, v -> c.lootablePlayerCorpses = v),
				toggle("lootOthersCorpses", c.lootOthersCorpses, v -> c.lootOthersCorpses = v),
				toggle("carryOthersCorpses", c.carryOthersCorpses, v -> c.carryOthersCorpses = v),
				toggle("fishableCorpses", c.fishableCorpses, v -> c.fishableCorpses = v));

		// The mobs that never go ragdoll, by id: one field (any mod's mobs too) instead of a switch for each.
		Compat.addHeader(list, Component.translatable(KEY + "disabledMobs"), font);
		Compat.addWide(list, idList("disabledMobs", c.disabledMobs, ids -> c.disabledMobs = ids));
	}

	private EditBox idList(String name, List<String> ids, Consumer<List<String>> setter) {
		EditBox box = new EditBox(font, 0, 0, LIST_WIDTH, 20, Component.translatable(KEY + name));
		box.setMaxLength(4096);
		box.setValue(String.join(", ", ids));
		box.setHint(Component.translatable(KEY + name + ".hint"));
		box.setTooltip(Tooltip.create(Component.translatable(KEY + name + ".tooltip")));
		box.setResponder(text -> setter.accept(new ArrayList<>(RagdollConfig.splitIds(text))));
		return box;
	}

	@Override
	protected void addFooter() {
		LinearLayout footer = layout.addToFooter(LinearLayout.horizontal().spacing(8));
		footer.addChild(Button.builder(Component.translatable(KEY + "reset"), button -> Compat.setScreen(new StuffConfigScreen(lastScreen, new StuffConfig())))
				.width(BUTTON_WIDTH)
				.build());
		footer.addChild(Button.builder(CommonComponents.GUI_DONE, button -> onClose()).width(BUTTON_WIDTH).build());
	}

	@Override
	public void onClose() {
		if (list != null) {
			list.applyUnsavedChanges();
		}
		StuffConfig.save(draft);
		super.onClose();
	}

	private static OptionInstance<Boolean> toggle(String name, boolean value, Consumer<Boolean> setter) {
		return OptionInstance.createBoolean(KEY + name, OptionInstance.cachedConstantTooltip(Component.translatable(KEY + name + ".tooltip")), value, setter::accept);
	}

	private static OptionInstance<Integer> slider(String name, int min, int max, int value, IntFunction<Component> label, IntConsumer setter) {
		return new OptionInstance<>(
				KEY + name,
				OptionInstance.cachedConstantTooltip(Component.translatable(KEY + name + ".tooltip")),
				(caption, v) -> Options.genericValueLabel(caption, label.apply(v)),
				new OptionInstance.IntRange(min, max, true),
				Math.max(min, Math.min(value, max)),
				setter::accept);
	}
}
