package com.example.itemwright.forge;

import com.example.itemwright.config.ConfigNode;
import com.example.itemwright.config.Needs;
import com.example.itemwright.config.Suggest;
import com.example.itemwright.config.TextColors;
import com.example.itemwright.item.CustomItems;
import com.example.itemwright.item.ItemDefinition;
import com.example.itemwright.item.Items;
import com.example.itemwright.slots.Gear;
import com.example.itemwright.slots.Range;
import com.example.itemwright.slots.SlotKind;
import com.example.itemwright.slots.SlotRules;
import com.example.itemwright.slots.Slotting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Something you can do on the anvil of a forge: it takes an item and some other things, and changes the item. Things are written like
 * everywhere else, see {@link Gear#match}.
 *
 * @param name   null: named after what it does
 * @param item   what lies on the anvil: one of these
 * @param with   what else it costs, and how many
 * @param gives  the item turns into this. Null: it stays what it is
 * @param slots  how many slots of which kind it has afterwards
 * @param putsIn what it cost goes into slots of this kind, instead of being gone
 * @param needs  who can do it
 */
public record Forging(@Nullable Component name, List<String> item, Map<String, Integer> with, int power, int levels,
                      @Nullable String gives, Map<String, Range> slots, @Nullable String putsIn, Needs needs) {

    static Forging parse(ConfigNode node, List<Runnable> checks) {
        if (!node.isMap()) {
            node.error("this needs options, like - { item: iron_sword, with: { diamond: 2 }, gives: my_sword }");
            return null;
        }
        String name = node.text("name", null);
        List<String> item = new ArrayList<>();
        for (ConfigNode each : node.items("item")) {
            String key = each.asText();
            if (key == null) continue;
            item.add(key);
            checks.add(() -> Gear.check(each, key, true));
        }
        if (item.isEmpty()) node.error("'item' is missing: what is forged into something better, like 'item: sword'");
        Map<String, Integer> with = new LinkedHashMap<>();
        ConfigNode materials = node.get("with");
        if (materials != null) {
            if (!materials.isMap()) materials.error("this is written like { diamond: 2, my_fruit: 1 }");
            if (materials.keys().size() > ForgeMenu.MATERIALS) materials.error("there is only room for " + ForgeMenu.MATERIALS + " different things");
            for (String key : materials.keys()) {
                with.put(key, materials.integer(key, 1, 1, 64));
                checks.add(() -> Gear.check(materials.get(key), key, true));
            }
        }
        String gives = node.text("gives", null);
        if (gives != null) checks.add(() -> Gear.check(node.get("gives"), gives, false));
        Map<String, Range> slots = readSlots(node, checks);
        String putsIn = node.text("puts-in", null);
        if (putsIn != null) {
            checks.add(() -> checkKind(node.get("puts-in"), putsIn));
            if (with.isEmpty()) node.error("'puts-in' needs 'with' too, to say what goes in");
        }
        if (gives == null && slots.isEmpty() && putsIn == null) node.error("this does nothing. Add 'gives:', 'slots:' or 'puts-in:'");
        int power = node.integer("power", 0, 0, 10000), levels = node.integer("levels", 0, 0, 1000);
        Needs needs = Needs.parse(node);
        node.finish();
        return new Forging(name == null ? null : TextColors.parse(name), List.copyOf(item), with, power, levels, gives, slots, putsIn, needs);
    }

    static Map<String, Range> readSlots(ConfigNode node, List<Runnable> checks) {
        Map<String, Range> slots = new LinkedHashMap<>();
        ConfigNode written = node.get("slots");
        if (written == null) return slots;
        if (!written.isMap()) written.error("slots are written like { rune: 2 } or { rune: 1-3, gem: 1 }");
        int most = 0;
        for (String kind : written.keys()) {
            ConfigNode amount = written.get(kind);
            checks.add(() -> checkKind(amount, kind));
            Range range = Range.parse(amount, 1, SlotKind.MOST, false);
            if (range == null) continue;
            slots.put(kind, range);
            most += range.max();
        }
        if (most > SlotKind.MOST) written.error("an item can have at most " + SlotKind.MOST + " slots");
        return slots;
    }

    private static void checkKind(ConfigNode at, String kind) {
        if (!Slotting.kinds().containsKey(kind)) at.warn("there is no kind of slot called '" + kind + "' in config/itemwright/slots."
                + Suggest.closest(kind, Slotting.kinds().keySet()));
    }

    // ------------------------------------------------------------------ doing it

    static boolean matches(String key, ItemStack stack) { return !stack.isEmpty() && Gear.match(key, stack, Gear.wordsOf(stack)) > 0; }

    boolean worksOn(ItemStack stack) { return item.stream().anyMatch(key -> matches(key, stack)); }

    /** How many of each material it takes from every slot. Null if something is missing. */
    @Nullable
    int[] costs(List<ItemStack> materials) { return take(with, materials); }

    @Nullable
    static int[] take(Map<String, Integer> wanted, List<ItemStack> materials) {
        int[] taken = new int[materials.size()];
        for (Map.Entry<String, Integer> each : wanted.entrySet()) {
            int left = each.getValue();
            for (int i = 0; i < taken.length && left > 0; i++) {
                if (!matches(each.getKey(), materials.get(i))) continue;
                int here = Math.min(left, materials.get(i).getCount() - taken[i]);
                taken[i] += here;
                left -= here;
            }
            if (left > 0) return null;
        }
        return taken;
    }

    /** @param problem why it can't be done. Null: it can, and {@code stack} is what you get */
    record Result(ItemStack stack, @Nullable Component problem) {
        static Result no(Component why) { return new Result(ItemStack.EMPTY, why); }
    }

    /** What the item turns into. The old item isn't changed. */
    Result forge(ItemStack old, List<ItemStack> materials, int[] costs, RandomSource random) {
        if (old.getCount() > 1) return Result.no(Component.literal("Only one at a time"));
        ItemStack result = CustomItems.updated(old.copy());
        Slotting.refresh(result, random);
        boolean changed = false;
        if (gives != null) {
            ItemStack made = find(gives);
            if (made.isEmpty()) return Result.no(Component.literal("That item is gone"));
            Slotting.refresh(made, random);
            if (made.getMaxStackSize() == 1) keep(result, made);
            result = made;
            Slotting.refresh(result, random);
            changed = true;
        }
        for (Map.Entry<String, Range> each : slots.entrySet()) {
            int now = Slotting.slotsOf(result).getOrDefault(each.getKey(), 0);
            if (now >= each.getValue().max()) continue;
            // Always at least one more, or you could pay for nothing.
            int amount = new Range(Math.max(now + 1, each.getValue().min()), each.getValue().max()).roll(random);
            if (!Slotting.setSlots(result, each.getKey(), amount)) return Result.no(Component.literal("No room for more slots"));
            changed = true;
        }
        if (putsIn != null) {
            boolean fits = false;
            for (int i = 0; i < costs.length; i++) {
                if (!Slotting.fits(materials.get(i), putsIn)) continue;
                for (int n = 0; n < costs[i]; n++) {
                    if (!Slotting.putIn(result, putsIn, materials.get(i).copyWithCount(1))) return Result.no(Component.literal("No empty ").append(Slotting.nameOf(putsIn)));
                    fits = true;
                }
            }
            if (!fits) return Result.no(Component.literal("Doesn't fit in it"));
            Slotting.refresh(result, random);
            changed = true;
        }
        return changed ? new Result(result, null) : Result.no(Component.literal("It has these already"));
    }

    /** What the player did to the old item isn't lost: its enchantments, its name and what's in its slots. */
    private static void keep(ItemStack from, ItemStack to) {
        if (from.has(DataComponents.CUSTOM_NAME)) to.set(DataComponents.CUSTOM_NAME, from.get(DataComponents.CUSTOM_NAME));
        ItemEnchantments before = from.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY);
        if (!before.isEmpty()) {
            EnchantmentHelper.updateEnchantments(to, all -> before.entrySet().forEach(each -> all.upgrade(each.getKey(), each.getIntValue())));
        }
        Slotting.move(from, to);
    }

    // ------------------------------------------------------------------ showing it

    /** One of an item that was written in a file, or an empty stack for a word or tag. */
    static ItemStack find(String key) {
        ItemDefinition ours = Items.all().get(key.startsWith("itemwright:") ? key.substring("itemwright:".length()) : key);
        if (ours != null) return ours.stack().copy();
        ResourceLocation id = ResourceLocation.tryParse(key);
        return id != null && BuiltInRegistries.ITEM.containsKey(id) ? new ItemStack(BuiltInRegistries.ITEM.get(id)) : ItemStack.EMPTY;
    }

    static Component nameOf(String key) {
        ItemStack stack = find(key);
        if (!stack.isEmpty()) return stack.getHoverName();
        String path = key.substring(Math.max(Math.max(key.indexOf('#'), key.indexOf(':')), key.lastIndexOf('/')) + 1);
        return Component.literal(SlotRules.title(path));
    }

    /** The picture when there's no real item to show. */
    ItemStack icon() {
        List<String> keys = new ArrayList<>();
        if (gives != null) keys.add(gives);
        keys.addAll(with.keySet());
        keys.addAll(item);
        return pictureOf(keys.getFirst());
    }

    /** Something to show for what's written in a file. For a word or tag that's anything that fits. */
    static ItemStack pictureOf(String key) {
        ItemStack found = find(key);
        if (!found.isEmpty()) return found;
        for (ItemDefinition each : new TreeMap<>(Items.all()).values()) if (matches(key, each.stack())) return each.stack().copy();
        for (Item each : BuiltInRegistries.ITEM) if (matches(key, new ItemStack(each))) return new ItemStack(each);
        return new ItemStack(net.minecraft.world.item.Items.BARRIER);
    }

    Component title() {
        if (name != null) return name;
        if (gives != null) return nameOf(gives);
        if (putsIn == null || with.isEmpty()) return Slotting.nameOf(slots.keySet().iterator().next());
        return nameOf(with.keySet().iterator().next());
    }
}
