package com.example.itemwright.forge;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/**
 * One line in the forge's window.
 *
 * @param id     which one it is, for when the player clicks it. Negative: there's nothing to do on the server,
 *               see the names below
 * @param ready  everything it needs is there
 * @param text   the name, then the small text (why it can't be done, or what it costs), then everything about it for when
 *               you point at it
 * @param grid   what to put where in the grid. Empty for something that's done on the anvil
 */
public record ForgeOption(int id, boolean ready, ItemStack icon, List<Component> text, List<ItemStack> grid) {
    /** Shows which blocks to place, what could be crafted, and what's being crafted now. */
    public static final int BLOCKS = -1, EXAMPLE = -2, IN_GRID = -3;

    public static final StreamCodec<RegistryFriendlyByteBuf, ForgeOption> CODEC = StreamCodec.composite(ByteBufCodecs.INT, ForgeOption::id,
            ByteBufCodecs.BOOL, ForgeOption::ready, ItemStack.OPTIONAL_STREAM_CODEC, ForgeOption::icon,
            ComponentSerialization.STREAM_CODEC.apply(ByteBufCodecs.list()), ForgeOption::text,
            ItemStack.OPTIONAL_LIST_STREAM_CODEC, ForgeOption::grid, ForgeOption::new);

    static ForgeOption of(int id, boolean ready, ItemStack icon, Component name, Component note, List<Component> details, List<ItemStack> grid) {
        List<Component> text = new java.util.ArrayList<>(List.of(name, note));
        text.addAll(details);
        return new ForgeOption(id, ready, icon, List.copyOf(text), grid);
    }

    public Component name() { return text.get(0); }

    public Component note() { return text.get(1); }

    public List<Component> details() { return text.subList(2, text.size()); }
}
