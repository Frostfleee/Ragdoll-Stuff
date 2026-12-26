package com.frostfleee.ragdollstuff.forge;

import com.frostfleee.ragdollstuff.RagdollStuff;
import com.frostfleee.ragdollstuff.client.StuffClient;
import com.frostfleee.lib.client.RagdollSettings;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.SimpleChannel;

/** Forge's events, network and keys for Minecraft 1.21.6 to 1.21.8 (Forge 56 to 58). */
final class ForgeGlue {
	/** Every message, both ways, travels in this one message: the library writes and reads what is inside. */
	record Payload(byte[] data) {
	}

	/** GLFW's code for the R key (a letter's code is its capital's ASCII code). */
	private static final int KEY_R = 82;

	private static SimpleChannel channel;

	/** Players dead this tick whose drops are still to come (see the death listener). */
	private static final java.util.Map<net.minecraft.world.entity.LivingEntity, net.minecraft.world.damagesource.DamageSource> DYING = new java.util.IdentityHashMap<>();

	private ForgeGlue() {
	}

	static void common(FMLJavaModLoadingContext context) {
		// The player corpse is an entity type of its own.
		net.minecraftforge.registries.RegisterEvent.getBus(context.getModBusGroup()).addListener(event -> event.register(net.minecraft.core.registries.Registries.ENTITY_TYPE,
				helper -> helper.register(com.frostfleee.ragdollstuff.GameApi.PLAYER_CORPSE, com.frostfleee.ragdollstuff.StuffEntities.make())));
		// Optional both ways: players without the mod can join, and the mod's players can join servers without it.
		channel = ChannelBuilder.named(ResourceLocation.fromNamespaceAndPath(RagdollStuff.MOD_ID, "sync")).networkProtocolVersion(1).optional().simpleChannel()
				.messageBuilder(Payload.class)
				.encoder((payload, buf) -> buf.writeByteArray(payload.data()))
				.decoder((FriendlyByteBuf buf) -> new Payload(buf.readByteArray()))
				.consumerMainThread((payload, ctx) -> {
					ServerPlayer sender = ctx.getSender();
					if (sender != null) {
						RagdollStuff.onMessage(sender, payload.data());
					} else {
						StuffClient.onMessage(payload.data());
					}
				})
				.add()
				.build();
		RagdollStuff.sender = (player, bytes) -> {
			if (channel.isRemotePresent(player.connection.getConnection())) {
				channel.send(new Payload(bytes), PacketDistributor.PLAYER.with(player));
			}
		};
		// Forge tells of a death before the dead drop their items; a player's corpse takes those items as the game drops
		// them (InventoryDropAllMixin), so a player's death is handled once their drops are out, as on Fabric. The last
		// listener, so a death another mod cancels is never seen.
		LivingDeathEvent.BUS.addListener(net.minecraftforge.eventbus.api.listener.Priority.LOWEST, event -> {
			if (!event.getEntity().level().isClientSide()) {
				if (event.getEntity() instanceof net.minecraft.world.entity.player.Player) {
					DYING.put(event.getEntity(), event.getSource());
				} else {
					RagdollStuff.onDeath(event.getEntity(), event.getSource());
				}
			}
			return false;
		});
		// Seen even when another mod cancels the drops.
		net.minecraftforge.event.entity.living.LivingDropsEvent.BUS.addListener((event, cancelled) -> {
			net.minecraft.world.damagesource.DamageSource source = DYING.remove(event.getEntity());
			if (source != null) {
				RagdollStuff.onDeath(event.getEntity(), source);
			}
		});
		LivingDamageEvent.BUS.addListener(event -> {
			// Before the damage is taken: a hit that kills is a death, not a limp body.
			var entity = event.getEntity();
			if (!entity.level().isClientSide() && entity.getHealth() - event.getAmount() > 0.0F) {
				RagdollStuff.onHurt(entity, event.getSource(), event.getAmount());
			}
			return false;
		});
		TickEvent.LevelTickEvent.Post.BUS.addListener(event -> {
			if (event.level instanceof ServerLevel level) {
				flushDying(level);
				RagdollStuff.onLevelTick(level);
			}
		});
		PlayerEvent.PlayerLoggedOutEvent.BUS.addListener(event -> {
			if (event.getEntity() instanceof ServerPlayer player) {
				RagdollStuff.onLeave(player);
			}
		});
		LevelEvent.Unload.BUS.addListener(event -> {
			if (event.getLevel() instanceof ServerLevel level) {
				RagdollStuff.onLevelUnload(level);
			}
		});
		ServerStoppedEvent.BUS.addListener(event -> RagdollStuff.onServerStop());
	}

	/** A player who died without dropping anything (Keep Inventory): no drops event came. */
	private static void flushDying(ServerLevel level) {
		DYING.entrySet().removeIf(dying -> {
			if (dying.getKey().level() != level) {
				return false;
			}
			if (dying.getKey().isDeadOrDying()) {
				RagdollStuff.onDeath(dying.getKey(), dying.getValue());
			}
			return true;
		});
	}

	static void client(FMLJavaModLoadingContext context) {
		context.registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
				() -> new ConfigScreenHandler.ConfigScreenFactory((minecraft, parent) -> new RagdollSettings(parent)));
		StuffClient.setUp();
		String category = "key.categories.ragdollstuff";
		StuffClient.ragdollKey = new KeyMapping("key.ragdollstuff.ragdoll", KEY_R, category);
		com.frostfleee.ragdollstuff.client.CorpseClient.lootKey = new KeyMapping("key.ragdollstuff.loot", StuffClient.keyCode("e"), category);
		StuffClient.addKeys();
		RegisterKeyMappingsEvent.getBus(context.getModBusGroup()).addListener(event -> {
			event.register(StuffClient.ragdollKey);
			event.register(com.frostfleee.ragdollstuff.client.CorpseClient.lootKey);
		});
		StuffClient.sender = bytes -> {
			var connection = Minecraft.getInstance().getConnection();
			if (connection != null && channel.isRemotePresent(connection.getConnection())) {
				channel.send(new Payload(bytes), PacketDistributor.SERVER.noArg());
			}
		};
		ClientPlayerNetworkEvent.LoggingIn.BUS.addListener(event -> StuffClient.onJoin());
		ClientPlayerNetworkEvent.LoggingOut.BUS.addListener(event -> StuffClient.onLeave());
		TickEvent.ClientTickEvent.Pre.BUS.addListener(event -> StuffClient.beforeTick(Minecraft.getInstance()));
		TickEvent.ClientTickEvent.Post.BUS.addListener(event -> StuffClient.onTick(Minecraft.getInstance()));
	}
}
