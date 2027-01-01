package com.example.itemwright.forge;

import com.example.itemwright.config.ConfigNode;
import com.example.itemwright.config.Needs;
import com.example.itemwright.config.TextColors;
import com.example.itemwright.slots.Gear;
import com.example.itemwright.slots.Range;
import com.example.itemwright.slots.Slotting;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Something a forge makes from what's in its 3x3 grid. That takes some time, like in a furnace.
 *
 * @param name  null: named after what you get
 * @param shape the rows of the grid without empty edges, "" for nothing. Empty if the places don't matter
 * @param items without a shape: what has to be in the grid, and how many
 * @param ticks how long it takes
 * @param slots how many slots of which kind it gets
 * @param needs who can make it
 */
public record Crafting(@Nullable Component name, List<List<String>> shape, Map<String, Integer> items, int power, int ticks,
                       String gives, int amount, Map<String, Range> slots, Needs needs) {
    static final int SIDE = 3, CELLS = SIDE * SIDE;

    @Nullable
    static Crafting parse(ConfigNode node, List<Runnable> checks) {
        if (!node.isMap()) {
            node.error("this needs options, like - { items: { iron_ingot: 2, stick: 1 }, gives: my_sword }");
            return null;
        }
        String name = node.text("name", null);
        ConfigNode grid = node.get("grid"), loose = node.get("items");
        if ((grid == null) == (loose == null)) node.error("say what goes in the grid with 'grid:' (every thing has its place) or 'items:' (anywhere)");
        List<List<String>> shape = grid == null ? List.of() : readGrid(node, checks);
        Map<String, Integer> items = new LinkedHashMap<>();
        if (loose != null) {
            if (!loose.isMap()) loose.error("this is written like { iron_ingot: 2, stick: 1 }");
            if (loose.keys().size() > CELLS) loose.error("the grid only has room for " + CELLS + " different things");
            for (String key : loose.keys()) {
                items.put(key, loose.integer(key, 1, 1, 64));
                checks.add(() -> Gear.check(loose.get(key), key, true));
            }
        }
        String gives = node.requiredText("gives");
        if (gives != null) checks.add(() -> Gear.check(node.get("gives"), gives, false));
        Map<String, Range> slots = Forging.readSlots(node, checks);
        int ticks = (int) Math.round(node.number("time", 10, 0, 3600) * 20);
        int power = node.integer("power", 0, 0, 10000), amount = node.integer("amount", 1, 1, 64);
        Needs needs = Needs.parse(node);
        node.finish();
        return new Crafting(name == null ? null : TextColors.parse(name), shape, items, power, Math.max(1, ticks), gives, amount, slots, needs);
    }

    private static List<List<String>> readGrid(ConfigNode node, List<Runnable> checks) {
        List<List<String>> rows = new ArrayList<>();
        for (ConfigNode row : node.items("grid")) {
            List<String> cells = new ArrayList<>();
            for (ConfigNode cell : row.asList()) {
                String key = cell.asText();
                boolean nothing = key == null || key.equals("none") || key.equals("air");
                cells.add(nothing ? "" : key);
                if (!nothing) checks.add(() -> Gear.check(cell, key, true));
            }
            if (cells.size() > SIDE) row.error("a row has at most " + SIDE + " things");
            rows.add(cells);
        }
        if (rows.size() > SIDE) node.get("grid").error("the grid has at most " + SIDE + " rows");
        rows = trim(rows);
        if (rows.isEmpty()) node.get("grid").error("there's nothing in this grid");
        return rows;
    }

    /** Without the empty rows and columns around it, so it doesn't matter where in the grid something small lies. */
    private static List<List<String>> trim(List<List<String>> rows) {
        int top = SIDE, bottom = -1, left = SIDE, right = -1;
        for (int y = 0; y < rows.size(); y++) {
            for (int x = 0; x < rows.get(y).size(); x++) {
                if (rows.get(y).get(x).isEmpty()) continue;
                top = Math.min(top, y);
                bottom = Math.max(bottom, y);
                left = Math.min(left, x);
                right = Math.max(right, x);
            }
        }
        List<List<String>> result = new ArrayList<>();
        for (int y = top; y <= bottom; y++) {
            List<String> row = new ArrayList<>();
            for (int x = left; x <= right; x++) row.add(x < rows.get(y).size() ? rows.get(y).get(x) : "");
            result.add(List.copyOf(row));
        }
        return List.copyOf(result);
    }

    // ------------------------------------------------------------------ in a forge

    /** How many it takes from every place in the grid. Null if this isn't what's in there. */
    @Nullable
    int[] costs(List<ItemStack> grid) {
        if (shape.isEmpty()) {
            int[] costs = Forging.take(items, grid);
            if (costs == null) return null;
            for (int i = 0; i < CELLS; i++) if (costs[i] == 0 && !grid.get(i).isEmpty()) return null; // something that doesn't belong
            return costs;
        }
        for (int y = 0; y + shape.size() <= SIDE; y++) {
            for (int x = 0; x + shape.getFirst().size() <= SIDE; x++) {
                for (boolean mirrored : new boolean[] {false, true}) {
                    int[] costs = costsAt(grid, x, y, mirrored);
                    if (costs != null) return costs;
                }
            }
        }
        return null;
    }

    @Nullable
    private int[] costsAt(List<ItemStack> grid, int left, int top, boolean mirrored) {
        int[] costs = new int[CELLS];
        int width = shape.getFirst().size();
        for (int i = 0; i < CELLS; i++) {
            int x = i % SIDE - left, y = i / SIDE - top;
            boolean inside = x >= 0 && y >= 0 && x < width && y < shape.size();
            String key = inside ? shape.get(y).get(mirrored ? width - 1 - x : x) : "";
            if (key.isEmpty() ? !grid.get(i).isEmpty() : !Forging.matches(key, grid.get(i))) return null;
            costs[i] = key.isEmpty() ? 0 : 1;
        }
        return costs;
    }

    /** The other one takes the same things. */
    boolean isSameAs(Crafting other) { return shape.equals(other.shape) && items.equals(other.items); }

    /** A new one. Empty if there's no such item any more. */
    ItemStack make(RandomSource random) {
        ItemStack made = Forging.find(gives);
        if (made.isEmpty()) return made;
        made.setCount(Math.min(amount, made.getMaxStackSize()));
        Slotting.refresh(made, random);
        slots.forEach((kind, range) -> Slotting.setSlots(made, kind, Math.max(range.roll(random), Slotting.slotsOf(made).getOrDefault(kind, 0))));
        return made;
    }

    // ------------------------------------------------------------------ showing it

    /** What to put in the grid, place by place. */
    List<ItemStack> pictures() {
        List<ItemStack> pictures = new ArrayList<>(Collections.nCopies(CELLS, ItemStack.EMPTY));
        int down = (SIDE - shape.size()) / 2; // something small in the middle
        for (int y = 0; y < shape.size(); y++) {
            int right = (SIDE - shape.get(y).size()) / 2;
            for (int x = 0; x < shape.get(y).size(); x++) {
                if (!shape.get(y).get(x).isEmpty()) pictures.set((y + down) * SIDE + x + right, Forging.pictureOf(shape.get(y).get(x)));
            }
        }
        int next = 0;
        for (Map.Entry<String, Integer> each : items.entrySet()) pictures.set(next++, Forging.pictureOf(each.getKey()).copyWithCount(each.getValue()));
        return pictures;
    }

    /** How many of what it takes. */
    Map<String, Integer> takes() {
        if (shape.isEmpty()) return items;
        Map<String, Integer> takes = new LinkedHashMap<>();
        shape.forEach(row -> row.stream().filter(key -> !key.isEmpty()).forEach(key -> takes.merge(key, 1, Integer::sum)));
        return takes;
    }

    Component title() { return name != null ? name : Forging.nameOf(gives); }

    String time() {
        int seconds = Math.max(1, Math.round(ticks / 20f));
        return seconds < 120 ? seconds + (seconds == 1 ? " second" : " seconds") : Math.round(seconds / 60f) + " minutes";
    }
}
