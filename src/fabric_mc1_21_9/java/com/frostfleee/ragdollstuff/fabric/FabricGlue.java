package com.frostfleee.ragdollstuff.fabric;

import com.frostfleee.ragdollstuff.RagdollStuff;
import com.frostfleee.ragdollstuff.client.StuffClient;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Fabric's events, network and keys for Minecraft 1.21.9 and 1.21.10. */
final class FabricGlue {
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

	private FabricGlue() {
	}

	static void common() {
		net.minecraft.core.Registry.register(net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE, com.frostfleee.ragdollstuff.StuffEntities.PLAYER_CORPSE_KEY,
				com.frostfleee.ragdollstuff.StuffEntities.make());
		PayloadTypeRegistry.playS2C().register(Payload.TYPE, Payload.CODEC);
		PayloadTypeRegistry.playC2S().register(Payload.TYPE, Payload.CODEC);
		RagdollStuff.sender = (player, bytes) -> {
			if (ServerPlayNetworking.canSend(player, Payload.TYPE)) {
				ServerPlayNetworking.send(player, new Payload(bytes));
			}
		};
		ServerPlayNetworking.registerGlobalReceiver(Payload.TYPE, (payload, context) -> RagdollStuff.onMessage(context.player(), payload.data()));
		ServerLivingEntityEvents.AFTER_DEATH.register(RagdollStuff::onDeath);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (!blocked) {
				RagdollStuff.onHurt(entity, source, taken);
			}
		});
		ServerTickEvents.END_WORLD_TICK.register(RagdollStuff::onLevelTick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> RagdollStuff.onLeave(handler.player));
		ServerWorldEvents.UNLOAD.register((server, level) -> RagdollStuff.onLevelUnload(level));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> RagdollStuff.onServerStop());
	}

	static void client() {
		StuffClient.setUp();
		KeyMapping.Category category = KeyMapping.Category.register(ResourceLocation.fromNamespaceAndPath(RagdollStuff.MOD_ID, "keys"));
		StuffClient.ragdollKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.ragdollstuff.ragdoll", KEY_R, category));
		com.frostfleee.ragdollstuff.client.CorpseClient.lootKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.ragdollstuff.loot", StuffClient.keyCode("e"), category));
		StuffClient.addKeys();
		StuffClient.sender = bytes -> {
			if (ClientPlayNetworking.canSend(Payload.TYPE)) {
				ClientPlayNetworking.send(new Payload(bytes));
			}
		};
		ClientPlayNetworking.registerGlobalReceiver(Payload.TYPE, (payload, context) -> StuffClient.onMessage(payload.data()));
		ClientPlayConnectionEvents.JOIN.register((handler, sender, minecraft) -> StuffClient.onJoin());
		ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> StuffClient.onLeave());
		ClientTickEvents.START_CLIENT_TICK.register(StuffClient::beforeTick);
		ClientTickEvents.END_CLIENT_TICK.register(StuffClient::onTick);
	}
}
