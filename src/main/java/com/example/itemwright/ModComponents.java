package com.example.itemwright;

import com.example.itemwright.item.CustomItems;
import com.example.itemwright.slots.Slots;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

/** "Data components" are the game's way to store things on an item, like its name or damage. */
public final class ModComponents {
    static final DeferredRegister.DataComponents COMPONENTS = DeferredRegister.createDataComponents(
            Registries.DATA_COMPONENT_TYPE, ItemwrightMod.MODID);

    /** Marks a custom item. */
    public static final Supplier<DataComponentType<CustomItems.Tag>> ITEM = COMPONENTS.registerComponentType("item",
            builder -> builder.persistent(CustomItems.Tag.CODEC).networkSynchronized(CustomItems.Tag.STREAM_CODEC));

    /** The slots of an item and what's in them. Items that aren't ours can have them too. */
    public static final Supplier<DataComponentType<Slots>> SLOTS = COMPONENTS.registerComponentType("slots",
            builder -> builder.persistent(Slots.CODEC).networkSynchronized(Slots.STREAM_CODEC));

    static {
        // Custom items used to be a part of Mobwright. This way the ones in old worlds are still recognised.
        COMPONENTS.addAlias(ResourceLocation.fromNamespaceAndPath("mobwright", "item"), ResourceLocation.fromNamespaceAndPath(ItemwrightMod.MODID, "item"));
    }

    private ModComponents() {}
}
