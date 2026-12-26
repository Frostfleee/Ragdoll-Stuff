package com.frostfleee.ragdollstuff.client;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import com.frostfleee.ragdollstuff.CorpseData;

/** A player the game draws in someone's skin, made the way this game version makes them. */
abstract class StandInPlayer extends RemotePlayer {
	StandInPlayer(ClientLevel level, GameProfile profile) {
		super(level, profile);
	}

	/** Whose skin it is drawn in. */
	abstract GameProfile skinOwner();

	/** Synced data of its own, after a player's. */
	void defineOwn(CorpseData data) {
	}

	@Override
	protected void defineSynchedData() {
		super.defineSynchedData();
		defineOwn(entityData::define);
	}

	/** The skin of a player: as the server lists them while they are online, otherwise from their profile. */
	private static PlayerInfo online(GameProfile profile) {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.getConnection() == null ? null : minecraft.getConnection().getPlayerInfo(profile.getId());
	}

	@Override
	public ResourceLocation getSkinTextureLocation() {
		PlayerInfo online = online(skinOwner());
		return online != null ? online.getSkinLocation() : Minecraft.getInstance().getSkinManager().getInsecureSkinLocation(skinOwner());
	}

	@Override
	public String getModelName() {
		PlayerInfo online = online(skinOwner());
		if (online != null) {
			return online.getModelName();
		}
		MinecraftProfileTexture skin = Minecraft.getInstance().getSkinManager().getInsecureSkinInformation(skinOwner()).get(MinecraftProfileTexture.Type.SKIN);
		if (skin == null) {
			return DefaultPlayerSkin.getSkinModelName(skinOwner().getId());
		}
		return "slim".equals(skin.getMetadata("model")) ? "slim" : "default";
	}

	/** The skin's texture (for the self-test's log). */
	final ResourceLocation skinTexture() {
		return getSkinTextureLocation();
	}
}
