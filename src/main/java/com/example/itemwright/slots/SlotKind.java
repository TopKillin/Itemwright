package com.example.itemwright.slots;

import com.example.itemwright.config.ConfigNode;
import com.example.itemwright.config.TextColors;
import net.minecraft.network.chat.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One kind of slot from config/itemwright/slots, like "rune" or "gem".
 *
 * @param name  what an empty slot is called
 * @param byHand you can put things in by right-clicking. Otherwise only a forge can
 * @param items items that aren't from Itemwright but do get slots of this kind, and how many. See {@link Gear#match}
 * @param fits  items that aren't from Itemwright but do fit in here, and how much of which attunement they give
 */
public record SlotKind(String id, String file, int fingerprint, Component name, boolean byHand, Map<String, Range> items, Map<String, Map<String, Integer>> fits) {
    /** More would make the text on the item taller than the screen. */
    public static final int MOST = 12;

    /** @param checks gets everything that can only be checked when all files are read */
    public static SlotKind parse(String id, ConfigNode node, List<Runnable> checks) {
        if (!node.isMap()) {
            node.error("a kind of slot needs options under it, like 'name: \"&bRune slot\"'");
            return null;
        }
        String name = node.text("name", SlotRules.title(id) + " slot");
        Map<String, Range> items = new LinkedHashMap<>();
        ConfigNode gear = node.get("items");
        if (gear != null) {
            if (!gear.isMap()) gear.error("items are written like { sword: 1-2, othermod:ruby_sword: 3 }");
            for (String key : gear.keys()) {
                ConfigNode amount = gear.get(key);
                Range range = Range.parse(amount, 0, MOST, false);
                if (range != null) items.put(key, range);
                checks.add(() -> Gear.check(amount, key, true));
            }
        }
        Map<String, Map<String, Integer>> fits = new LinkedHashMap<>();
        ConfigNode pieces = node.get("fits");
        if (pieces != null) {
            if (!pieces.isMap()) pieces.error("what fits is written like { emerald: { life: 1 }, othermod:ruby: { fire: 2 } }");
            for (String key : pieces.keys()) {
                ConfigNode gives = pieces.get(key);
                fits.put(key, SlotOptions.readPoints(gives, checks));
                checks.add(() -> Gear.check(gives, key, false));
            }
        }
        boolean byHand = node.bool("by-hand", true);
        node.finish();
        return new SlotKind(id, node.file(), node.fingerprint(), TextColors.parse(name), byHand, items, fits);
    }
}
