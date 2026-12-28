package com.example.itemwright.network;

import com.example.itemwright.ItemwrightMod;
import com.example.itemwright.item.Items;
import com.example.itemwright.slots.SlotRules;
import com.example.itemwright.slots.Slotting;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/** Server to client: one of every item and what fits in which slots, because players don't have the files of a server. */
public record ItemListPayload(Map<String, ItemStack> items, SlotRules slots) implements CustomPacketPayload {
    public static final Type<ItemListPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(ItemwrightMod.MODID, "items"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ItemListPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.map(LinkedHashMap::new, ByteBufCodecs.STRING_UTF8, ItemStack.STREAM_CODEC), ItemListPayload::items,
            SlotRules.CODEC, ItemListPayload::slots, ItemListPayload::new);

    public static ItemListPayload current() {
        Map<String, ItemStack> stacks = new LinkedHashMap<>();
        new TreeMap<>(Items.all()).forEach((id, item) -> stacks.put(id, item.stack().copy()));
        return new ItemListPayload(stacks, Slotting.rules());
    }

    @Override
    public Type<ItemListPayload> type() { return TYPE; }
}
