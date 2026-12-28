package com.example.itemwright.network;

import com.example.itemwright.ItemwrightMod;
import com.example.itemwright.forge.ForgeOption;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** Server to client: what the forge that's open can do. Only the server knows the files, so it works everything out. */
public record ForgeOptionsPayload(int window, Component title, List<ForgeOption> options) implements CustomPacketPayload {
    public static final Type<ForgeOptionsPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ItemwrightMod.MODID, "forge"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ForgeOptionsPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ForgeOptionsPayload::window, ComponentSerialization.STREAM_CODEC, ForgeOptionsPayload::title,
            ForgeOption.CODEC.apply(ByteBufCodecs.list()), ForgeOptionsPayload::options, ForgeOptionsPayload::new);

    @Override
    public Type<ForgeOptionsPayload> type() { return TYPE; }
}
