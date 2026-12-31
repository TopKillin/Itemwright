package com.example.itemwright.network;

import com.example.itemwright.ItemwrightMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.Map;

/** Server to client: what each code in the lore of items stands for right now, for this player. */
public record LoreCodesPayload(Map<String, String> values) implements CustomPacketPayload {
    public static final Type<LoreCodesPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ItemwrightMod.MODID, "lore_codes"));
    public static final StreamCodec<RegistryFriendlyByteBuf, LoreCodesPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.STRING_UTF8), LoreCodesPayload::values, LoreCodesPayload::new);

    @Override
    public Type<LoreCodesPayload> type() { return TYPE; }
}
