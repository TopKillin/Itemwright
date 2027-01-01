package com.example.itemwright.item;

import com.example.itemwright.ModComponents;
import com.example.itemwright.config.ConfigNode;
import com.example.itemwright.config.GameLookup;
import com.example.itemwright.config.Needs;
import com.example.itemwright.config.Placeholders;
import com.example.itemwright.config.Suggest;
import com.example.itemwright.config.TextColors;
import com.example.itemwright.link.RolesLink;
import com.example.itemwright.slots.SlotOptions;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.Unbreakable;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * One item from config/itemwright/items.
 *
 * @param stack  one of it, finished. Make copies, never give this one away
 * @param slot   where it has to be for its skills and stats to work
 * @param options what it has to do with slots
 * @param needs  which players can use it
 * @param written the skills as they are in the file. Other mods read those, once everything they use is there
 * @param skills  what it can do
 */
public record ItemDefinition(String id, String file, ItemStack stack, EquipmentSlot slot, SlotOptions options, Needs needs,
                             List<ConfigNode> written, List<ItemSkill> skills) {
    /** What the file decides. Everything else on an item, like damage or the name from an anvil, belongs to the player. */
    static final Set<DataComponentType<?>> FROM_FILE = Set.of(DataComponents.ITEM_NAME, DataComponents.LORE,
            DataComponents.ATTRIBUTE_MODIFIERS, DataComponents.UNBREAKABLE, DataComponents.MAX_DAMAGE, DataComponents.MAX_STACK_SIZE,
            DataComponents.ENCHANTMENT_GLINT_OVERRIDE, DataComponents.RARITY, DataComponents.CUSTOM_MODEL_DATA,
            DataComponents.FIRE_RESISTANT, DataComponents.FOOD, ModComponents.ITEM.get());

    /** Goes up when the same file gives a different item, so that items people already have are made again. */
    private static final int FORMAT = 1;

    public ItemDefinition withSkills(List<ItemSkill> found) { return new ItemDefinition(id, file, stack, slot, options, needs, written, List.copyOf(found)); }

    private static boolean hasTrigger(ConfigNode node, Trigger trigger) {
        return node.items("skills").stream().map(skill -> skill.get("when"))
                .anyMatch(when -> when != null && when.isValue() && trigger.id().equals(when.asText()));
    }

    public boolean hasSkill(Trigger trigger) { return skills.stream().anyMatch(skill -> skill.trigger() == trigger); }

    /**
     * Reads everything except the skills. Problems are noted on the node, and then the result must not be used.
     *
     * @param checks gets everything that can only be checked when all files are read
     */
    @Nullable
    public static ItemDefinition parse(String id, ConfigNode node, GameLookup lookup, List<Runnable> checks) {
        if (!node.isMap()) {
            node.error("an item needs options under it, like 'item: diamond_sword'");
            return null;
        }
        if (BuiltInRegistries.ITEM.containsKey(ResourceLocation.withDefaultNamespace(id))) {
            node.error("there is already a normal item called '" + id + "'. Give yours another id");
            return null;
        }
        if (node.requiredText("item") == null) return null;
        ItemStack stack = lookup.normalItem(node.get("item"));
        if (stack == null) return null;

        String name = node.text("name", null);
        if (name != null && Placeholders.CODE.matcher(name).find()) node.get("name").warn("codes like %player:health% only work in the lore, not in the name");
        if (name != null) stack.set(DataComponents.ITEM_NAME, TextColors.parse(name));
        List<Component> lore = new ArrayList<>();
        for (ConfigNode line : node.items("lore")) {
            String text = line.asText();
            Placeholders.check(line);
            // Without this the game makes it purple and slanted.
            if (text != null) lore.add(Component.empty().withStyle(style -> style.withItalic(false).withColor(ChatFormatting.GRAY)).append(TextColors.parse(text)));
        }
        Needs needs = Needs.parse(node);
        // A code, so everyone sees in green or red what they have themselves.
        if (!needs.isEmpty() && RolesLink.source != null) lore.add(Component.literal(Placeholders.needsOf(id)).withStyle(style -> style.withItalic(false).withColor(ChatFormatting.GRAY)));
        if (lore.size() > ItemLore.MAX_LINES) node.get("lore").error("an item can have at most " + ItemLore.MAX_LINES + " lines");
        else if (!lore.isEmpty()) stack.set(DataComponents.LORE, new ItemLore(lore));

        if (node.bool("unbreakable", false)) stack.set(DataComponents.UNBREAKABLE, new Unbreakable(true));
        if (node.has("durability")) {
            stack.set(DataComponents.MAX_STACK_SIZE, 1); // things that wear out can't be stacked
            stack.set(DataComponents.MAX_DAMAGE, node.integer("durability", 1, 1, 1000000));
            stack.set(DataComponents.DAMAGE, 0);
        }
        if (node.has("glow")) stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, node.bool("glow", true));
        if (node.bool("fire-proof", false)) stack.set(DataComponents.FIRE_RESISTANT, Unit.INSTANCE);
        if (node.has("model-data")) stack.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(node.integer("model-data", 0, 0, 16777216)));
        String rarity = node.text("rarity", null);
        if (rarity != null) {
            List<String> names = Arrays.stream(Rarity.values()).map(each -> each.name().toLowerCase(Locale.ROOT)).toList();
            if (names.contains(rarity)) stack.set(DataComponents.RARITY, Rarity.values()[names.indexOf(rarity)]);
            else node.get("rarity").error("rarity must be one of " + String.join(", ", names) + "." + Suggest.closest(rarity, names));
        }
        String color = node.text("color", null);
        if (color != null) {
            if (color.matches("#[0-9a-fA-F]{6}")) stack.set(DataComponents.DYED_COLOR, new DyedItemColor(Integer.parseInt(color.substring(1), 16), false));
            else node.get("color").error("a color is written like \"#ff8800\", with the quotes");
        }
        readEnchantments(node, stack, lookup);
        EquipmentSlot slot = slotOf(stack);
        ItemStats.read(node, id, stack, slot, lookup);
        readFood(node, stack);

        boolean usable = hasTrigger(node, Trigger.USE);
        if (usable && node.has("food")) node.get("food").error("an item can't have food and 'when: use'. Use 'when: consume' to do something when it's eaten");
        boolean edible = stack.getUseAnimation() == UseAnim.EAT || stack.getUseAnimation() == UseAnim.DRINK;
        if (!edible && hasTrigger(node, Trigger.CONSUME)) {
            node.get("skills").warn("'when: consume' never happens, because you can't eat or drink this. Add something like 'food: 4'");
        }
        stack.set(ModComponents.ITEM.get(), new CustomItems.Tag(id, node.fingerprint() * 31 + FORMAT, usable));
        SlotOptions options = SlotOptions.parse(node, checks);
        if (!options.slots().isEmpty()) stack.set(DataComponents.MAX_STACK_SIZE, 1); // every one has its own things in it
        List<ConfigNode> written = node.items("skills");
        node.finish();
        return new ItemDefinition(id, node.file(), stack, slot, options, needs, written, List.of());
    }

    private static void readEnchantments(ConfigNode node, ItemStack stack, GameLookup lookup) {
        ConfigNode enchantments = node.get("enchantments");
        if (enchantments == null) return;
        if (!enchantments.isMap()) {
            enchantments.error("enchantments are written like { sharpness: 3, looting: 1 }");
            return;
        }
        ItemEnchantments.Mutable all = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        for (String key : enchantments.keys()) {
            int level = enchantments.integer(key, 1, 1, 255);
            Holder<Enchantment> enchantment = lookup.findIn(enchantments.get(key), key, Registries.ENCHANTMENT, "enchantment");
            if (enchantment != null) all.set(enchantment, level);
        }
        stack.set(stack.is(Items.ENCHANTED_BOOK) ? DataComponents.STORED_ENCHANTMENTS : DataComponents.ENCHANTMENTS, all.toImmutable());
    }

    private static void readFood(ConfigNode node, ItemStack stack) {
        if (!node.has("food")) return;
        ConfigNode food = node.get("food").asOptions("hunger");
        int hunger = (int) food.requiredNumber("hunger", 0, 20);
        stack.set(DataComponents.FOOD, new FoodProperties(hunger, (float) food.number("saturation", hunger * 1.2, 0, 40),
                food.bool("always", true), (float) food.number("seconds", 1.6, 0.05, 60), Optional.empty(), List.of()));
        food.finish();
    }

    /** Where an item has to be to work: on the body for things you wear, in the hand for the rest. */
    public static EquipmentSlot slotOf(ItemStack stack) {
        EquipmentSlot special = stack.getEquipmentSlot();
        if (special != null) return special;
        Equipable wearable = Equipable.get(stack);
        return wearable == null ? EquipmentSlot.MAINHAND : wearable.getEquipmentSlot();
    }
}
