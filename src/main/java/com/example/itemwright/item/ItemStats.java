package com.example.itemwright.item;

import com.example.itemwright.ItemwrightMod;
import com.example.itemwright.config.ConfigNode;
import com.example.itemwright.config.GameLookup;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The {@code stats} of an item. A plain number replaces what the normal item has, so "damage: 9" on a sword means it says
 * 9 damage, not 9 more. A percentage comes on top of everything else the wearer has.
 */
public final class ItemStats {
    /** One line of {@code stats}. */
    public record Stat(Holder<Attribute> attribute, double number, boolean percent) {}

    /** @param times how often it counts */
    public record Total(Stat stat, int times) {}

    private static final Map<String, Holder<Attribute>> NAMES = new LinkedHashMap<>();

    static {
        NAMES.put("damage", Attributes.ATTACK_DAMAGE);
        NAMES.put("attack-speed", Attributes.ATTACK_SPEED);
        NAMES.put("health", Attributes.MAX_HEALTH);
        NAMES.put("armor", Attributes.ARMOR);
        NAMES.put("armor-toughness", Attributes.ARMOR_TOUGHNESS);
        NAMES.put("knockback-resistance", Attributes.KNOCKBACK_RESISTANCE);
        NAMES.put("speed", Attributes.MOVEMENT_SPEED);
        NAMES.put("jump", Attributes.JUMP_STRENGTH);
        NAMES.put("reach", Attributes.ENTITY_INTERACTION_RANGE);
        NAMES.put("mining-speed", Attributes.BLOCK_BREAK_SPEED);
        NAMES.put("luck", Attributes.LUCK);
        NAMES.put("scale", Attributes.SCALE);
    }

    static void read(ConfigNode node, String id, ItemStack stack, EquipmentSlot slot, GameLookup lookup) {
        if (!node.has("stats")) return;
        List<ItemAttributeModifiers.Entry> entries = new ArrayList<>(stack.getAttributeModifiers().modifiers());
        for (Stat stat : parse(node, lookup)) add(entries, stat, id, slot);
        stack.set(DataComponents.ATTRIBUTE_MODIFIERS, new ItemAttributeModifiers(List.copyOf(entries), true));
    }

    /** Reads the {@code stats} option. Problems are noted on the node. */
    public static List<Stat> parse(ConfigNode node, GameLookup lookup) {
        List<Stat> found = new ArrayList<>();
        ConfigNode stats = node.get("stats");
        if (stats == null) return found;
        if (!stats.isMap()) {
            stats.error("stats are written like { damage: 9, health: 4, speed: 10% }");
            return found;
        }
        for (Map.Entry<String, Holder<Attribute>> name : NAMES.entrySet()) {
            ConfigNode.Amount amount = stats.amount(name.getKey());
            if (amount != null) found.add(new Stat(name.getValue(), amount.number(), amount.percent()));
        }
        ConfigNode more = stats.get("attributes");
        if (more != null) {
            if (!more.isMap()) more.error("attributes are written like { generic.step_height: 1 }");
            for (String key : more.keys()) {
                Holder<Attribute> attribute = lookup.find(more.get(key), key, BuiltInRegistries.ATTRIBUTE, "attribute");
                ConfigNode.Amount amount = more.amount(key);
                if (attribute != null && amount != null) found.add(new Stat(attribute, amount.number(), amount.percent()));
            }
        }
        stats.finish();
        return found;
    }

    /** Stats that all come on top of what an item has, added up. {@code source} has to be different for everything on one item. */
    public static ItemAttributeModifiers modifiers(String source, List<Total> stats, EquipmentSlot slot) {
        Map<ResourceLocation, ItemAttributeModifiers.Entry> entries = new LinkedHashMap<>();
        for (Total total : stats) {
            Stat stat = total.stat();
            // The slot is in the name, because every modifier on a player needs its own.
            ResourceLocation name = name(source + "/" + slot.getName(), stat);
            double value = (stat.percent() ? stat.number() / 100 : stat.number()) * total.times();
            ItemAttributeModifiers.Entry before = entries.get(name);
            if (before != null) value += before.modifier().amount();
            entries.put(name, entry(stat, name, value, slot));
        }
        return entries.isEmpty() ? ItemAttributeModifiers.EMPTY : new ItemAttributeModifiers(List.copyOf(entries.values()), true);
    }

    private static ResourceLocation name(String source, Stat stat) {
        return ResourceLocation.fromNamespaceAndPath(ItemwrightMod.MODID,
                source + "/" + stat.attribute().unwrapKey().orElseThrow().location().getPath() + (stat.percent() ? "_percent" : ""));
    }

    private static ItemAttributeModifiers.Entry entry(Stat stat, ResourceLocation name, double value, EquipmentSlot slot) {
        return new ItemAttributeModifiers.Entry(stat.attribute(), new AttributeModifier(name, value,
                stat.percent() ? AttributeModifier.Operation.ADD_MULTIPLIED_BASE : AttributeModifier.Operation.ADD_VALUE), EquipmentSlotGroup.bySlot(slot));
    }

    private static void add(List<ItemAttributeModifiers.Entry> entries, Stat stat, String id, EquipmentSlot slot) {
        Holder<Attribute> attribute = stat.attribute();
        boolean total = !stat.percent();
        if (total) entries.removeIf(entry -> entry.attribute().is(attribute) && entry.modifier().operation() == AttributeModifier.Operation.ADD_VALUE);
        // The game adds these two to what an empty hand has: 1 damage and 4 attack speed.
        boolean weapon = total && slot == EquipmentSlot.MAINHAND;
        ResourceLocation usual = !weapon ? null : attribute.is(Attributes.ATTACK_DAMAGE) ? Item.BASE_ATTACK_DAMAGE_ID
                : attribute.is(Attributes.ATTACK_SPEED) ? Item.BASE_ATTACK_SPEED_ID : null;
        double value = total ? stat.number() : stat.number() / 100;
        if (usual != null) value -= attribute.is(Attributes.ATTACK_DAMAGE) ? 1 : 4;
        // Every modifier on a player needs its own name, or one item would switch off another.
        ResourceLocation name = usual != null ? usual : name(id, stat);
        entries.add(entry(stat, name, value, slot));
    }

    private ItemStats() {}
}
