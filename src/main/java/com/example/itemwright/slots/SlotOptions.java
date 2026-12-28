package com.example.itemwright.slots;

import com.example.itemwright.config.ConfigNode;
import com.example.itemwright.config.Suggest;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The options of a custom item that are about slots.
 *
 * @param gear  what kind of gear it is, in the user's own words. Empty: the same as the normal item it's made from
 * @param slots how many slots of which kind it has
 * @param piece set if it fits in slots
 * @param tool  set if it takes things out of slots
 */
public record SlotOptions(Set<String> gear, Map<String, Range> slots, @Nullable SlotRules.Piece piece, @Nullable SlotRules.Tool tool) {

    /** @param checks gets everything that can only be checked when all files are read */
    public static SlotOptions parse(ConfigNode node, List<Runnable> checks) {
        Set<String> gear = new LinkedHashSet<>();
        for (ConfigNode word : node.items("gear")) {
            String text = word.asText();
            if (text == null) continue;
            if (text.matches("[a-z0-9_-]+")) gear.add(text);
            else word.error("a kind of gear is one word in small letters, like staff");
        }
        Map<String, Range> slots = new LinkedHashMap<>();
        ConfigNode written = node.get("slots");
        if (written != null) {
            if (!written.isMap()) written.error("slots are written like { rune: 2 } or { rune: 1-3, gem: 1 }");
            int most = 0;
            for (String kind : written.keys()) {
                ConfigNode amount = written.get(kind);
                Range range = Range.parse(amount, 0, SlotKind.MOST, false);
                checkKind(amount, kind, checks);
                if (range == null) continue;
                slots.put(kind, range);
                most += range.max();
            }
            if (most > SlotKind.MOST) written.error("an item can have at most " + SlotKind.MOST + " slots");
        }

        SlotRules.Piece piece = null;
        List<String> kinds = kinds(node, "fits", checks);
        ConfigNode gives = node.get("gives");
        Map<String, Integer> points = gives == null ? Map.of() : readPoints(gives, checks);
        if (!kinds.isEmpty()) piece = new SlotRules.Piece(kinds, points);
        else if (gives != null) gives.error("'gives' needs 'fits' too, to say in which kind of slot it goes, like 'fits: rune'");
        if (piece != null && !slots.isEmpty()) written.error("something that fits in a slot can't have slots itself");

        SlotRules.Tool tool = null;
        if (node.has("takes-out")) {
            ConfigNode options = node.get("takes-out").asOptions("from");
            tool = new SlotRules.Tool(kinds(options, "from", checks), (float) options.chance("breaks", 0), options.bool("used-up", true));
            options.finish();
        }
        return new SlotOptions(Set.copyOf(gear), slots, piece, tool);
    }

    private static List<String> kinds(ConfigNode node, String option, List<Runnable> checks) {
        List<String> kinds = new ArrayList<>();
        for (ConfigNode each : node.items(option)) {
            String kind = each.asText();
            if (kind == null || option.equals("from") && kind.equals("any")) continue;
            kinds.add(kind);
            checkKind(each, kind, checks);
        }
        return List.copyOf(kinds);
    }

    private static void checkKind(ConfigNode at, String kind, List<Runnable> checks) {
        checks.add(() -> {
            if (!Slotting.kinds().containsKey(kind)) at.warn("there is no kind of slot called '" + kind + "' in config/itemwright/slots."
                    + Suggest.closest(kind, Slotting.kinds().keySet()));
        });
    }

    static void checkAttunement(ConfigNode at, String id, List<Runnable> checks) {
        checks.add(() -> {
            if (!Slotting.attunements().containsKey(id)) at.warn("there is no attunement called '" + id + "' in config/itemwright/attunements."
                    + Suggest.closest(id, Slotting.attunements().keySet()));
        });
    }

    /** Reads {@code { fire: 1, frost: 2 }}. */
    static Map<String, Integer> readPoints(ConfigNode node, List<Runnable> checks) {
        Map<String, Integer> points = new LinkedHashMap<>();
        if (!node.isMap()) node.error("this is written like { fire: 1 }");
        for (String id : node.keys()) {
            points.put(id, node.integer(id, 1, 1, 1000));
            checkAttunement(node.get(id), id, checks);
        }
        return points;
    }
}
