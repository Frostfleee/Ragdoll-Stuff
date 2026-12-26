package com.frostfleee.ragdollstuff.neoforge;

import com.frostfleee.ragdollstuff.RagdollStuff;
import com.frostfleee.ragdollstuff.client.StuffClient;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.NetworkRegistry;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.simple.SimpleChannel;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.TickEvent;

/** NeoForge's events, network and keys for Minecraft 1.20.2 and 1.20.3. */
final class NeoForgeGlue {
	/** Every message, both ways, travels in this one message: the library writes and reads what is inside. */
	record Payload(byte[] data) {
	}

	private static SimpleChannel channel;

	/** GLFW's code for the R key (a letter's code is its capital's ASCII code). */
	private static final int KEY_R = 82;

	/** Players dead this tick whose drops are still to come (see the death listener). */
	private static final java.util.Map<net.minecraft.world.entity.LivingEntity, net.minecraft.world.damagesource.DamageSource> DYING = new java.util.IdentityHashMap<>();

	private NeoForgeGlue() {
	}

	static void common(IEventBus modBus) {
		// The player corpse is an entity type of its own.
		modBus.addListener((net.neoforged.neoforge.registries.RegisterEvent event) -> event.register(net.minecraft.core.registries.Registries.ENTITY_TYPE,
				helper -> helper.register(com.frostfleee.ragdollstuff.GameApi.PLAYER_CORPSE, com.frostfleee.ragdollstuff.StuffEntities.make())));
		// Optional both ways: players without the mod can join, and the mod's players can join servers without it.
		channel = NetworkRegistry.newSimpleChannel(new ResourceLocation(RagdollStuff.MOD_ID, "sync"), () -> "1", NetworkRegistry.acceptMissingOr("1"),
				NetworkRegistry.acceptMissingOr("1"));
		channel.messageBuilder(Payload.class, 0)
				.encoder((payload, buf) -> buf.writeByteArray(payload.data()))
				.decoder(buf -> new Payload(buf.readByteArray()))
				.consumerMainThread((payload, ctx) -> {
					ServerPlayer sender = ctx.getSender();
					if (sender != null) {
						RagdollStuff.onMessage(sender, payload.data());
					} else {
						StuffClient.onMessage(payload.data());
					}
				})
				.add();
		RagdollStuff.sender = (player, bytes) -> {
			if (channel.isRemotePresent(player.connection.connection)) {
				channel.send(PacketDistributor.PLAYER.with(() -> player), new Payload(bytes));
			}
		};
		// NeoForge tells of a death before the dead drop their items; a player's corpse takes those items as the game
		// drops them (InventoryDropAllMixin), so a player's death is handled once their drops are out, as on Fabric. The
		// last listener, so a death another mod cancels is never seen.
		NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, false, (LivingDeathEvent event) -> {
			if (!event.getEntity().level().isClientSide()) {
				if (event.getEntity() instanceof net.minecraft.world.entity.player.Player) {
					DYING.put(event.getEntity(), event.getSource());
				} else {
					RagdollStuff.onDeath(event.getEntity(), event.getSource());
				}
			}
		});
		NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, true, (net.neoforged.neoforge.event.entity.living.LivingDropsEvent event) -> {
			net.minecraft.world.damagesource.DamageSource source = DYING.remove(event.getEntity());
			if (source != null) {
				RagdollStuff.onDeath(event.getEntity(), source);
			}
		});
		NeoForge.EVENT_BUS.addListener((LivingDamageEvent event) -> {
			// Before the damage is taken: a hit that kills is a death, not a limp body.
			var entity = event.getEntity();
			if (!entity.level().isClientSide() && entity.getHealth() - event.getAmount() > 0.0F) {
				RagdollStuff.onHurt(entity, event.getSource(), event.getAmount());
			}
		});
		NeoForge.EVENT_BUS.addListener((TickEvent.LevelTickEvent event) -> {
			if (event.phase == TickEvent.Phase.END && event.level instanceof ServerLevel level) {
				// A player who died without dropping anything (Keep Inventory): no drops event came.
				DYING.entrySet().removeIf(dying -> {
					if (dying.getKey().level() != level) {
						return false;
					}
					if (dying.getKey().isDeadOrDying()) {
						RagdollStuff.onDeath(dying.getKey(), dying.getValue());
					}
					return true;
				});
				RagdollStuff.onLevelTick(level);
			}
		});
		NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
			if (event.getEntity() instanceof ServerPlayer player) {
				RagdollStuff.onLeave(player);
			}
		});
		NeoForge.EVENT_BUS.addListener((LevelEvent.Unload event) -> {
			if (event.getLevel() instanceof ServerLevel level) {
				RagdollStuff.onLevelUnload(level);
			}
		});
		NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> RagdollStuff.onServerStop());
	}

	static void client(IEventBus modBus) {
		StuffClient.setUp();
		String category = "key.categories.ragdollstuff";
		StuffClient.ragdollKey = new KeyMapping("key.ragdollstuff.ragdoll", KEY_R, category);
		com.frostfleee.ragdollstuff.client.CorpseClient.lootKey = new KeyMapping("key.ragdollstuff.loot", StuffClient.keyCode("e"), category);
		StuffClient.addKeys();
		modBus.addListener((RegisterKeyMappingsEvent event) -> {
			event.register(StuffClient.ragdollKey);
			event.register(com.frostfleee.ragdollstuff.client.CorpseClient.lootKey);
		});
		StuffClient.sender = bytes -> {
			var connection = Minecraft.getInstance().getConnection();
			if (connection != null && channel.isRemotePresent(connection.getConnection())) {
				channel.sendToServer(new Payload(bytes));
			}
		};
		NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingIn event) -> StuffClient.onJoin());
		NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> StuffClient.onLeave());
		NeoForge.EVENT_BUS.addListener((TickEvent.ClientTickEvent event) -> {
			if (event.phase == TickEvent.Phase.START) {
				StuffClient.beforeTick(Minecraft.getInstance());
			} else if (event.phase == TickEvent.Phase.END) {
				StuffClient.onTick(Minecraft.getInstance());
			}
		});
	}
}
