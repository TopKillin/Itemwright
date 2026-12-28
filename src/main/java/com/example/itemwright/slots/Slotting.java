package com.example.itemwright.slots;

import com.example.itemwright.ItemwrightMod;
import com.example.itemwright.ModComponents;
import com.example.itemwright.config.GameLookup;
import com.example.itemwright.config.Problems;
import com.example.itemwright.config.YamlFolder;
import com.example.itemwright.item.CustomItems;
import com.example.itemwright.item.ItemDefinition;
import com.example.itemwright.item.ItemSkill;
import com.example.itemwright.item.ItemStats;
import com.example.itemwright.item.Items;
import com.example.itemwright.item.Trigger;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;

import javax.annotation.Nullable;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The loaded kinds of slots and attunements, and working out what the things in an item's slots do.
 *
 * Nothing here knows about runes, gems or fire. Those words only exist in the user's files.
 */
public final class Slotting {
    private static Map<String, SlotKind> kinds = Map.of();
    private static Map<String, Attunement> attunements = Map.of();
    private static final List<String> OLD_ATTUNEMENTS = new ArrayList<>();
    private static SlotRules rules = SlotRules.NONE;
    /** The skills of every bonus, by names like "fire#2". */
    private static Map<String, List<ItemSkill>> skills = Map.of();
    /** Changes when any file changes, so that everything is worked out again. Never 0 when loaded. */
    private static int version;

    public static Map<String, SlotKind> kinds() { return kinds; }

    public static Map<String, Attunement> attunements() { return attunements; }

    public static SlotRules rules() { return rules; }

    // ------------------------------------------------------------------ loading

    /** @param kept gets the names of what stays like it was, because the new version is broken */
    public static void read(Path folder, GameLookup lookup, Problems problems, List<String> kept, List<Runnable> checks) {
        OLD_ATTUNEMENTS.clear();
        attunements = Map.copyOf(YamlFolder.load(folder, "attunements", "attunement", problems, attunements, Attunement::file, OLD_ATTUNEMENTS,
                (id, node) -> Attunement.parse(id, node, lookup, checks)));
        kinds = Map.copyOf(YamlFolder.load(folder, "slots", "slot", problems, kinds, SlotKind::file, kept,
                (id, node) -> SlotKind.parse(id, node, checks)));
        kept.addAll(OLD_ATTUNEMENTS);
    }

    /** When the items are there too, and the skills of all mods work. */
    public static void finish() {
        Map<String, Attunement> ready = new TreeMap<>();
        // The old version of a broken one keeps the skills it had. Its mistakes were already reported.
        new TreeMap<>(attunements).forEach((id, each) -> ready.put(id, OLD_ATTUNEMENTS.contains(id) ? each : each.readSkills()));
        attunements = Map.copyOf(ready);

        Map<String, Component> kindNames = new LinkedHashMap<>(), names = new LinkedHashMap<>();
        Map<String, SlotRules.Piece> pieces = new LinkedHashMap<>();
        Map<String, SlotRules.Tool> tools = new LinkedHashMap<>();
        Map<String, List<ItemSkill>> found = new HashMap<>();
        int hash = 1;
        for (SlotKind kind : new TreeMap<>(kinds).values()) {
            hash = 31 * hash + kind.fingerprint();
            kindNames.put(kind.id(), kind.name());
            kind.fits().forEach((item, gives) -> pieces.merge(item, new SlotRules.Piece(List.of(kind.id()), gives), Slotting::both));
        }
        for (Attunement each : ready.values()) {
            hash = 31 * hash + each.fingerprint();
            names.put(each.id(), each.name());
            for (int i = 0; i < each.bonuses().size(); i++) {
                List<ItemSkill> here = each.bonuses().get(i).skills();
                hash = 31 * hash + here.size(); // more, when the mod that does them was added
                found.put(key(each, i), here);
            }
        }
        for (ItemDefinition item : new TreeMap<>(Items.all()).values()) {
            hash = 31 * hash + item.stack().get(ModComponents.ITEM.get()).version();
            if (item.options().piece() != null) pieces.put("itemwright:" + item.id(), item.options().piece());
            if (item.options().tool() != null) tools.put("itemwright:" + item.id(), item.options().tool());
        }
        rules = new SlotRules(kindNames, names, pieces, tools,
                new TreeMap<>(kinds).values().stream().filter(kind -> !kind.byHand()).map(SlotKind::id).toList());
        skills = found;
        version = hash == 0 ? 1 : hash;

        // For the creative menu. How many slots others get is only known when someone has one.
        for (ItemDefinition item : Items.all().values()) {
            Map<String, Range> slots = item.options().slots();
            if (!slots.isEmpty() && slots.values().stream().allMatch(range -> range.min() == range.max())) refresh(item.stack(), RandomSource.create());
        }
    }

