package com.example.itemwright.item;

import net.minecraft.world.entity.LivingEntity;

import java.util.function.BiFunction;

/**
 * Something an item does. Itemwright only knows when. What happens is up to another mod: Spellwright for {@code spell:},
 * Mobwright for {@code do:}.
 *
 * @param every ticks between two times (only used by TIMER)
 * @param start does it, for the user and whoever is on the other side (may be null). It answers how many ticks the user
 *              still had to wait. With more than 0, nothing happened
 */
public record ItemSkill(Trigger trigger, int every, BiFunction<LivingEntity, LivingEntity, Long> start) {}
