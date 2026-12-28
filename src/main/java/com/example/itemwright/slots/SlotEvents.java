package com.example.itemwright.slots;

import com.example.itemwright.ItemwrightMod;
import com.example.itemwright.ModComponents;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.ItemAttributeModifierEvent;
import net.neoforged.neoforge.event.ItemStackedOnOtherEvent;

/** Putting things in slots and taking them out: right-click on the item while holding them with the mouse, like with a bundle. */
@EventBusSubscriber(modid = ItemwrightMod.MODID)
final class SlotEvents {

    /**
     * Runs on both sides. Normally the server decides, and corrects the player's game if that did something else. But in the
     * creative inventory it only runs on the player's side.
     */
    @SubscribeEvent
    static void onClick(ItemStackedOnOtherEvent event) {
        ItemStack held = event.getCarriedItem(), gear = event.getStackedOnItem();
        if (event.getClickAction() != ClickAction.SECONDARY || held.isEmpty() || gear.isEmpty()) return;
        Slots slots = gear.get(ModComponents.SLOTS.get());
        // Not in slots you can only take from, like the result of crafting: that isn't yours yet.
        if (slots == null || !event.getSlot().allowModification(event.getPlayer())) return;
        Player player = event.getPlayer();
        boolean here = player.level().isClientSide;
        SlotRules rules = here ? SlotRules.client : Slotting.rules();
        SlotRules.Piece piece = rules.pieceOf(held);
        SlotRules.Tool tool = piece == null ? rules.toolOf(held) : null;
        if (piece != null && slots.slots().stream().anyMatch(slot -> rules.fitsByHand(piece, slot.kind()))) putIn(player, held, gear, slots, piece, rules);
        else if (tool == null || !takeOut(player, held, gear, slots, tool)) return;

        event.setCanceled(true);
        event.getCarriedSlotAccess().set(held.isEmpty() ? ItemStack.EMPTY : held);
        if (!here) Slotting.refresh(gear, player.getRandom());
        event.getSlot().setChanged();
    }

    private static void putIn(Player player, ItemStack held, ItemStack gear, Slots slots, SlotRules.Piece piece, SlotRules rules) {
        for (int i = 0; i < slots.slots().size(); i++) {
            Slots.Slot slot = slots.slots().get(i);
            if (!slot.content().isEmpty() || !rules.fitsByHand(piece, slot.kind())) continue;
            gear.set(ModComponents.SLOTS.get(), slots.with(i, held.split(1)));
            sound(player, SoundEvents.AMETHYST_BLOCK_PLACE, 1);
            return;
        }
        sound(player, SoundEvents.DISPENSER_FAIL, 1); // all full
    }

    /** @return false if there's nothing it can take out */
    private static boolean takeOut(Player player, ItemStack held, ItemStack gear, Slots slots, SlotRules.Tool tool) {
        for (int i = slots.slots().size() - 1; i >= 0; i--) {
            Slots.Slot slot = slots.slots().get(i);
            if (slot.content().isEmpty() || !tool.worksOn(slot.kind())) continue;
            // Luck and other places in the inventory are involved, so here the player's game waits for the server.
            if (player.level().isClientSide && !player.hasInfiniteMaterials()) return true;
            ItemStack content = slot.content().copy();
            boolean broken = player.getRandom().nextFloat() < tool.breaks();
            if (!broken && !player.getInventory().add(content)) {
                sound(player, SoundEvents.DISPENSER_FAIL, 1); // no room for it
                return true;
            }
            gear.set(ModComponents.SLOTS.get(), slots.with(i, ItemStack.EMPTY));
            if (tool.usedUp() && !player.hasInfiniteMaterials()) held.shrink(1);
            sound(player, broken ? SoundEvents.AMETHYST_BLOCK_BREAK : SoundEvents.AMETHYST_BLOCK_CHIME, 1);
            return true;
        }
        return false;
    }

    /** Heard by everyone nearby. The player's own game plays it by itself. */
    private static void sound(Player player, SoundEvent sound, float pitch) { player.playSound(sound, 0.8f, pitch); }

    /** Adds the stats while the game looks at the item. That way nothing about the item itself changes, and they go away again. */
    @SubscribeEvent
    static void onStats(ItemAttributeModifierEvent event) {
        Slots slots = event.getItemStack().get(ModComponents.SLOTS.get());
        if (slots != null) slots.stats().modifiers().forEach(each -> event.addModifier(each.attribute(), each.modifier(), each.slot()));
    }

    private SlotEvents() {}
}
