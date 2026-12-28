package com.example.itemwright.slots;

import com.example.itemwright.config.ConfigNode;
import net.minecraft.util.RandomSource;

import javax.annotation.Nullable;

/** A whole number from min to max, written like {@code 3} or {@code 1-3}. */
public record Range(int min, int max) {
    public boolean has(int number) { return number >= min && number <= max; }

    public int roll(RandomSource random) { return min + random.nextInt(max - min + 1); }

    /**
     * @param orMore a single number means that number or more
     * @return null (with a problem on the node) if it isn't a range between lowest and highest
     */
    @Nullable
    public static Range parse(ConfigNode node, int lowest, int highest, boolean orMore) {
        String text = node.asText();
        if (text == null) return null;
        if (!text.matches("\\d{1,6}( *- *\\d{1,6})?")) {
            node.error("'" + text + "' should be a whole number like 2, or a range like 1-3");
            return null;
        }
        String[] parts = text.split("-");
        int min = Integer.parseInt(parts[0].trim());
        int max = parts.length > 1 ? Integer.parseInt(parts[1].trim()) : orMore ? Integer.MAX_VALUE : min;
        if (min < lowest || max < min || parts.length > 1 && max > highest || min > highest) {
            node.error(max < min ? "a range goes from low to high, like 1-3" : "must be between " + lowest + " and " + highest);
            return null;
        }
        return new Range(min, max);
    }
}
