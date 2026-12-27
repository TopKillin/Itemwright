package com.example.itemwright.network;

import com.example.itemwright.ItemwrightMod;
import com.example.itemwright.item.Items;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/** Server to client: one of every item, because players don't have the files of a server. */
public record ItemListPayload(Map<String, ItemStack> items) implements CustomPacketPayload {
    public static final Type<ItemListPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ItemwrightMod.MODID, "items"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ItemListPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.map(LinkedHashMap::new, ByteBufCodecs.STRING_UTF8, ItemStack.STREAM_CODEC), ItemListPayload::items, ItemListPayload::new);

    public static ItemListPayload current() {
        Map<String, ItemStack> stacks = new LinkedHashMap<>();
        new TreeMap<>(Items.all()).forEach((id, item) -> stacks.put(id, item.stack().copy()));
        return new ItemListPayload(stacks);
    }

    @Override
    public Type<ItemListPayload> type() { return TYPE; }
}
