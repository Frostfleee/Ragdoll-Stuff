package com.frostfleee.ragdollstuff;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;

/**
 * How a player's corpse looks: who it was, their skin ("textures" of their profile, value and signature, "" for none),
 * the skin layers they showed (the game's mask bits), their main arm and which way they lay. Kept with a corpse put away
 * or saved with the world (see PlayerCorpses), and given to its new entity when it comes back.
 */
public record Look(UUID owner, String name, String skin, String signature, byte layers, boolean leftHanded, float yaw, float bodyYaw) {
	public static final Codec<Look> CODEC = RecordCodecBuilder.create(look -> look.group(
			UUIDUtil.CODEC.fieldOf("owner").forGetter(Look::owner),
			Codec.STRING.fieldOf("name").forGetter(Look::name),
			Codec.STRING.optionalFieldOf("skin", "").forGetter(Look::skin),
			Codec.STRING.optionalFieldOf("signature", "").forGetter(Look::signature),
			Codec.BYTE.optionalFieldOf("layers", (byte) 0x7F).forGetter(Look::layers),
			Codec.BOOL.optionalFieldOf("left_handed", false).forGetter(Look::leftHanded),
			Codec.FLOAT.optionalFieldOf("yaw", 0.0F).forGetter(Look::yaw),
			Codec.FLOAT.optionalFieldOf("body_yaw", 0.0F).forGetter(Look::bodyYaw)).apply(look, Look::new));
}
