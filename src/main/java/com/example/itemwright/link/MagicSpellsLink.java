package com.example.itemwright.link;

import com.example.itemwright.ItemwrightMod;
import com.example.itemwright.config.ConfigNode;
import com.example.itemwright.config.Suggest;
import com.example.itemwright.item.SkillReaders;
import com.example.itemwright.item.Trigger;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;

/**
 * Items that cast spells from the Spellwright mod: {@code spell: fireball}.
 *
 * This looks up the other mod's code by name while the game runs ("reflection") instead of importing it. That way
 * Itemwright can be built and played without Spellwright. If that mod renames one of the things used here, the link
 * switches itself off and says so in the log.
 */
public final class MagicSpellsLink {
    private static final String PACKAGE = "com.example.magicspells.";
    private static final List<String> TARGETS = List.of("self", "other", "aim");

    private final Method findSpell, allSpells, internalName, processSubspell, castSubspell;
    private final Constructor<?> newSubspell, newSpellData;
    private final Class<?> instantSpell, targetedSpell;
    /** Tells if a spell is doing damage right now. Null in versions without it. */
    @Nullable private Method spellDamage;
    /** Null in versions without it. */
    @Nullable private final Method fillIn;
    /** Null if Spellwright isn't installed or isn't a version we understand. */
    @Nullable private static volatile MagicSpellsLink instance;

    /** Spells wait for the end of the tick, so one that kills or pushes something can't upset the hit that caused it. */
    private List<Runnable> waiting = new ArrayList<>();
    /** The game time at which someone can use a skill again. */
    private final Map<UUID, Map<String, Long>> readyAt = new HashMap<>();
    @Nullable private LivingEntity casting;

    private MagicSpellsLink() throws ReflectiveOperationException {
        Class<?> manager = Class.forName(PACKAGE + "spell.SpellManager");
        Class<?> subspell = Class.forName(PACKAGE + "spell.Subspell");
        Class<?> data = Class.forName(PACKAGE + "spell.SpellData");
        findSpell = manager.getMethod("find", String.class);
        allSpells = manager.getMethod("all");
        internalName = Class.forName(PACKAGE + "spell.Spell").getMethod("getInternalName");
        newSubspell = subspell.getConstructor(String.class);
        processSubspell = subspell.getMethod("process");
        castSubspell = subspell.getMethod("subcast", data, boolean.class);
        newSpellData = data.getConstructor(LivingEntity.class, LivingEntity.class, float.class);
        instantSpell = Class.forName(PACKAGE + "spell.InstantSpell");
        targetedSpell = Class.forName(PACKAGE + "spell.TargetedSpell");
        try {
            spellDamage = Class.forName(PACKAGE + "util.DamageUtil").getMethod("isSpellDamage");
        } catch (NoSuchMethodException e) {
            spellDamage = null;
        }
        fillIn = findFillIn(data);
    }

