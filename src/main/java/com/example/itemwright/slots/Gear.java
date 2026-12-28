package com.example.itemwright.slots;

import com.example.itemwright.config.ConfigNode;
import com.example.itemwright.config.GameLookup;
import com.example.itemwright.item.CustomItems;
import com.example.itemwright.item.ItemDefinition;
import com.example.itemwright.item.Items;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ElytraItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.TridentItem;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * What kind of thing an item is. In the files you can write a word ({@code sword}), a tag ({@code "#minecraft:swords"}),
 * an item ({@code othermod:ruby_sword}) or the id of one of your own items.
 */
public final class Gear {
    /** The words that work for items of the game and of other mods. Your own items can have any word, with {@code gear:}. */
    static final List<String> WORDS = List.of("weapon", "sword", "axe", "bow", "crossbow", "trident", "mace",
            "tool", "pickaxe", "shovel", "hoe", "armor", "helmet", "chestplate", "leggings", "boots", "shield", "elytra", "rod");

    /** The words for this item. On a player's own game, the words of custom items aren't known. */
    public static Set<String> wordsOf(ItemStack stack) {
        ItemDefinition custom = CustomItems.definitionOf(stack);
        if (custom != null && !custom.options().gear().isEmpty()) return custom.options().gear();
        Set<String> words = new HashSet<>();
        if (stack.is(ItemTags.SWORDS)) words.addAll(List.of("sword", "weapon"));
        if (stack.is(ItemTags.AXES)) words.addAll(List.of("axe", "weapon", "tool"));
        if (stack.is(ItemTags.PICKAXES)) words.addAll(List.of("pickaxe", "tool"));
        if (stack.is(ItemTags.SHOVELS)) words.addAll(List.of("shovel", "tool"));
        if (stack.is(ItemTags.HOES)) words.addAll(List.of("hoe", "tool"));
        Item item = stack.getItem();
        if (item instanceof BowItem) words.addAll(List.of("bow", "weapon"));
        if (item instanceof CrossbowItem) words.addAll(List.of("crossbow", "weapon"));
        if (item instanceof TridentItem) words.addAll(List.of("trident", "weapon"));
        if (item instanceof MaceItem) words.addAll(List.of("mace", "weapon"));
        if (item instanceof ShieldItem) words.add("shield");
        if (item instanceof FishingRodItem) words.add("rod");
        if (item instanceof ElytraItem) words.add("elytra");
        else {
            EquipmentSlot slot = ItemDefinition.slotOf(stack);
            String piece = switch (slot) {
                case HEAD -> "helmet";
                case CHEST -> "chestplate";
                case LEGS -> "leggings";
                case FEET -> "boots";
                default -> null;
            };
            if (piece != null) words.addAll(List.of(piece, "armor"));
        }
        return words;
    }

    /** How well an entry from a file fits this item: 3 for exactly this item, 2 for a tag, 1 for a word, and 0 if it doesn't. */
    public static int match(String entry, ItemStack stack, Set<String> words) {
        if (entry.startsWith("#")) {
            ResourceLocation tag = ResourceLocation.tryParse(entry.substring(1));
            return tag != null && stack.is(TagKey.create(Registries.ITEM, tag)) ? 2 : 0;
        }
        if (WORDS.contains(entry)) return words.contains(entry) ? 1 : 0;
        String custom = CustomItems.idOf(stack);
        if (custom != null) return entry.equals(custom) || entry.equals("itemwright:" + custom) ? 3 : words.contains(entry) ? 1 : 0;
        ResourceLocation id = ResourceLocation.tryParse(entry);
        return id != null && id.equals(BuiltInRegistries.ITEM.getKey(stack.getItem())) ? 3 : 0;
    }

    /** Warns about something that doesn't exist. Only call this when everything is loaded. */
    public static void check(ConfigNode node, String entry, boolean words) {
        Set<String> ours = new HashSet<>(Items.all().keySet());
        if (words) {
            ours.addAll(WORDS);
            Items.all().values().forEach(item -> ours.addAll(item.options().gear()));
        }
        if (ours.contains(entry) || entry.startsWith("itemwright:") && ours.contains(entry.substring("itemwright:".length()))) return;
        if (entry.startsWith("#")) {
            ResourceLocation tag = ResourceLocation.tryParse(entry.substring(1));
            if (tag == null || BuiltInRegistries.ITEM.getTag(TagKey.create(Registries.ITEM, tag)).isEmpty()) node.warn("there is no item tag called '" + entry + "'");
            return;
        }
        ResourceLocation id = ResourceLocation.tryParse(entry);
        if (id != null && BuiltInRegistries.ITEM.containsKey(id)) return;
        node.warn("there is no item" + (words ? " or kind of gear" : "") + " called '" + entry + "'."
                + GameLookup.closest(entry, BuiltInRegistries.ITEM.keySet(), ours));
    }

    private Gear() {}
}
