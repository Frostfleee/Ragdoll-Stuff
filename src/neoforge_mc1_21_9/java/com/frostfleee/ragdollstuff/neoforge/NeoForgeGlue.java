package com.frostfleee.ragdollstuff.neoforge;

import com.frostfleee.ragdollstuff.RagdollStuff;
import com.frostfleee.ragdollstuff.StuffEntities;
import com.frostfleee.ragdollstuff.client.CorpseClient;
import com.frostfleee.ragdollstuff.client.StuffClient;
import io.netty.buffer.ByteBuf;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/** NeoForge's events, network and keys for Minecraft 1.21.9 and 1.21.10. */
final class NeoForgeGlue {
	/** Every message, both ways, travels in this one payload: the library writes and reads what is inside. */
	record Payload(byte[] data) implements CustomPacketPayload {
		static final Type<Payload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(RagdollStuff.MOD_ID, "sync"));
		static final StreamCodec<ByteBuf, Payload> CODEC = ByteBufCodecs.BYTE_ARRAY.map(Payload::new, Payload::data);

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}


	/** Players dead this tick whose drops are still to come (see the death listener). */
	private static final java.util.Map<LivingEntity, DamageSource> DYING = new java.util.IdentityHashMap<>();

	private NeoForgeGlue() {
	}

	static void common(IEventBus modBus) {
		// The player corpse is an entity type of its own.
		modBus.addListener(RegisterEvent.class, event -> event.register(Registries.ENTITY_TYPE,
				helper -> helper.register(com.frostfleee.ragdollstuff.GameApi.PLAYER_CORPSE, StuffEntities.make())));
		modBus.addListener(RegisterPayloadHandlersEvent.class, event -> event.registrar("1").optional().playBidirectional(Payload.TYPE, Payload.CODEC,
				(payload, context) -> {
					if (context.player() instanceof ServerPlayer player) {
						RagdollStuff.onMessage(player, payload.data());
					}
				},
				(payload, context) -> StuffClient.onMessage(payload.data())));
		// Only players who said hello (they have the mod) are ever sent anything; the game's own packet carries it.
		RagdollStuff.sender = (player, bytes) -> player.connection.send(new ClientboundCustomPayloadPacket(new Payload(bytes)));
		// NeoForge tells of a death before the dead drop their items; a player's corpse takes those items as the game
		// drops them (InventoryDropAllMixin), so a player's death is handled once their drops are out, as on Fabric. The
		// last listener, so a death another mod cancels is never seen.
		NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, false, LivingDeathEvent.class, event -> {
			if (!event.getEntity().level().isClientSide()) {
				if (event.getEntity() instanceof Player) {
					DYING.put(event.getEntity(), event.getSource());
				} else {
					RagdollStuff.onDeath(event.getEntity(), event.getSource());
				}
			}
		});
		NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, LivingDropsEvent.class, event -> {
			DamageSource source = DYING.remove(event.getEntity());
			if (source != null) {
				RagdollStuff.onDeath(event.getEntity(), source);
			}
		});
		NeoForge.EVENT_BUS.addListener(LivingDamageEvent.Post.class, event -> {
			if (!event.getEntity().level().isClientSide()) {
				RagdollStuff.onHurt(event.getEntity(), event.getSource(), event.getNewDamage());
			}
		});
		NeoForge.EVENT_BUS.addListener(LevelTickEvent.Post.class, event -> {
			if (event.getLevel() instanceof ServerLevel level) {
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
		NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedOutEvent.class, event -> {
			if (event.getEntity() instanceof ServerPlayer player) {
				RagdollStuff.onLeave(player);
			}
		});
		NeoForge.EVENT_BUS.addListener(LevelEvent.Unload.class, event -> {
			if (event.getLevel() instanceof ServerLevel level) {
				RagdollStuff.onLevelUnload(level);
			}
		});
		NeoForge.EVENT_BUS.addListener(ServerStoppedEvent.class, event -> RagdollStuff.onServerStop());
	}

	static void client(IEventBus modBus) {
		StuffClient.setUp();
		KeyMapping.Category category = new KeyMapping.Category(ResourceLocation.fromNamespaceAndPath(RagdollStuff.MOD_ID, "keys"));
		StuffClient.ragdollKey = new KeyMapping("key.ragdollstuff.ragdoll", StuffClient.keyCode("r"), category);
		CorpseClient.lootKey = new KeyMapping("key.ragdollstuff.loot", StuffClient.keyCode("e"), category);
		StuffClient.addKeys();
		modBus.addListener(RegisterKeyMappingsEvent.class, event -> {
			event.registerCategory(category);
			event.register(StuffClient.ragdollKey);
			event.register(CorpseClient.lootKey);
		});
		// A server without the mod refuses the payload before it is sent; StuffClient ignores that.
		StuffClient.sender = bytes -> {
			var connection = Minecraft.getInstance().getConnection();
			if (connection != null) {
				connection.send(new ServerboundCustomPayloadPacket(new Payload(bytes)));
			}
		};
		NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingIn.class, event -> StuffClient.onJoin());
		NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, event -> StuffClient.onLeave());
		NeoForge.EVENT_BUS.addListener(ClientTickEvent.Pre.class, event -> StuffClient.beforeTick(Minecraft.getInstance()));
		NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> StuffClient.onTick(Minecraft.getInstance()));
	}
}
