package com.example.itemwright.item;

import com.example.itemwright.config.ConfigNode;
import com.example.itemwright.config.Suggest;
import net.minecraft.world.entity.LivingEntity;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Predicate;

/** The kinds of skills an item can have, and which option in the file belongs to which kind. */
public final class SkillReaders {
    @FunctionalInterface
    public interface Reader {
        /**
         * Problems are noted on the node.
         *
         * @param item    the id of the item
         * @param number  the how many-th skill of the item it is, from 1
         * @return see {@link ItemSkill#start}. Null if there's something wrong with it
         */
        @Nullable
        BiFunction<LivingEntity, LivingEntity, Long> read(String item, int number, Trigger trigger, ConfigNode skill);
    }

    /** @param acting true while a skill of this kind, used by this creature, is doing its thing */
    private record Kind(Reader reader, Predicate<LivingEntity> acting) {}

    /** Which mod brings which option, to explain why something doesn't work. {@code pull} is ours, see {@link Pull}. */
    private static final Map<String, String> MODS = Map.of("spell", "Spellwright", "do", "Mobwright", "pull", "Itemwright");
    /** Mods start at the same time, each on its own thread, so two can add theirs at the same moment. */
    private static final Map<String, Kind> KINDS = new ConcurrentHashMap<>();

    public static void add(String option, Reader reader, Predicate<LivingEntity> acting) { KINDS.put(option, new Kind(reader, acting)); }

    /** Damage from a skill doesn't count as a hit, or a sword that does extra damage would never stop. */
    static boolean isActing(LivingEntity user) { return KINDS.values().stream().anyMatch(kind -> kind.acting().test(user)); }

    /** A skill with a mistake is left out. The item keeps working without it. */
    static List<ItemSkill> read(ItemDefinition item) { return read(item.id(), 1, item.written()); }

    /**
     * @param owner  what they belong to. Skills with the same owner and number share their cooldown
     * @param number the number of the first one
     */
    public static List<ItemSkill> read(String owner, int number, List<ConfigNode> written) {
        List<ItemSkill> skills = new ArrayList<>();
        for (ConfigNode node : written) {
            ItemSkill skill = readOne(owner, number++, node);
            if (skill != null) skills.add(skill);
        }
        return skills;
    }

    @Nullable
    private static ItemSkill readOne(String item, int number, ConfigNode node) {
        if (!node.isMap()) {
            node.error("a skill starts with 'when:', like - when: attack");
            return null;
        }
        String when = node.requiredText("when");
        if (when == null) return null;
        int index = Trigger.IDS.indexOf(when);
        if (index < 0) {
            node.error("'" + when + "' isn't something an item can wait for. Use one of " + String.join(", ", Trigger.IDS)
                    + "." + Suggest.closest(when, Trigger.IDS));
            return null;
        }
        Trigger trigger = Trigger.values()[index];
        long before = node.problems().errorCount();
        int every = 0;
        if (trigger == Trigger.TIMER) every = ticks(node.requiredNumber("every", 0.05, 86400));
        else if (node.has("every")) node.error("'every' only works with when: timer");

        List<String> used = MODS.keySet().stream().filter(node::has).sorted().toList();
        if (used.isEmpty()) node.error("this skill does nothing. Add 'spell:' (needs Spellwright), 'do:' (needs Mobwright) or 'pull:'");
        else if (used.size() > 1) node.error("use only one of 'spell', 'do' and 'pull'. Make two skills to have both");
        if (node.problems().errorCount() > before) return null;

        Kind kind = KINDS.get(used.getFirst());
        if (kind == null) {
            node.warn("'" + used.getFirst() + "' only works together with the " + MODS.get(used.getFirst()) + " mod");
            return null;
        }
        BiFunction<LivingEntity, LivingEntity, Long> start = kind.reader().read(item, number, trigger, node);
        return start == null || node.problems().errorCount() > before ? null : new ItemSkill(trigger, every, start);
    }

    /** Seconds to game ticks (20 per second). Anything above zero is at least one tick. */
    public static int ticks(double seconds) { return seconds <= 0 ? 0 : Math.max(1, (int) Math.round(seconds * 20)); }

    private SkillReaders() {}
}
