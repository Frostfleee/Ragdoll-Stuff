package com.frostfleee.ragdollstuff;

import com.frostfleee.lib.net.RagdollMessages;
import com.frostfleee.lib.server.ServerRagdoll;
import com.frostfleee.lib.server.ServerRagdolls;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Lootable Player Corpses: with keepInventory off, a dead player's items stay in their corpse, in the slots they had,
 * instead of spilling on the ground. The corpse is a real entity, a mannequin in the player's skin wearing what is
 * left of their armor (see CorpseMannequin); its body is the server's, with the mannequin's id, and each player with
 * the mod is told who it is ({@link RagdollMessages#corpse}) before it starts. It lasts {@link #LIFETIME} ticks while
 * its chunk is loaded, then lets go of what it holds. When its chunk unloads it is put away with its pose, and comes
 * back when the chunk loads again. When its owner leaves the game it is put away too, its time paused, until they are
 * back. Every corpse is saved with the world ({@link #FILE}), so a restart loses none.
 */
public final class PlayerCorpses {
	/** The slots a corpse keeps, in the inventory's own numbering: 36 main (0-8 the hotbar), feet, legs, chest, head, offhand. */
	public static final int SLOTS = 41;
	public static final int FEET = 36, LEGS = 37, CHEST = 38, HEAD = 39, OFFHAND = 40;
	/** Five minutes. */
	public static final int LIFETIME = 20 * 60 * 5;
	/** How far past their reach a player may be from the corpse they loot, for lag. */
	private static final double REACH_SLACK = 2.0;
	/** The title of the loot screen: a modded client draws its own screen when it opens a menu with this title. */
	public static final String TITLE_KEY = "container.ragdollstuff.corpse";
	/** How far below the torso the mannequin stands (lying, it is 0.6 high): its hitbox covers the body. */
	private static final double MANNEQUIN_DROP = 0.3;

	/** One corpse with items. */
	public static final class Corpse {
		public final UUID owner;
		public final String name;
		/** The dead player's entity id while they lie dead (drawn as nothing then), or -1. */
		int diedAsId;
		/** The hotbar slot they held: the mannequin holds what is in it. */
		final int heldSlot;
		/** What it holds; whatever changes it, the mannequin is dressed again. */
		public final SimpleContainer items = new SimpleContainer(SLOTS) {
			@Override
			public void setChanged() {
				super.setChanged();
				dirty = true;
				dress(Corpse.this);
			}
		};
		int ticksLeft = LIFETIME;
		ServerRagdoll ragdoll;
		CorpseMannequin mannequin;
		/** Being put away (its chunk unloads): its body ends, but what it holds stays. */
		boolean storing;
		/** Burning: the player died burning, or lava or fire lit it since; only water puts it out (see CorpseMannequin). */
		public boolean burning;
		/** Whether it burned when the players near it were last told (see RagdollStuff's body sync). */
		boolean toldBurning;

		Corpse(Player player) {
			owner = player.getUUID();
			name = GameApi.name(player);
			diedAsId = player.getId();
			heldSlot = GameApi.selectedSlot(player.getInventory());
		}

		/** A corpse read back from the world's save. */
		Corpse(Look look, int heldSlot) {
			owner = look.owner();
			name = look.name();
			diedAsId = -1;
			this.heldSlot = heldSlot;
		}

		/** Where its body's torso is (its mannequin's place while it has no body). */
		public Vec3 torso() {
			return ragdoll != null ? ragdoll.torso() : mannequin.position();
		}

		/** The body's network id: its mannequin's entity id. */
		public int bodyId() {
			return ragdoll == null ? -1 : ragdoll.entityId;
		}

		public CorpseMannequin mannequin() {
			return mannequin;
		}

		public boolean ended() {
			return ragdoll == null || ragdoll.ended;
		}

		/** For the self-test: the ticks it has left. */
		public int ticksLeftForTest() {
			return ticksLeft;
		}
	}

	/** A corpse put away (its chunk not loaded, its owner away, the world closed): where it lay, how, and how it looks. */
	private record Stored(Corpse corpse, ResourceKey<Level> dimension, Vec3 at, String[] keys, float[] pose, int[] pieces, Look look) {
		/** As saved with the world: the corpse's look, held slot, time left, flames and items, and where and how it lay. */
		static final Codec<Stored> CODEC = RecordCodecBuilder.create(stored -> stored.group(
				Look.CODEC.fieldOf("look").forGetter(Stored::look),
				Codec.INT.fieldOf("held_slot").forGetter(s -> s.corpse().heldSlot),
				Codec.INT.fieldOf("ticks_left").forGetter(s -> s.corpse().ticksLeft),
				Codec.BOOL.optionalFieldOf("burning", false).forGetter(s -> s.corpse().burning),
				Level.RESOURCE_KEY_CODEC.fieldOf("dimension").forGetter(Stored::dimension),
				Vec3.CODEC.fieldOf("at").forGetter(Stored::at),
				Codec.STRING.listOf().fieldOf("keys").forGetter(s -> List.of(s.keys())),
				Codec.FLOAT.listOf().fieldOf("pose").forGetter(s -> {
					List<Float> pose = new ArrayList<>(s.pose().length);
					for (float f : s.pose()) {
						pose.add(f);
					}
					return pose;
				}),
				// Which parts are still joined (a corpse in pieces stays in pieces); a corpse saved before 1.0.1 is whole.
				Codec.INT.listOf().optionalFieldOf("pieces", List.of()).forGetter(s -> java.util.Arrays.stream(s.pieces()).boxed().toList()),
				ItemStack.OPTIONAL_CODEC.listOf().fieldOf("items").forGetter(s -> {
					List<ItemStack> items = new ArrayList<>(SLOTS);
					for (int i = 0; i < SLOTS; i++) {
						items.add(s.corpse().items.getItem(i));
					}
					return items;
				})).apply(stored, Stored::read));

		private static Stored read(Look look, int heldSlot, int ticksLeft, boolean burning, ResourceKey<Level> dimension, Vec3 at, List<String> keys, List<Float> pose,
				List<Integer> pieces, List<ItemStack> items) {
			Corpse corpse = new Corpse(look, heldSlot);
			corpse.ticksLeft = ticksLeft;
			corpse.burning = burning;
			corpse.storing = true;
			for (int i = 0; i < SLOTS && i < items.size(); i++) {
				corpse.items.setItem(i, items.get(i));
			}
			float[] angles = new float[pose.size()];
			for (int i = 0; i < angles.length; i++) {
				angles[i] = pose.get(i);
			}
			return new Stored(corpse, dimension, at, keys.toArray(String[]::new), angles, pieces.stream().mapToInt(Integer::intValue).toArray(), look);
		}
	}

	/** Where the corpses are saved, in the world's folder. */
	static final String FILE = "data/ragdollstuff_corpses.dat";
	/** Saved every so often while anything changed (30 s), and when the server stops. */
	private static final int SAVE_EVERY = 20 * 30;
	private static final Codec<List<Stored>> FILE_CODEC = Stored.CODEC.listOf().fieldOf("corpses").codec();
	/** Something to save since the last save. */
	static boolean dirty;
	/** The server whose saved corpses were read (once per server). */
	private static net.minecraft.server.MinecraftServer loadedFor;

	/** Items taken from a dying player's inventory, waiting for their corpse ({@link #claim}). */
	private static final Map<UUID, ItemStack[]> TAKEN = new HashMap<>();
	/** Every corpse with items now, by its body. */
	private static final Map<ServerRagdoll, Corpse> CORPSES = new HashMap<>();
	private static final List<Stored> STORED = new ArrayList<>();
	/** Corpses put away while their owner is not in the game: back where they lay once the owner is. */
	private static final List<Stored> AWAY = new ArrayList<>();

	private PlayerCorpses() {
	}

	/**
	 * The game is about to drop a dead player's inventory (keepInventory is off; items with Curse of Vanishing are
	 * already gone). If they will get a corpse with items, the items are taken here, so the game drops nothing.
	 */
	public static void take(Inventory inventory) {
		if (!(inventory.player instanceof ServerPlayer player) || !player.isDeadOrDying() || !RagdollStuff.lootableCorpse(player)) {
			return;
		}
		ItemStack[] items = new ItemStack[SLOTS];
		boolean any = false;
		for (int i = 0; i < SLOTS; i++) {
			items[i] = inventory.getItem(i).copy();
			any |= !items[i].isEmpty();
		}
		if (!any) {
			return;
		}
		for (int i = 0; i < SLOTS; i++) {
			inventory.setItem(i, ItemStack.EMPTY);
		}
		TAKEN.put(player.getUUID(), items);
		// Still burning now: the game puts a dead player's fire out only after their items drop.
		if (player.isOnFire()) {
			DIED_BURNING.add(player.getUUID());
		} else {
			DIED_BURNING.remove(player.getUUID());
		}
	}

	/** The players who were burning as their items were taken (see take). */
	private static final java.util.Set<UUID> DIED_BURNING = java.util.concurrent.ConcurrentHashMap.newKeySet();

	/** The items taken from this dead player, now theirs to place (once), or null. */
	static ItemStack[] claim(Player player) {
		return TAKEN.remove(player.getUUID());
	}

	/** The items go on the ground after all, where the game would have dropped them. */
	static void spill(Player player, ItemStack[] items) {
		if (items != null && player.level() instanceof ServerLevel level) {
			spill(level, player.position(), items);
		}
	}

	private static void spill(ServerLevel level, Vec3 at, ItemStack[] items) {
		for (ItemStack stack : items) {
			if (!stack.isEmpty()) {
				// As a death's drops: a moment before anyone can pick them up (a player standing on the corpse would at once).
				ItemEntity item = new ItemEntity(level, at.x, at.y + 0.5, at.z, stack);
				item.setDefaultPickUpDelay();
				level.addFreshEntity(item);
			}
		}
	}

	/** The dead player's corpse, holding their items, with its mannequin in the level; null if it could not be made. */
	static Corpse prepare(Player player, ItemStack[] items) {
		if (!(player.level() instanceof ServerLevel level)) {
			return null;
		}
		Corpse corpse = new Corpse(player);
		CorpseMannequin mannequin = new CorpseMannequin(StuffEntities.PLAYER_CORPSE, level);
		mannequin.lookLike(player);
		mannequin.setPos(player.getX(), player.getY(), player.getZ());
		// Died burning: the corpse keeps the flames.
		corpse.burning = DIED_BURNING.remove(player.getUUID());
		if (corpse.burning) {
			mannequin.setRemainingFireTicks(CorpseMannequin.BURN_TICKS);
		}
		if (!level.addFreshEntity(mannequin)) {
			return null;
		}
		corpse.mannequin = mannequin;
		mannequin.corpse = corpse;
		for (int i = 0; i < SLOTS; i++) {
			corpse.items.setItem(i, items[i]);
		}
		dress(corpse);
		return corpse;
	}

	/** Its body could not be made: the mannequin goes, the items drop. */
	static void abandon(Corpse corpse, Player player) {
		corpse.mannequin.corpse = null;
		corpse.mannequin.discard();
		ItemStack[] left = new ItemStack[SLOTS];
		for (int i = 0; i < SLOTS; i++) {
			left[i] = corpse.items.removeItemNoUpdate(i);
		}
		spill(player, left);
	}

	static void attach(Corpse corpse, ServerRagdoll ragdoll) {
		corpse.ragdoll = ragdoll;
		CORPSES.put(ragdoll, corpse);
		dirty = true;
	}

	/** The mannequin wears the armor and holds the items still in the corpse. */
	private static void dress(Corpse corpse) {
		CorpseMannequin mannequin = corpse.mannequin;
		if (mannequin == null) {
			return;
		}
		mannequin.setItemSlot(EquipmentSlot.HEAD, corpse.items.getItem(HEAD).copy());
		mannequin.setItemSlot(EquipmentSlot.CHEST, corpse.items.getItem(CHEST).copy());
		mannequin.setItemSlot(EquipmentSlot.LEGS, corpse.items.getItem(LEGS).copy());
		mannequin.setItemSlot(EquipmentSlot.FEET, corpse.items.getItem(FEET).copy());
		mannequin.setItemSlot(EquipmentSlot.OFFHAND, corpse.items.getItem(OFFHAND).copy());
		mannequin.setItemSlot(EquipmentSlot.MAINHAND, corpse.items.getItem(corpse.heldSlot).copy());
	}

	public static Corpse of(ServerRagdoll ragdoll) {
		return CORPSES.get(ragdoll);
	}

	/** Where the corpse is, with what it holds: its torso, or the first part still in the world if that fell out of it. */
	private static Vec3 anchor(ServerRagdoll ragdoll) {
		return ragdoll.anchor(com.frostfleee.lib.world.WorldCompat.minY(ragdoll.entity.level()));
	}

	/** A tick of the corpse's life (its mannequin goes where the body lies); true once it is over. */
	static boolean tick(Corpse corpse) {
		Vec3 torso = anchor(corpse.ragdoll);
		if (corpse.mannequin != null && !corpse.mannequin.isRemoved()) {
			corpse.mannequin.setPos(torso.x, torso.y - MANNEQUIN_DROP, torso.z);
		}
		return --corpse.ticksLeft <= 0;
	}

	/** The body ended: what is left in it goes on the ground, unless it fell out of the world (lost, as in the game). */
	static void ended(ServerRagdoll ragdoll) {
		Corpse corpse = CORPSES.remove(ragdoll);
		if (corpse == null || corpse.storing) {
			return;
		}
		dirty = true;
		CorpseMannequin mannequin = corpse.mannequin;
		if (mannequin != null) {
			mannequin.corpse = null;
			if (!mannequin.isRemoved()) {
				mannequin.discard();
			}
		}
		if (!(ragdoll.entity.level() instanceof ServerLevel level)) {
			return;
		}
		Vec3 torso = anchor(ragdoll);
		if (torso.y < com.frostfleee.lib.world.WorldCompat.minY(level)) {
			return;
		}
		ItemStack[] left = new ItemStack[SLOTS];
		for (int i = 0; i < SLOTS; i++) {
			left[i] = corpse.items.removeItemNoUpdate(i);
		}
		spill(level, torso, left);
	}

	/** Its mannequin was killed (/kill, the void): the corpse ends, and what it holds drops. */
	static void killed(CorpseMannequin mannequin) {
		Corpse corpse = mannequin.corpse;
		mannequin.corpse = null;
		if (corpse != null && !corpse.ended()) {
			ServerRagdolls.end(corpse.ragdoll);
		}
	}

	/** Its mannequin left the level: put away with its chunk, or (any other way) the corpse ends as if killed. */
	static void removed(CorpseMannequin mannequin, Entity.RemovalReason reason) {
		Corpse corpse = mannequin.corpse;
		if (corpse == null || corpse.ended()) {
			return;
		}
		if (reason == Entity.RemovalReason.UNLOADED_TO_CHUNK || reason == Entity.RemovalReason.UNLOADED_WITH_PLAYER) {
			store(corpse);
		} else {
			killed(mannequin);
		}
	}

	/** How a live corpse lies now, to be put away or saved. */
	private static Stored snapshot(Corpse corpse) {
		ServerRagdoll ragdoll = corpse.ragdoll;
		return new Stored(corpse, ragdoll.entity.level().dimension(), anchor(ragdoll), ragdoll.keys, ragdoll.pose(), ragdoll.pieces(), corpse.mannequin.look());
	}

	/** The corpse's chunk unloads: its body ends for now, its pose and items are kept, its time stops. */
	private static void store(Corpse corpse) {
		putAway(corpse, STORED);
	}

	/** Its body ends for now (its entity goes, if still there), and it is kept in this list with its pose and items. */
	private static void putAway(Corpse corpse, List<Stored> into) {
		ServerRagdoll ragdoll = corpse.ragdoll;
		if (!(ragdoll.entity.level() instanceof ServerLevel)) {
			return;
		}
		into.add(snapshot(corpse));
		corpse.storing = true;
		CorpseMannequin mannequin = corpse.mannequin;
		mannequin.corpse = null;
		ServerRagdolls.end(ragdoll);
		if (!mannequin.isRemoved()) {
			mannequin.discard();
		}
		dirty = true;
	}

	/** A player left the game: their corpses go with them, time paused, and come back when they do. */
	static void ownerLeft(Player player) {
		UUID owner = player.getUUID();
		for (Corpse corpse : List.copyOf(CORPSES.values())) {
			if (corpse.owner.equals(owner) && !corpse.ended()) {
				putAway(corpse, AWAY);
			}
		}
		for (Stored stored : List.copyOf(STORED)) {
			if (stored.corpse().owner.equals(owner)) {
				STORED.remove(stored);
				AWAY.add(stored);
			}
		}
	}

	/**
	 * Every tick, from each level's tick: the saved corpses are read once the server runs, a corpse whose owner is in
	 * the game again goes back to where it lay, the corpses put away in this level whose place is loaded again come
	 * back, and the corpses are saved every so often.
	 */
	static void bringBack(ServerLevel level) {
		net.minecraft.server.MinecraftServer server = level.getServer();
		if (loadedFor != server) {
			load(server);
		}
		if (level.getGameTime() % 10 != 0) {
			return;
		}
		if (level == server.overworld()) {
			for (Stored stored : List.copyOf(AWAY)) {
				if (server.getPlayerList().getPlayer(stored.corpse().owner) != null) {
					AWAY.remove(stored);
					STORED.add(stored);
				}
			}
			if (dirty && level.getGameTime() % SAVE_EVERY == 0) {
				save(server);
			}
		}
		for (Stored stored : List.copyOf(STORED)) {
			if (!stored.dimension().equals(level.dimension()) || !level.isPositionEntityTicking(BlockPos.containing(stored.at()))) {
				continue;
			}
			STORED.remove(stored);
			Corpse corpse = stored.corpse();
			CorpseMannequin mannequin = new CorpseMannequin(StuffEntities.PLAYER_CORPSE, level);
			mannequin.lookLike(stored.look());
			mannequin.setPos(stored.at().x, stored.at().y - MANNEQUIN_DROP, stored.at().z);
			if (corpse.burning) {
				mannequin.setRemainingFireTicks(CorpseMannequin.BURN_TICKS);
			}
			if (!level.addFreshEntity(mannequin)) {
				STORED.add(stored);
				continue;
			}
			corpse.mannequin = mannequin;
			mannequin.corpse = corpse;
			corpse.storing = false;
			// The dead player, if they still lie dead, is still drawn as nothing.
			Entity died = corpse.diedAsId < 0 ? null : level.getEntity(corpse.diedAsId);
			if (!(died instanceof Player player && player.isDeadOrDying() && player.getUUID().equals(corpse.owner))) {
				corpse.diedAsId = -1;
			}
			ServerRagdoll ragdoll = ServerRagdolls.startAgain(mannequin, stored.keys());
			if (ragdoll == null) {
				killed(mannequin);
				mannequin.discard();
				continue;
			}
			ServerRagdolls.continueFrom(ragdoll, stored.keys(), stored.pose());
			ServerRagdolls.comeApart(ragdoll, stored.keys(), stored.pieces());
			attach(corpse, ragdoll);
			dress(corpse);
			RagdollStuff.announceCorpse(ragdoll);
		}
	}

	private static java.nio.file.Path file(net.minecraft.server.MinecraftServer server) {
		return server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve(FILE);
	}

	/** Reads the corpses saved with this world: each waits until its owner is in the game. */
	private static void load(net.minecraft.server.MinecraftServer server) {
		loadedFor = server;
		java.nio.file.Path path = file(server);
		if (!java.nio.file.Files.exists(path)) {
			return;
		}
		try {
			CompoundTag tag = NbtIo.readCompressed(path, NbtAccounter.unlimitedHeap());
			FILE_CODEC.parse(server.registryAccess().createSerializationContext(NbtOps.INSTANCE), tag)
					.resultOrPartial(problem -> RagdollStuff.LOGGER.warn("Some saved player corpses could not be read: {}", problem))
					.ifPresent(AWAY::addAll);
		} catch (java.io.IOException | RuntimeException e) {
			RagdollStuff.LOGGER.error("Could not read the saved player corpses from {}", path, e);
		}
	}

	/** Saves every corpse (live, put away, away with its owner) with the world. */
	static void save(net.minecraft.server.MinecraftServer server) {
		if (loadedFor != server) {
			// Never read this world's corpses: saving now would write over them.
			return;
		}
		List<Stored> all = new ArrayList<>(STORED);
		all.addAll(AWAY);
		for (Corpse corpse : CORPSES.values()) {
			if (!corpse.ended() && corpse.mannequin != null) {
				all.add(snapshot(corpse));
			}
		}
		java.nio.file.Path path = file(server);
		try {
			if (all.isEmpty()) {
				java.nio.file.Files.deleteIfExists(path);
			} else {
				net.minecraft.nbt.Tag tag = FILE_CODEC.encodeStart(server.registryAccess().createSerializationContext(NbtOps.INSTANCE), all).getOrThrow();
				java.nio.file.Files.createDirectories(path.getParent());
				java.nio.file.Path temp = path.resolveSibling(path.getFileName() + ".tmp");
				NbtIo.writeCompressed((CompoundTag) tag, temp);
				java.nio.file.Files.move(temp, path, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
			}
			dirty = false;
		} catch (java.io.IOException | RuntimeException e) {
			RagdollStuff.LOGGER.error("Could not save the player corpses to {}", path, e);
		}
	}

	/** The server stops: every corpse is saved, then forgotten (its body ends without dropping what it holds). */
	static void stop() {
		if (loadedFor != null) {
			save(loadedFor);
		}
		clear();
	}

	/** Whether this player may loot this corpse: their own, or anyone's with Loot Others' Corpses on. */
	static boolean mayLoot(Player player, Corpse corpse) {
		return corpse.owner.equals(player.getUUID()) || StuffConfig.get().lootOthersCorpses;
	}

	/** The message that tells a player who this corpse is, sent before its START. */
	static byte[] message(Corpse corpse, Player to) {
		corpse.toldBurning = corpse.burning;
		return RagdollMessages.corpse(new RagdollMessages.Corpse(corpse.ragdoll.entityId, corpse.diedAsId, corpse.owner, corpse.name, mayLoot(to, corpse), corpse.burning));
	}

	/** Whether the player is close enough to this corpse to loot it (or keep its loot screen open). */
	static boolean near(Player player, Corpse corpse) {
		if (corpse.ended() || player.level() != corpse.ragdoll.entity.level() || !player.isAlive() || player.isSpectator()) {
			return false;
		}
		double reach = Math.max(4.0, ServerRagdolls.reach(player) + REACH_SLACK);
		for (var b : corpse.ragdoll.bodies) {
			if (!b.gone && player.getEyePosition().distanceToSqr(b.x, b.y, b.z) < reach * reach) {
				return true;
			}
		}
		return false;
	}

	/** The player pressed Loot on the corpse with this body id. */
	static void loot(ServerPlayer player, int bodyId) {
		lastLoot = "body " + bodyId + " at game time " + player.level().getGameTime() + ": no such corpse";
		for (Corpse corpse : CORPSES.values()) {
			if (corpse.ragdoll.entityId != bodyId) {
				continue;
			}
			lastLoot = "body " + bodyId + " at game time " + player.level().getGameTime() + ": may loot " + mayLoot(player, corpse) + ", near " + near(player, corpse)
					+ " (alive " + player.isAlive() + ", at " + player.position() + ")";
			if (mayLoot(player, corpse) && near(player, corpse)) {
				player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new CorpseMenu(id, inventory, corpse.items, who -> near(who, corpse)),
						Component.translatable(TITLE_KEY, corpse.name)));
			}
			return;
		}
	}

	/** For the self-test's log: the last Loot request and what came of it. */
	public static volatile String lastLoot = "none";

	/** Every corpse with items now (for the self-test). */
	public static java.util.Collection<Corpse> all() {
		return List.copyOf(CORPSES.values());
	}

	public static void clear() {
		TAKEN.clear();
		CORPSES.clear();
		STORED.clear();
		AWAY.clear();
		loadedFor = null;
		dirty = false;
	}

	/** For the self-test: how many corpses wait for their owner, and how many wait for their place to load. */
	public static String waiting() {
		return AWAY.size() + " away, " + STORED.size() + " put away";
	}

	/** For the self-test: this player leaves the game (as far as their corpses know). */
	public static void ownerLeftForTest(Player player) {
		ownerLeft(player);
	}

	/**
	 * For the self-test: the world is saved and opened again, as far as the corpses know: every corpse is saved and put
	 * away, forgotten, and read back from the file, as after a restart.
	 */
	public static String reopenForTest(net.minecraft.server.MinecraftServer server) {
		save(server);
		for (Corpse corpse : List.copyOf(CORPSES.values())) {
			if (!corpse.ended()) {
				corpse.storing = true;
				corpse.mannequin.corpse = null;
				ServerRagdolls.end(corpse.ragdoll);
				corpse.mannequin.discard();
			}
		}
		CORPSES.clear();
		STORED.clear();
		AWAY.clear();
		boolean saved = java.nio.file.Files.exists(file(server));
		load(server);
		return "file " + (saved ? "saved" : "MISSING") + ", read back " + AWAY.size();
	}
}
