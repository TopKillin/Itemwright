package com.example.itemwright.item;

import com.example.itemwright.ItemwrightMod;
import com.example.itemwright.ModComponents;
import com.example.itemwright.slots.Slots;
import com.example.itemwright.slots.Slotting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** Listens to what happens in the game and passes it on to the skills of the items people hold and wear. Mobs can use them too. */
@EventBusSubscriber(modid = ItemwrightMod.MODID)
final class ItemEvents {
    private static final int REFRESH_TICKS = 20;

    /** After a reload this is another number, and then we look again if there are timers. */
    private static int known = -1;
    private static boolean anyTimers;

    /** Skills of everything that's in its own slot right now. */
    private static void fire(LivingEntity user, Trigger trigger, @Nullable LivingEntity other) {
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = user.getItemBySlot(slot);
            if (stack.isEmpty()) continue;
            // Players' items are looked at every second, but the ones of mobs aren't.
            if (!(user instanceof Player) && (trigger != Trigger.TIMER || user.tickCount % REFRESH_TICKS == 0)) Slotting.refresh(stack, user.getRandom());
            List<ItemSkill> skills = skillsOf(stack);
            if (skills.isEmpty() || slotOf(stack) != slot || ItemNeeds.missing(user, stack) != null) continue;
            for (ItemSkill skill : skills) {
                if (skill.trigger() != trigger) continue;
                if (trigger != Trigger.TIMER || user.tickCount % skill.every() == 0) skill.start().apply(user, other);
            }
        }
    }

    /** Its own, and those of what's in its slots. */
    private static List<ItemSkill> skillsOf(ItemStack stack) {
        ItemDefinition item = CustomItems.definitionOf(stack);
        List<ItemSkill> own = item == null ? List.of() : item.skills(), more = Slotting.skillsOf(stack);
        if (more.isEmpty()) return own;
        List<ItemSkill> all = new ArrayList<>(own);
        all.addAll(more);
        return all;
    }

    private static EquipmentSlot slotOf(ItemStack stack) {
        ItemDefinition item = CustomItems.definitionOf(stack);
        return item == null ? ItemDefinition.slotOf(stack) : item.slot();
    }

    @SubscribeEvent
    static void onDamaged(LivingDamageEvent.Post event) {
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide || HealthLoss.from(event) <= 0) return;
        LivingEntity attacker = event.getSource().getEntity() instanceof LivingEntity living && living != victim ? living : null;
        // Damage from a skill doesn't count as a hit, or a sword that does extra damage would never stop.
        if (attacker != null && !SkillReaders.isActing(attacker)) fire(attacker, Trigger.ATTACK, victim);
        if (victim.getHealth() > 0) fire(victim, Trigger.HURT, attacker);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    static void onDeath(LivingDeathEvent event) {
        if (!event.getEntity().level().isClientSide && event.getSource().getEntity() instanceof LivingEntity winner && winner != event.getEntity()) {
            fire(winner, Trigger.KILL, event.getEntity());
        }
    }

    @SubscribeEvent
    static void onTick(EntityTickEvent.Post event) {
        if (event.getEntity().level().isClientSide || !(event.getEntity() instanceof LivingEntity user) || !user.isAlive()) return;
        if (known != Items.generation()) {
            known = Items.generation();
            anyTimers = Slotting.hasTimers() || Items.all().values().stream().anyMatch(item -> item.hasSkill(Trigger.TIMER));
        }
        if (anyTimers && !user.isSpectator()) fire(user, Trigger.TIMER, null);
        if (user instanceof Player player && user.tickCount % REFRESH_TICKS == 0) CustomItems.refresh(player);
    }

    // ------------------------------------------------------------------ using

    private static boolean isUsable(ItemStack stack) {
        CustomItems.Tag tag = stack.get(ModComponents.ITEM.get());
        Slots slots = stack.get(ModComponents.SLOTS.get());
        return tag != null && tag.usable() || slots != null && slots.usable();
    }

    /** Runs on both sides. The player's game has to know that the item won't do what it normally does, like being thrown. */
    @SubscribeEvent
    static void onUse(PlayerInteractEvent.RightClickItem event) {
        if (!isUsable(event.getItemStack())) {
            if (!event.getLevel().isClientSide) reelIn(event.getEntity(), event.getItemStack());
            return;
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);
        if (event.getLevel().isClientSide || event.getEntity().isSpectator()) return;
        String missing = ItemNeeds.missing(event.getEntity(), event.getItemStack());
        if (missing != null) ItemNeeds.tell(event.getEntity(), event.getItemStack(), missing);
        else use(event.getEntity(), skillsOf(event.getItemStack()), event.getItemStack().getHoverName());
    }

    /** The line is still out now. The game pulls it in right after this. */
    private static void reelIn(Player player, ItemStack rod) {
        if (!(rod.getItem() instanceof FishingRodItem) || player.fishing == null) return;
        if (!(player.fishing.getHookedIn() instanceof LivingEntity caught) || !caught.isAlive() || ItemNeeds.missing(player, rod) != null) return;
        for (ItemSkill skill : skillsOf(rod)) {
            if (skill.trigger() == Trigger.HOOK) skill.start().apply(player, caught);
        }
    }

    private static void use(Player player, List<ItemSkill> skills, Component name) {
        long wait = Long.MAX_VALUE;
        for (ItemSkill skill : skills) {
            if (skill.trigger() == Trigger.USE) wait = Math.min(wait, skill.start().apply(player, null)); // those that aren't ready do nothing
        }
        if (wait == Long.MAX_VALUE) return;
        // Holding the button down for a moment shouldn't give messages all the time.
        if (wait > 10) player.displayClientMessage(Component.empty().append(name).append(": " + (wait + 19) / 20 + "s"), true);
    }

    /**
     * Doors and chests still open, but the item itself doesn't get placed and doesn't plough the ground.
     * Custom items that are really blocks can't be placed at all, because you'd get a normal one back.
     */
    @SubscribeEvent
    static void onUseOnBlock(PlayerInteractEvent.RightClickBlock event) {
        ItemStack stack = event.getItemStack();
        if (isUsable(stack) || stack.has(ModComponents.ITEM.get()) && stack.getItem() instanceof BlockItem) event.setUseItem(TriState.FALSE);
    }

    @SubscribeEvent
    static void onConsumed(LivingEntityUseItemEvent.Finish event) {
        LivingEntity user = event.getEntity();
        ItemDefinition item = user.level().isClientSide ? null : CustomItems.definitionOf(event.getItem());
        if (item == null || ItemNeeds.missing(user, event.getItem()) != null) return;
        for (ItemSkill skill : item.skills()) {
            if (skill.trigger() == Trigger.CONSUME) skill.start().apply(user, null);
        }
    }

    private ItemEvents() {}
}
