package com.example.itemwright.client;

import com.example.itemwright.ItemwrightMod;
import com.example.itemwright.ModComponents;
import com.example.itemwright.slots.SlotRules;
import com.example.itemwright.slots.Slots;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

import java.util.ArrayList;
import java.util.List;

/** What you see when you point at something with slots, or something that fits in one. */
@EventBusSubscriber(modid = ItemwrightMod.MODID, value = Dist.CLIENT)
final class SlotText {
    @SubscribeEvent
    static void onTooltip(ItemTooltipEvent event) {
        List<Component> lines = new ArrayList<>();
        Slots slots = event.getItemStack().get(ModComponents.SLOTS.get());
        if (slots != null) lines.addAll(slots.lines());
        SlotRules rules = SlotRules.client;
        SlotRules.Piece piece = rules.pieceOf(event.getItemStack());
        if (piece != null) {
            piece.gives().forEach((id, amount) -> lines.add(gray("+" + amount + " ").append(rules.attunements().getOrDefault(id, Component.literal(id)))));
            MutableComponent fits = gray("Fits in: ");
            for (int i = 0; i < piece.kinds().size(); i++) {
                String kind = piece.kinds().get(i);
                fits.append(i == 0 ? "" : ", ").append(rules.kinds().getOrDefault(kind, Component.literal(kind)));
                if (rules.forgeOnly().contains(kind)) fits.append(" (in a forge)");
            }
            lines.add(fits);
        }
        // Right under the name.
        event.getToolTip().addAll(Math.min(1, event.getToolTip().size()), lines);
    }

    private static MutableComponent gray(String text) { return Component.literal(text).withStyle(ChatFormatting.GRAY); }

    private SlotText() {}
}
