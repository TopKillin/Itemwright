package com.example.itemwright.client;

import com.example.itemwright.ItemwrightMod;
import com.example.itemwright.ModTabs;
import com.example.itemwright.forge.Forges;
import com.example.itemwright.network.ItemListPayload;
import com.example.itemwright.slots.SlotRules;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.CreativeModeTab;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

import java.util.List;
import java.util.Map;

/** The items of the server you're playing on, for the creative menu. */
@EventBusSubscriber(modid = ItemwrightMod.MODID, value = Dist.CLIENT)
public final class ClientItems {
    public static void receive(ItemListPayload payload) {
        ItemwrightMod.clientItems = payload.items();
        SlotRules.client = payload.slots();
        Forges.client = payload.forges();
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) return; // it's filled when the menu opens
        ModTabs.ITEMS.get().buildContents(new CreativeModeTab.ItemDisplayParameters(minecraft.level.enabledFeatures(),
                minecraft.player.canUseGameMasterBlocks(), minecraft.level.registryAccess()));
    }

    @SubscribeEvent
    static void onLeave(ClientPlayerNetworkEvent.LoggingOut event) {
        ItemwrightMod.clientItems = Map.of();
        SlotRules.client = SlotRules.NONE;
        Forges.client = List.of();
    }

    private ClientItems() {}
}
