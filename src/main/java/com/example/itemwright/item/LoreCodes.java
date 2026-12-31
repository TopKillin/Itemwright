package com.example.itemwright.item;

import com.example.itemwright.ItemwrightMod;
import com.example.itemwright.config.Placeholders;
import com.example.itemwright.network.LoreCodesPayload;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.component.ItemLore;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Matcher;

/**
 * Tells players' games what the codes in lore stand for right now, like {@code %player:mana%}.
 *
 * The items themselves keep the code. If the lore changed all the time, items wouldn't stack and would bob up and down in
 * your hand.
 */
@EventBusSubscriber(modid = ItemwrightMod.MODID)
public final class LoreCodes {
    private static final int EVERY = 10;

    /** After a reload this is another number, and then we look again which codes there are. */
    private static int known = -1;
    private static Set<String> codes = Set.of();
    private static final Map<UUID, Map<String, String>> SENT = new HashMap<>();

    /** Every code that's in the lore of an item. */
    static Set<String> codes() {
        if (known == Items.generation()) return codes;
        known = Items.generation();
        Set<String> found = new TreeSet<>();
        for (ItemDefinition item : Items.all().values()) {
            for (Component line : item.stack().getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines()) {
                Matcher code = Placeholders.CODE.matcher(line.getString());
                while (code.find()) found.add(code.group());
            }
        }
        SENT.clear();
        return codes = Set.copyOf(found);
    }

    static Map<String, String> valuesFor(ServerPlayer player) {
        Map<String, String> values = new TreeMap<>();
        for (String code : codes()) values.put(code, Placeholders.valueOf(code, player));
        return values;
    }

    @SubscribeEvent
    static void onTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.tickCount % EVERY != 0 || codes().isEmpty()) return;
        Map<String, String> values = valuesFor(player);
        if (!values.equals(SENT.put(player.getUUID(), values))) PacketDistributor.sendToPlayer(player, new LoreCodesPayload(values));
    }

    @SubscribeEvent
    static void onLeave(PlayerEvent.PlayerLoggedOutEvent event) { SENT.remove(event.getEntity().getUUID()); }

    private LoreCodes() {}
}
