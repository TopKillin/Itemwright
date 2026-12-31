package com.example.itemwright.client;

import com.example.itemwright.ItemwrightMod;
import com.example.itemwright.config.Placeholders;
import com.example.itemwright.item.CustomItems;
import com.example.itemwright.network.LoreCodesPayload;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

import java.util.Map;
import java.util.regex.Matcher;

/** Fills in codes like {@code %player:mana%} when you point at an item. */
@EventBusSubscriber(modid = ItemwrightMod.MODID, value = Dist.CLIENT)
public final class LoreText {
    private static Map<String, String> values = Map.of();

    public static void receive(LoreCodesPayload payload) { values = payload.values(); }

    @SubscribeEvent(priority = EventPriority.LOW)
    static void onTooltip(ItemTooltipEvent event) {
        if (!CustomItems.isCustom(event.getItemStack())) return;
        event.getToolTip().replaceAll(line -> Placeholders.CODE.matcher(line.getString()).find() ? fill(line) : line);
    }

    /** The same text with the same colors. */
    private static Component fill(Component text) {
        MutableComponent result = text.getContents() instanceof PlainTextContents plain
                ? Component.literal(Placeholders.CODE.matcher(plain.text()).replaceAll(code -> Matcher.quoteReplacement(values.getOrDefault(code.group(), "..."))))
                : MutableComponent.create(text.getContents());
        result.setStyle(text.getStyle());
        text.getSiblings().forEach(part -> result.append(fill(part)));
        return result;
    }

    @SubscribeEvent
    static void onLeave(ClientPlayerNetworkEvent.LoggingOut event) { values = Map.of(); }

    private LoreText() {}
}
