package com.frostfleee.ragdollstuff.client;

import com.frostfleee.ragdollstuff.PlayerCorpseEntity;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;

/**
 * A player corpse on this client before 1.21.9: a stand-in player, so the game draws it as a player in the dead
 * player's skin. The server's CorpseMannequin lays out its entity data as a player's, then who it was, which this
 * defines in the same order.
 */
public final class CorpseBody extends RemotePlayer implements PlayerCorpseEntity {
	private static final EntityDataAccessor<String> OWNER = SynchedEntityData.defineId(CorpseBody.class, EntityDataSerializers.STRING);
	private static final EntityDataAccessor<String> OWNER_NAME = SynchedEntityData.defineId(CorpseBody.class, EntityDataSerializers.STRING);
	private static final EntityDataAccessor<String> SKIN = SynchedEntityData.defineId(CorpseBody.class, EntityDataSerializers.STRING);
	private static final EntityDataAccessor<String> SKIN_SIGNATURE = SynchedEntityData.defineId(CorpseBody.class, EntityDataSerializers.STRING);

	/** The dead player's profile, made once their skin has come. */
	private GameProfile owner;
	/** What the profile was made from: made again once that changes. */
	private String ownerMade;

	CorpseBody(ClientLevel level) {
		super(level, new GameProfile(UUID.randomUUID(), "corpse"));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(OWNER, "");
		builder.define(OWNER_NAME, "");
		builder.define(SKIN, "");
		builder.define(SKIN_SIGNATURE, "");
	}

	/** The dead player's profile: their UUID, name and skin, as far as the server sent them. */
	public GameProfile owner() {
		String id = entityData.get(OWNER), name = entityData.get(OWNER_NAME), skin = entityData.get(SKIN);
		String made = id + "/" + name + "/" + skin;
		if (owner == null || !made.equals(ownerMade)) {
			owner = new GameProfile(id.isEmpty() ? getUUID() : UUID.fromString(id), name);
			if (!skin.isEmpty()) {
				String signature = entityData.get(SKIN_SIGNATURE);
				owner.getProperties().put("textures", new Property("textures", skin, signature.isEmpty() ? null : signature));
			}
			ownerMade = made;
		}
		return owner;
	}

	@Override
	public PlayerSkin getSkin() {
		return skinOf(owner());
	}

	/** A player's skin: as the server lists them while they are online, otherwise from their profile. */
	static PlayerSkin skinOf(GameProfile profile) {
		Minecraft minecraft = Minecraft.getInstance();
		PlayerInfo online = minecraft.getConnection() == null ? null : minecraft.getConnection().getPlayerInfo(profile.getId());
		return online != null ? online.getSkin() : minecraft.getSkinManager().getInsecureSkin(profile);
	}

	@Override
	public Component getName() {
		return Component.literal(entityData.get(OWNER_NAME));
	}

	/** No name tag over the corpse: the game puts one over every player but the one you are. */
	@Override
	public boolean isInvisibleTo(net.minecraft.world.entity.player.Player player) {
		return true;
	}

	@Override
	protected void updatePlayerPose() {
		// Lying as the server has it: a player's own pose would stand it up.
	}
}
