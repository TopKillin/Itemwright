package com.example.itemwright.item;

import com.example.itemwright.ItemwrightMod;
import com.example.itemwright.config.Needs;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Items that only some players can use, see {@link Needs}. Others can carry, hold and wear them, but get no stats and no
 * skills. Mobs and players in Creative can use everything.
 */
@EventBusSubscriber(modid = ItemwrightMod.MODID)
public final class ItemNeeds {
    /** The items that give nothing to whoever has them on right now. */
    private static final Map<UUID, Map<EquipmentSlot, String>> USELESS = new HashMap<>();

    /** Why this one can't use it. Null if they can. */
    @Nullable
    static String missing(LivingEntity user, ItemStack stack) {
        ItemDefinition item = user instanceof ServerPlayer ? CustomItems.definitionOf(stack) : null;
        return item == null ? null : missing((ServerPlayer) user, item.needs());
    }

    @Nullable
    public static String missing(ServerPlayer player, Needs needs) { return needs.isEmpty() || player.isCreative() ? null : needs.missing(player); }

    static void tell(Player player, ItemStack stack, String missing) {
        player.displayClientMessage(Component.empty().append(stack.getHoverName()).append(": " + missing), true);
    }

    /**
     * The game adds the stats of an item again when anything about it changes, like its damage. So this looks every tick,
     * right after the game did that.
     */
    @SubscribeEvent
    static void onTick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = player.getItemBySlot(slot);
            String missing = missing(player, stack);
            Map<EquipmentSlot, String> useless = USELESS.get(player.getUUID());
            if (missing != null) {
                String id = CustomItems.idOf(stack);
                stack.forEachModifier(slot, (attribute, modifier) -> {
                    AttributeInstance stat = player.getAttribute(attribute);
                    if (stat != null) stat.removeModifier(modifier.id());
                });
                if (useless == null) USELESS.put(player.getUUID(), useless = new EnumMap<>(EquipmentSlot.class));
                if (!id.equals(useless.put(slot, id)) && CustomItems.definitionOf(stack).slot() == slot) tell(player, stack, missing);
            } else if (useless != null && useless.remove(slot) != null) {
                // They can use it now, or it's another item. That one's stats may be there already.
                stack.forEachModifier(slot, (attribute, modifier) -> {
                    AttributeInstance stat = player.getAttribute(attribute);
                    if (stat != null && !stat.hasModifier(modifier.id())) stat.addTransientModifier(modifier);
                });
            }
        }
    }

    /** A new body, with new stats. */
    @SubscribeEvent
    static void onRespawn(PlayerEvent.PlayerRespawnEvent event) { USELESS.remove(event.getEntity().getUUID()); }

    @SubscribeEvent
    static void onLeave(PlayerEvent.PlayerLoggedOutEvent event) { USELESS.remove(event.getEntity().getUUID()); }

    private ItemNeeds() {}
}