    /** The same item can fit in two kinds of slots. It gives the same in both, so what is written last counts. */
    private static SlotRules.Piece both(SlotRules.Piece one, SlotRules.Piece other) {
        List<String> kinds = new ArrayList<>(one.kinds());
        kinds.addAll(other.kinds());
        Map<String, Integer> gives = new LinkedHashMap<>(one.gives());
        gives.putAll(other.gives());
        return new SlotRules.Piece(List.copyOf(kinds), gives);
    }

    private static String key(Attunement attunement, int bonus) { return attunement.id() + "#" + (bonus + 1); }

    public static void clear() {
        kinds = Map.of();
        attunements = Map.of();
        rules = SlotRules.NONE;
        skills = Map.of();
        version = 0;
    }

    public static boolean hasTimers() { return skills.values().stream().flatMap(List::stream).anyMatch(skill -> skill.trigger() == Trigger.TIMER); }

    // ------------------------------------------------------------------ items

    /** The skills that come from what's in its slots. */
    public static List<ItemSkill> skillsOf(ItemStack stack) {
        Slots slots = stack.get(ModComponents.SLOTS.get());
        if (slots == null || slots.active().isEmpty()) return List.of();
        List<ItemSkill> all = new ArrayList<>();
        for (String bonus : slots.active()) all.addAll(skills.getOrDefault(bonus, List.of()));
        return all;
    }

    /** Gives an item its slots if it should have some, and works out again what they do if something changed. */
    public static void refresh(ItemStack stack, RandomSource random) {
        if (stack.isEmpty() || version == 0) return;
        Slots slots = stack.get(ModComponents.SLOTS.get());
        if (slots == null) {
            if (stack.getMaxStackSize() > 1) return;
            Map<String, Range> wanted = wanted(stack);
            if (wanted.isEmpty()) return;
            slots = Slots.of(List.of());
            // Also when it gets none, or it could try again until it had luck.
            for (Map.Entry<String, Range> each : wanted.entrySet()) slots = slots.withCount(each.getKey(), each.getValue().roll(random));
        }
        if (slots.version() != version) stack.set(ModComponents.SLOTS.get(), workOut(slots, stack));
    }

    private static Map<String, Range> wanted(ItemStack stack) {
        if (CustomItems.isCustom(stack)) {
            ItemDefinition item = CustomItems.definitionOf(stack);
            return item == null ? Map.of() : item.options().slots();
        }
        if (kinds.values().stream().allMatch(kind -> kind.items().isEmpty())) return Map.of(); // most people don't use this
        Map<String, Range> wanted = new TreeMap<>();
        Set<String> words = Gear.wordsOf(stack);
        for (SlotKind kind : kinds.values()) {
            Range range = SlotRules.find(kind.items(), stack, words);
            if (range != null) wanted.put(kind.id(), range);
        }
        return wanted;
    }

    /** For an item that is made again from a new version of the file. It keeps what it had, and may get more slots. */
    @Nullable
    public static Slots merged(@Nullable Slots old, @Nullable Slots fromFile) {
        if (old == null) return fromFile;
        Slots result = Slots.of(old.slots());
        if (fromFile == null) return result;
        for (Slots.Slot slot : fromFile.slots()) {
            result = result.withCount(slot.kind(), Math.max(result.count(slot.kind()), fromFile.count(slot.kind())));
        }
        return result;
    }

    /** How much of every attunement is in its slots. */
    public static Map<String, Integer> pointsOf(ItemStack stack) {
        Slots slots = stack.get(ModComponents.SLOTS.get());
        return slots == null ? Map.of() : points(slots);
    }

    private static Map<String, Integer> points(Slots slots) {
        Map<String, Integer> points = new TreeMap<>();
        for (Slots.Slot slot : slots.slots()) {
            SlotRules.Piece piece = slot.content().isEmpty() ? null : rules.pieceOf(slot.content());
            if (piece != null) piece.gives().forEach((id, amount) -> points.merge(id, amount, Integer::sum));
        }
        return points;
    }

