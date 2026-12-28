package com.example.itemwright.slots;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;

import java.util.ArrayList;
import java.util.List;

/**
 * The slots of one item, stored on the item itself. Like everything on an item this never changes: a change makes a new one.
 *
 * Only {@code slots} matters. The rest is worked out from it and the files (see {@link Slotting}), and stored so that
 * players' games can show it without having the files.
 *
 * @param version which files the rest was worked out from. 0: not yet
 * @param usable  something in it does something when you right-click
 * @param active  the bonuses that work now, like "fire#2"
 * @param lines   the text on the item
 */
public record Slots(List<Slot> slots, int version, boolean usable, List<String> active, ItemAttributeModifiers stats, List<Component> lines) {
    /** One slot. An empty stack is an empty slot. */
    public record Slot(String kind, ItemStack content) {
        static final Codec<Slot> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.fieldOf("kind").forGetter(Slot::kind),
                ItemStack.OPTIONAL_CODEC.optionalFieldOf("content", ItemStack.EMPTY).forGetter(Slot::content)
        ).apply(instance, Slot::new));
        static final StreamCodec<RegistryFriendlyByteBuf, Slot> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, Slot::kind,
                ItemStack.OPTIONAL_STREAM_CODEC, Slot::content, Slot::new);

        // Two stacks are never "equal" for Java, so without these the game would think that the item changes all the time.
        @Override
        public boolean equals(Object other) { return other instanceof Slot slot && kind.equals(slot.kind) && ItemStack.matches(content, slot.content); }

        @Override
        public int hashCode() { return 31 * kind.hashCode() + ItemStack.hashItemAndComponents(content); }
    }

    public static final Codec<Slots> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Slot.CODEC.listOf().fieldOf("slots").forGetter(Slots::slots),
            Codec.INT.optionalFieldOf("version", 0).forGetter(Slots::version),
            Codec.BOOL.optionalFieldOf("usable", false).forGetter(Slots::usable),
            Codec.STRING.listOf().optionalFieldOf("active", List.of()).forGetter(Slots::active),
            ItemAttributeModifiers.CODEC.optionalFieldOf("stats", ItemAttributeModifiers.EMPTY).forGetter(Slots::stats),
            ComponentSerialization.CODEC.listOf().optionalFieldOf("lines", List.of()).forGetter(Slots::lines)
    ).apply(instance, Slots::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, Slots> STREAM_CODEC = StreamCodec.composite(
            Slot.STREAM_CODEC.apply(ByteBufCodecs.list()), Slots::slots, ByteBufCodecs.INT, Slots::version, ByteBufCodecs.BOOL, Slots::usable,
            ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Slots::active, ItemAttributeModifiers.STREAM_CODEC, Slots::stats,
            ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list()), Slots::lines, Slots::new);

    static Slots of(List<Slot> slots) { return new Slots(List.copyOf(slots), 0, false, List.of(), ItemAttributeModifiers.EMPTY, List.of()); }

    /** The same with something else in one slot. */
    Slots with(int index, ItemStack content) {
        List<Slot> changed = new ArrayList<>(slots);
        changed.set(index, new Slot(slots.get(index).kind(), content));
        return new Slots(List.copyOf(changed), 0, usable, active, stats, lines);
    }

    int count(String kind) { return (int) slots.stream().filter(slot -> slot.kind().equals(kind)).count(); }

    /**
     * The same with this many slots of one kind. Filled ones always stay.
     */
    Slots withCount(String kind, int amount) {
        List<Slot> changed = new ArrayList<>(slots);
        int count = count(kind);
        for (int i = changed.size() - 1; i >= 0 && count > amount; i--) {
            if (!changed.get(i).kind().equals(kind) || !changed.get(i).content().isEmpty()) continue;
            changed.remove(i);
            count--;
        }
        for (; count < amount; count++) changed.add(new Slot(kind, ItemStack.EMPTY));
        return of(changed);
    }
}
