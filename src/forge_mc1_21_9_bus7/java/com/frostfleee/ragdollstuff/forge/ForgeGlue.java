package com.frostfleee.ragdollstuff.forge;

import com.frostfleee.ragdollstuff.RagdollStuff;
import com.frostfleee.ragdollstuff.client.StuffClient;
import com.frostfleee.ragdollstuff.client.StuffConfigScreen;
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

/** Forge's events, network and keys for Minecraft 1.21.9 and 1.21.10 (Forge 59 and 60). */
final class ForgeGlue {
	/** Every message, both ways, travels in this one message: the library writes and reads what is inside. */
	record Payload(byte[] data) {
	}

	/** GLFW's code for the R key (a letter's code is its capital's ASCII code). */
	private static final int KEY_R = 82;

	private static SimpleChannel channel;

	private ForgeGlue() {
	}

	static void common(FMLJavaModLoadingContext context) {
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
		LivingDeathEvent.BUS.addListener(event -> {
			if (!event.getEntity().level().isClientSide()) {
				RagdollStuff.onDeath(event.getEntity(), event.getSource());
			}
			return false;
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
			if (event.level() instanceof ServerLevel level) {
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

	static void client(FMLJavaModLoadingContext context) {
		context.registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
				() -> new ConfigScreenHandler.ConfigScreenFactory((minecraft, parent) -> new StuffConfigScreen(parent)));
		KeyMapping.Category category = KeyMapping.Category.register(ResourceLocation.fromNamespaceAndPath(RagdollStuff.MOD_ID, "keys"));
		StuffClient.ragdollKey = new KeyMapping("key.ragdollstuff.ragdoll", KEY_R, category);
		RegisterKeyMappingsEvent.BUS.addListener(event -> {
			event.register(StuffClient.ragdollKey);
		});
		StuffClient.sender = bytes -> {
			var connection = Minecraft.getInstance().getConnection();
			if (connection != null && channel.isRemotePresent(connection.getConnection())) {
				channel.send(new Payload(bytes), PacketDistributor.SERVER.noArg());
			}
		};
		ClientPlayerNetworkEvent.LoggingIn.BUS.addListener(event -> StuffClient.onJoin());
		ClientPlayerNetworkEvent.LoggingOut.BUS.addListener(event -> StuffClient.onLeave());
		TickEvent.ClientTickEvent.Post.BUS.addListener(event -> StuffClient.onTick(Minecraft.getInstance()));
	}
}
