package com.example.itemwright.api;

import com.example.itemwright.ItemwrightMod;
import com.example.itemwright.config.Problems;
import com.example.itemwright.item.CustomItems;
import com.example.itemwright.item.ItemDefinition;
import com.example.itemwright.item.Items;
import com.example.itemwright.item.SkillReaders;
import com.example.itemwright.slots.Slotting;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.yaml.snakeyaml.nodes.Node;

import javax.annotation.Nullable;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Predicate;

/**
 * What other mods can use. These methods keep their names and types, so a mod can also find them by name while the game
 * runs ("reflection") and work without Itemwright.
 *
 * Items are loaded when a world starts, before other mods get the normal {@code ServerAboutToStartEvent}.
 */
public final class ItemwrightApi {
    /** The ids of all items. */
    public static Set<String> ids() { return Items.all().keySet(); }

    /** One new item, or an empty stack if there's no item with this id. */
    public static ItemStack create(String id) {
        ItemDefinition item = Items.all().get(id);
        return item == null ? ItemStack.EMPTY : item.stack().copy();
    }

    /** The id of a custom item, also if it's damaged or renamed. Null for a normal item. */
    @Nullable
    public static String idOf(ItemStack stack) { return CustomItems.idOf(stack); }

    /** For a player's own game: one of every item on the server. Don't change them. */
    public static Map<String, ItemStack> clientItems() { return ItemwrightMod.clientItems; }

    /** How many slots an item has of every kind. */
    public static Map<String, Integer> slots(ItemStack stack) { return Slotting.slotsOf(stack); }

    /**
     * Changes how many slots of one kind an item has, for example when it's forged. Filled ones always stay. This works for
     * any item that can't be stacked.
     *
     * @return false if this item can't have them: there is no such kind, or there would be too many
     */
    public static boolean setSlots(ItemStack stack, String kind, int amount) { return Slotting.setSlots(stack, kind, amount); }

    /** How much of every attunement the things in its slots give. */
    public static Map<String, Integer> attunements(ItemStack stack) { return Slotting.pointsOf(stack); }

    /** Reads the files again. Answers what's wrong with them. */
    public static List<String> reload(MinecraftServer server) {
        Items.reload(server);
        return problems();
    }

    /** The same with files from another folder, for tests. */
    public static List<String> reload(MinecraftServer server, Path folder) {
        Items.reload(server, folder);
        return problems();
    }

    public static List<String> problems() { return Items.problems().stream().map(Problems.Problem::toString).toList(); }

    /** Runs every time the items were read again, but not when a world starts. Their skills aren't there yet at that moment. */
    public static void onReload(Runnable listener) { Items.onChange(listener); }

    /** Reads one skill of an item. */
    @FunctionalInterface
    public interface SkillReader {
        /**
         * @param item    the id of the item
         * @param number  the how many-th skill of the item it is, from 1
         * @param file    the name of the file, for messages
         * @param where   the place in the file, for messages
         * @param skill   everything written for this skill, including {@code when}
         * @param problem call this with every mistake, and whether it stops the skill from working
         * @return does the skill, for the user and whoever is on the other side (may be null). It answers how many ticks
         *         the user still had to wait. With more than 0, nothing happened. Null if the skill has a mistake
         */
        @Nullable
        BiFunction<LivingEntity, LivingEntity, Long> read(String item, int number, String file, String where, Node skill, BiConsumer<String, Boolean> problem);
    }

    /**
     * Lets another mod do the skills that have this option. Call it while the game is loading.
     *
     * @param acting true while one of those skills, used by this creature, is doing its thing. Damage doesn't count as a hit then
     */
    public static void addSkills(String option, SkillReader reader, Predicate<LivingEntity> acting) {
        SkillReaders.add(option, (item, number, trigger, node) ->
                reader.read(item, number, node.file(), node.where(), node.raw(), node.problems()::add), acting);
    }

    private ItemwrightApi() {}
}
