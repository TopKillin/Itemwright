package com.example.itemwright.slots;

import com.example.itemwright.config.ConfigNode;
import com.example.itemwright.config.GameLookup;
import com.example.itemwright.config.TextColors;
import com.example.itemwright.item.ItemSkill;
import com.example.itemwright.item.ItemStats;
import com.example.itemwright.item.SkillReaders;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** One attunement from config/itemwright/attunements, like "fire": what you get for how much of it, on which gear. */
public record Attunement(String id, String file, int fingerprint, Component name, List<Bonus> bonuses) {

    /**
     * @param at      how much of the attunement it takes
     * @param each    the stats count once for every point, instead of once
     * @param gear    on which gear it works. Empty: on everything
     * @param needs   how much of other attunements it takes too
     * @param text    shown on the item
     * @param written the skills as they are in the file, see {@link com.example.itemwright.item.ItemDefinition}
     */
    public record Bonus(Range at, boolean each, List<String> gear, Map<String, Range> needs, @Nullable Component text,
                        List<ItemStats.Stat> stats, List<ConfigNode> written, List<ItemSkill> skills) {
        boolean worksOn(ItemStack stack, Set<String> words) { return gear.isEmpty() || gear.stream().anyMatch(entry -> Gear.match(entry, stack, words) > 0); }

        boolean isActive(int points, Map<String, Integer> all) {
            return at.has(points) && needs.entrySet().stream().allMatch(need -> need.getValue().has(all.getOrDefault(need.getKey(), 0)));
        }
    }

    /** @param checks gets everything that can only be checked when all files are read */
    @Nullable
    public static Attunement parse(String id, ConfigNode node, GameLookup lookup, List<Runnable> checks) {
        if (!node.isMap()) {
            node.error("an attunement needs options under it, like 'bonuses:'");
            return null;
        }
        String name = node.text("name", SlotRules.title(id));
        List<Bonus> bonuses = new ArrayList<>();
        for (ConfigNode bonus : node.items("bonuses")) {
            if (bonus.isMap()) bonuses.add(readBonus(bonus, lookup, checks));
            else bonus.error("a bonus needs options, like - { at: 1, stats: { damage: 1 } }");
        }
        if (bonuses.isEmpty()) node.warn("this attunement does nothing yet. Add 'bonuses:'");
        node.finish();
        return new Attunement(id, node.file(), node.fingerprint(), TextColors.parse(name), List.copyOf(bonuses));
    }

    private static Bonus readBonus(ConfigNode node, GameLookup lookup, List<Runnable> checks) {
        Range at = node.has("at") ? Range.parse(node.get("at"), 1, 100000, true) : new Range(1, Integer.MAX_VALUE);
        List<String> gear = new ArrayList<>();
        for (ConfigNode each : node.items("gear")) {
            String entry = each.asText();
            if (entry == null) continue;
            gear.add(entry);
            checks.add(() -> Gear.check(each, entry, true));
        }
        Map<String, Range> needs = new LinkedHashMap<>();
        ConfigNode others = node.get("needs");
        if (others != null) {
            if (!others.isMap()) others.error("needs is written like { frost: 2 }");
            for (String other : others.keys()) {
                Range range = Range.parse(others.get(other), 1, 100000, true);
                if (range != null) needs.put(other, range);
                SlotOptions.checkAttunement(others.get(other), other, checks);
            }
        }
        String text = node.text("text", null);
        List<ItemStats.Stat> stats = ItemStats.parse(node, lookup);
        List<ConfigNode> skills = node.items("skills");
        boolean each = node.bool("each", false);
        if (each && stats.isEmpty()) node.get("each").error("'each' only works with stats");
        if (stats.isEmpty() && skills.isEmpty() && text == null) node.error("this bonus does nothing. Add 'stats:' or 'skills:'");
        node.finish();
        return new Bonus(at, each, List.copyOf(gear), needs, text == null ? null : TextColors.parse(text), stats, skills, List.of());
    }

    /** Skills can only be read when the mods that do them have loaded their own files. */
    public Attunement readSkills() {
        List<Bonus> ready = new ArrayList<>();
        int number = 1;
        for (Bonus bonus : bonuses) {
            ready.add(new Bonus(bonus.at, bonus.each, bonus.gear, bonus.needs, bonus.text, bonus.stats, bonus.written,
                    SkillReaders.read("attunements/" + id, number, bonus.written)));
            number += bonus.written.size();
        }
        return new Attunement(id, file, fingerprint, name, List.copyOf(ready));
    }
}
