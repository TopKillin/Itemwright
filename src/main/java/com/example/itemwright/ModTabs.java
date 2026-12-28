package com.example.itemwright;

import com.example.itemwright.forge.Forges;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** The page in the creative menu with the forge and all custom items. */
public final class ModTabs {
    static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ItemwrightMod.MODID);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> ITEMS = TABS.register("items", () -> CreativeModeTab.builder()
            .title(Component.literal("Itemwright"))
            .icon(Items.GOLDEN_SWORD::getDefaultInstance)
            .displayItems((parameters, output) -> {
                output.accept(Forges.ITEM);
                ItemwrightMod.clientItems.values().forEach(stack -> output.accept(stack.copyWithCount(1)));
            })
            .build());

    private ModTabs() {}
}
