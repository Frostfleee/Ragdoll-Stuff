package com.frostfleee.ragdollstuff.client;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.network.syncher.SynchedEntityData;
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
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		defineOwn(builder::define);
	}

	/** The skin of a player: as the server lists them while they are online, otherwise from their profile. */
	@Override
	public PlayerSkin getSkin() {
		Minecraft minecraft = Minecraft.getInstance();
		GameProfile profile = skinOwner();
		PlayerInfo online = minecraft.getConnection() == null ? null : minecraft.getConnection().getPlayerInfo(profile.getId());
		return online != null ? online.getSkin() : minecraft.getSkinManager().getInsecureSkin(profile);
	}

	/** The skin's texture (for the self-test's log). */
	final Object skinTexture() {
		return getSkin().texture();
	}
}