    @Nullable
    private static Method findFillIn(Class<?> data) {
        try {
            return Class.forName("com.example.magicspells.variables.Placeholders").getMethod("replace", String.class, data, LivingEntity.class);
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    public static boolean isAvailable() { return instance != null; }

    /** Lets Spellwright fill in a code like {@code %player:mana%}. Without it, or with an older version, the code stays as it is. */
    public static String fill(String code, LivingEntity player) {
        MagicSpellsLink link = instance;
        if (link == null || link.fillIn == null) return code;
        try {
            return (String) call(link.fillIn, null, code, link.newSpellData.newInstance(player, null, 1f), player);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Does nothing without Spellwright. */
    public static void start() {
        if (!ModList.get().isLoaded("magicspells")) return;
        try {
            MagicSpellsLink link = new MagicSpellsLink();
            SkillReaders.add("spell", link::read, link::isActing);
            NeoForge.EVENT_BUS.register(link);
            instance = link;
            ItemwrightMod.LOGGER.info("Found Spellwright: items can use 'spell'");
        } catch (ReflectiveOperationException | LinkageError e) {
            ItemwrightMod.LOGGER.error("Spellwright is installed, but this version doesn't work with items", e);
        }
    }

    private boolean isActing(LivingEntity user) {
        // A projectile hits much later than it was cast.
        return casting == user || spellDamage != null && (boolean) call(spellDamage, null);
    }

    @Nullable
    private BiFunction<LivingEntity, LivingEntity, Long> read(String item, int number, Trigger trigger, ConfigNode node) {
        String name = node.text("spell", null);
        float power = (float) node.number("power", 1, 0, 1000);
        double chance = node.chance("chance", 1);
        boolean cost = node.bool("cost", false);
        // Without any wait, a spell that hurts someone with an item like this could go back and forth forever.
        int cooldown = Math.max(1, SkillReaders.ticks(node.number("cooldown", 0.5, 0, 86400)));
        String usual = switch (trigger) {
            case ATTACK, HURT, HOOK -> "other";
            case USE -> "aim";
            case KILL, CONSUME, TIMER -> "self";
        };
        String target = node.text("target", usual);
        if (!TARGETS.contains(target)) node.get("target").error("the target of a spell is one of " + String.join(", ", TARGETS) + "." + Suggest.closest(target, TARGETS));
        else if (target.equals("other") && !usual.equals("other")) node.get("target").error("there is no 'other' with when: " + trigger.id() + ". Use self or aim");
        node.finish();
        if (name == null) return null;
        // Only a warning: it may still be made in the Spell Forge.
        if (call(findSpell, null, name) == null) node.get("spell").warn("there is no spell called '" + name + "'." + Suggest.closest(name, spellNames()));

        String key = item + "#" + number;
        return (user, other) -> {
            if (target.equals("other") && other == null) return 0L; // hurt by falling: there's nobody to aim at
            long now = user.level().getGameTime();
            Map<String, Long> mine = readyAt.computeIfAbsent(user.getUUID(), id -> new HashMap<>());
            long left = mine.getOrDefault(key, 0L) - now;
            if (left > 0) return left;
            if (chance < 1 && user.getRandom().nextDouble() >= chance) return 0L;
            mine.put(key, now + cooldown);
            LivingEntity at = target.equals("self") ? user : target.equals("other") ? other : null;
            waiting.add(() -> cast(user, at, name, power, cost && user instanceof Player));
            return 0L;
        };
    }

    private List<String> spellNames() {
        List<String> names = new ArrayList<>();
        for (Object spell : (Collection<?>) call(allSpells, null)) names.add((String) call(internalName, spell));
        return names;
    }

    /** @param target null to let the spell look for one itself, usually where the caster looks */
    private void cast(LivingEntity caster, @Nullable LivingEntity target, String name, float power, boolean cost) {
        if (caster.isRemoved() || !caster.isAlive() || target != null && target.isRemoved()) return;
        Object spell = call(findSpell, null, name);
        if (spell == null) return;
        // "hard" is how players cast: it takes mana and waits for the spell's own cooldown. "partial" is just the spell.
        String options = "mode=" + (cost ? "hard" : "partial");
        // "Instant" spells happen around the caster or go where they look. With a target, a missile would start at its feet.
        // (In Spellwright's code a "targeted" spell is a kind of instant spell, but those do need the target.)
        if (instantSpell.isInstance(spell) && !targetedSpell.isInstance(spell)) options += ";targeting=none";
        LivingEntity before = casting;
        casting = caster;
        try {
            Object subspell = newSubspell.newInstance(name + "(" + options + ")");
            // true: the item chose this target, so the spell's own can-target list doesn't matter.
            if ((boolean) call(processSubspell, subspell)) call(castSubspell, subspell, newSpellData.newInstance(caster, target, power), true);
        } catch (ReflectiveOperationException | RuntimeException e) {
            // One bad spell shouldn't take the whole server down.
            ItemwrightMod.LOGGER.error("An item couldn't cast {}", name, e);
        } finally {
            casting = before;
        }
    }

    @SubscribeEvent
    public void onTick(ServerTickEvent.Post event) {
        if (waiting.isEmpty()) return;
        List<Runnable> now = waiting;
        waiting = new ArrayList<>(); // what these cause has to wait for the next tick
        now.forEach(Runnable::run);
    }

    @SubscribeEvent
    public void onStopped(ServerStoppedEvent event) {
        waiting = new ArrayList<>();
        readyAt.clear();
    }

    private static Object call(Method method, @Nullable Object on, Object... arguments) {
        try {
            return method.invoke(on, arguments);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Spellwright had a problem in " + method.getName(), e);
        }
    }
}
