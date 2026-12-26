package com.frostfleee.ragdollstuff.neoforge;

import com.frostfleee.ragdollstuff.RagdollStuff;
import com.frostfleee.ragdollstuff.client.StuffClient;
import io.netty.buffer.ByteBuf;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** NeoForge's events, network and keys for Minecraft 1.21.5 to 1.21.8. */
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

	/** GLFW's code for the R key (a letter's code is its capital's ASCII code). */
	private static final int KEY_R = 82;

	/** Players dead this tick whose drops are still to come (see the death listener). */
	private static final java.util.Map<net.minecraft.world.entity.LivingEntity, net.minecraft.world.damagesource.DamageSource> DYING = new java.util.IdentityHashMap<>();

	private NeoForgeGlue() {
	}

	static void common(IEventBus modBus) {
		// The player corpse is an entity type of its own.
		modBus.addListener(net.neoforged.neoforge.registries.RegisterEvent.class, event -> event.register(net.minecraft.core.registries.Registries.ENTITY_TYPE,
				helper -> helper.register(com.frostfleee.ragdollstuff.GameApi.PLAYER_CORPSE, com.frostfleee.ragdollstuff.StuffEntities.make())));
		modBus.addListener(RegisterPayloadHandlersEvent.class, event -> event.registrar("1").optional().playBidirectional(Payload.TYPE, Payload.CODEC,
				(payload, context) -> {
					if (context.player() instanceof ServerPlayer player) {
						RagdollStuff.onMessage(player, payload.data());
					} else {
						StuffClient.onMessage(payload.data());
					}
				}));
		// Only players who said hello (they have the mod) are ever sent anything; the game's own packet carries it.
		RagdollStuff.sender = (player, bytes) -> player.connection.send(new ClientboundCustomPayloadPacket(new Payload(bytes)));
		// NeoForge tells of a death before the dead drop their items; a player's corpse takes those items as the game
		// drops them (InventoryDropAllMixin), so a player's death is handled once their drops are out, as on Fabric. The
		// last listener, so a death another mod cancels is never seen.
		NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, false, LivingDeathEvent.class, event -> {
			if (!event.getEntity().level().isClientSide()) {
				if (event.getEntity() instanceof net.minecraft.world.entity.player.Player) {
					DYING.put(event.getEntity(), event.getSource());
				} else {
					RagdollStuff.onDeath(event.getEntity(), event.getSource());
				}
			}
		});
		NeoForge.EVENT_BUS.addListener(net.neoforged.bus.api.EventPriority.LOWEST, true, net.neoforged.neoforge.event.entity.living.LivingDropsEvent.class, event -> {
			net.minecraft.world.damagesource.DamageSource source = DYING.remove(event.getEntity());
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
		try {
			@SuppressWarnings("unchecked")
			Class<net.neoforged.bus.api.Event> event = (Class<net.neoforged.bus.api.Event>) Class.forName("net.neoforged.neoforge.client.network.event.RegisterClientPayloadHandlersEvent");
			java.lang.reflect.Method register = event.getMethod("register", CustomPacketPayload.Type.class, net.neoforged.neoforge.network.handling.IPayloadHandler.class);
			net.neoforged.neoforge.network.handling.IPayloadHandler<Payload> handler = (payload, context) -> StuffClient.onMessage(payload.data());
			modBus.addListener(event, e -> {
				try {
					register.invoke(e, Payload.TYPE, handler);
				} catch (ReflectiveOperationException failed) {
					throw new IllegalStateException("Could not register Ragdoll Stuff's client network handler", failed);
				}
			});
		} catch (ReflectiveOperationException absent) {
			// NeoForge 21.5 and 21.6: the one handler registered in common() gets both directions.
		}
		StuffClient.setUp();
		String category = "key.categories.ragdollstuff";
		StuffClient.ragdollKey = new KeyMapping("key.ragdollstuff.ragdoll", KEY_R, category);
		com.frostfleee.ragdollstuff.client.CorpseClient.lootKey = new KeyMapping("key.ragdollstuff.loot", StuffClient.keyCode("e"), category);
		StuffClient.addKeys();
		modBus.addListener(RegisterKeyMappingsEvent.class, event -> {
			event.register(StuffClient.ragdollKey);
			event.register(com.frostfleee.ragdollstuff.client.CorpseClient.lootKey);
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