    private static Slots workOut(Slots old, ItemStack stack) {
        List<Slots.Slot> slots = old.slots().stream().map(slot -> new Slots.Slot(slot.kind(), CustomItems.updated(slot.content()))).toList();
        List<Component> lines = new ArrayList<>();
        for (Slots.Slot slot : slots) {
            boolean empty = slot.content().isEmpty();
            Component name = !empty ? slot.content().getHoverName()
                    : nameOf(slot.kind());
            lines.add(gray(empty ? "◇ " : "◆ ").append(name));
        }

        Map<String, Integer> points = points(Slots.of(slots));
        Set<String> words = Gear.wordsOf(stack);
        List<String> active = new ArrayList<>();
        List<ItemStats.Total> stats = new ArrayList<>();
        boolean usable = false;
        for (Map.Entry<String, Integer> entry : points.entrySet()) {
            Attunement attunement = attunements.get(entry.getKey());
            if (attunement == null) continue;
            int amount = entry.getValue();
            lines.add(Component.empty().append(attunement.name()).append(gray(" " + amount)));
            for (int i = 0; i < attunement.bonuses().size(); i++) {
                Attunement.Bonus bonus = attunement.bonuses().get(i);
                if (!bonus.worksOn(stack, words)) continue;
                boolean works = bonus.isActive(amount, points);
                if (works) {
                    active.add(key(attunement, i));
                    bonus.stats().forEach(stat -> stats.add(new ItemStats.Total(stat, bonus.each() ? amount : 1)));
                    usable |= bonus.skills().stream().anyMatch(skill -> skill.trigger() == Trigger.USE);
                }
                // One that you already passed, because something better came for it, isn't worth a line.
                if (bonus.text() == null || !works && amount > bonus.at().max()) continue;
                if (works) lines.add(gray(" ").append(bonus.text()));
                else lines.add(Component.literal(" " + missing(attunement, bonus, amount) + ": " + bonus.text().getString()).withStyle(ChatFormatting.DARK_GRAY));
            }
        }
        ItemAttributeModifiers modifiers = ItemStats.modifiers("slots", stats, ItemDefinition.slotOf(stack));
        return new Slots(slots, version, usable, List.copyOf(active), modifiers, List.copyOf(lines));
    }

    /** What it still takes, like "4 Fire + 2 Frost". */
    private static String missing(Attunement attunement, Attunement.Bonus bonus, int amount) {
        List<String> parts = new ArrayList<>();
        if (amount < bonus.at().min() || bonus.needs().isEmpty()) parts.add(bonus.at().min() + " " + attunement.name().getString());
        bonus.needs().forEach((id, range) -> parts.add(range.min() + " " + rules.attunements().getOrDefault(id, Component.literal(id)).getString()));
        return String.join(" + ", parts);
    }

    private static MutableComponent gray(String text) { return Component.literal(text).withStyle(ChatFormatting.GRAY); }

    // ------------------------------------------------------------------ for commands and other mods

    /** How many slots it has of every kind. */
    public static Map<String, Integer> slotsOf(ItemStack stack) {
        Slots slots = stack.get(ModComponents.SLOTS.get());
        Map<String, Integer> counts = new TreeMap<>();
        if (slots != null) slots.slots().forEach(slot -> counts.merge(slot.kind(), 1, Integer::sum));
        return counts;
    }

    /**
     * Changes how many slots of one kind an item has. Filled ones always stay.
     *
     * @return false if this item can't have slots: there's no such kind, it can be stacked, or there would be too many
     */
    public static boolean setSlots(ItemStack stack, String kind, int amount) {
        if (stack.isEmpty() || stack.getMaxStackSize() > 1 || !kinds.containsKey(kind) || amount < 0) return false;
        refresh(stack, RandomSource.create()); // first the ones it should have already
        Slots slots = stack.get(ModComponents.SLOTS.get());
        slots = (slots == null ? Slots.of(List.of()) : slots).withCount(kind, amount);
        if (slots.slots().size() > SlotKind.MOST) return false;
        stack.set(ModComponents.SLOTS.get(), slots);
        refresh(stack, RandomSource.create());
        return true;
    }

    /** What an empty slot of this kind is called. */
    public static Component nameOf(String kind) { return rules.kinds().getOrDefault(kind, Component.literal(SlotRules.title(kind) + " slot")); }

    public static boolean fits(ItemStack piece, String kind) {
        SlotRules.Piece found = piece.isEmpty() ? null : rules.pieceOf(piece);
        return found != null && found.kinds().contains(kind);
    }

    /** Puts one thing in an empty slot of this kind. False if there is none. What it does is only worked out by {@link #refresh}. */
    public static boolean putIn(ItemStack stack, String kind, ItemStack piece) {
        Slots slots = stack.get(ModComponents.SLOTS.get());
        for (int i = 0; slots != null && i < slots.slots().size(); i++) {
            Slots.Slot slot = slots.slots().get(i);
            if (!slot.kind().equals(kind) || !slot.content().isEmpty()) continue;
            stack.set(ModComponents.SLOTS.get(), slots.with(i, piece));
            return true;
        }
        return false;
    }

    /** Gives an item the slots of another one too, with what's in them. */
    public static void move(ItemStack from, ItemStack to) {
        Slots both = merged(from.get(ModComponents.SLOTS.get()), to.get(ModComponents.SLOTS.get()));
        if (both != null) to.set(ModComponents.SLOTS.get(), both);
    }

    private Slotting() {}
}
