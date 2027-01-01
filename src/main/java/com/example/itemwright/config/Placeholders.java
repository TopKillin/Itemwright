package com.example.itemwright.config;

import com.example.itemwright.item.ItemDefinition;
import com.example.itemwright.item.Items;
import com.example.itemwright.link.MagicSpellsLink;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Codes in the lore of an item that turn into a value: {@code %player:health%}, {@code %player:mana:0%}.
 * They are the same ones as in Spellwright and Mobwright, and Spellwright fills in what's about magic.
 */
public final class Placeholders {
    /** What every player and creature has. */
    private static final Set<String> OWN = Set.of("name", "health", "max-health", "world", "x", "y", "z", "xp-level");
    /** Only Spellwright knows these. Without it they are 0. */
    private static final Set<String> MAGIC = Set.of("mana", "max-mana", "magic-level", "class", "subclass"), MAGIC_OF = Set.of("rank", "cooldown", "resource", "max-resource", "job-level");
    /** Also variables of Spellwright, like %var:souls%. */
    public static final Pattern CODE = Pattern.compile("%(?:(?<who>player|caster|target):(?<key>[\\w-]+)(?::(?<rest>[^%]+))?|(?<var>(?:var|castervar|targetvar|playervar):[^%]+))%",
            Pattern.CASE_INSENSITIVE);

    /** The code for the line under an item that says who can use it. Only we put it there. */
    public static String needsOf(String item) { return "%player:needs:" + item + "%"; }

    /** "Needs Fire Mage, Smith level 10", with what this player has in green and the rest in red. */
    private static String needs(String item, ServerPlayer player) {
        ItemDefinition found = Items.all().get(item);
        if (found == null) return "";
        return "\u00a77Needs " + found.needs().all().stream().map(need -> (need.isMet(player) ? "\u00a7a" : "\u00a7c") + need.text()).collect(Collectors.joining("\u00a77, "));
    }

    /** The value of one code, for the player who looks at the item. */
    public static String valueOf(String text, ServerPlayer player) {
        Matcher code = CODE.matcher(text);
        if (!code.matches()) return text;
        boolean variable = code.group("var") != null;
        if (!variable && code.group("who").equalsIgnoreCase("target")) return "";
        if (!variable && keyOf(code).equals("needs") && code.group("rest") != null) return needs(code.group("rest"), player);
        if (variable || !OWN.contains(keyOf(code))) {
            String value = MagicSpellsLink.fill(text, player);
            // An older Spellwright leaves it as it is.
            return !value.equals(text) ? value : !variable && keyOf(code).endsWith("class") ? "" : variable || MAGIC.contains(keyOf(code)) || MAGIC_OF.contains(keyOf(code)) ? "0" : "";
        }
        String decimals = code.group("rest");
        return switch (keyOf(code)) {
            case "name" -> player.getName().getString();
            case "world" -> player.level().dimension().location().getPath();
            case "health" -> number(player.getHealth(), decimals);
            case "max-health" -> number(player.getMaxHealth(), decimals);
            case "x" -> number(decimals == null ? player.getBlockX() : player.getX(), decimals);
            case "y" -> number(decimals == null ? player.getBlockY() : player.getY(), decimals);
            case "z" -> number(decimals == null ? player.getBlockZ() : player.getZ(), decimals);
            default -> number(player.experienceLevel, decimals);
        };
    }

    private static String keyOf(Matcher code) { return code.group("key").toLowerCase(Locale.ROOT).replace('_', '-'); }

    /** Warns about mistakes in a text. The rest of it still works. */
    public static void check(@Nullable ConfigNode node) {
        if (node == null || !node.isValue()) return;
        Matcher code = CODE.matcher(node.asText());
        while (code.find()) {
            if ("target".equalsIgnoreCase(code.group("who")) || code.group().toLowerCase(Locale.ROOT).startsWith("%targetvar:")) {
                node.warn(code.group() + " is always empty here, because an item has no target. Use %player:...%");
                continue;
            }
            boolean variable = code.group("var") != null, magic = variable || MAGIC.contains(keyOf(code)) || MAGIC_OF.contains(keyOf(code));
            if (magic) {
                if (!MagicSpellsLink.isAvailable()) node.warn(code.group() + " needs the Spellwright mod");
                else if (!variable && MAGIC_OF.contains(keyOf(code)) && code.group("rest") == null) node.warn(code.group() + " needs a name too, like %player:" + keyOf(code) + (keyOf(code).endsWith("resource") ? ":mana%" : keyOf(code).equals("job-level") ? ":miner%" : ":fireball%"));
            } else if (!OWN.contains(keyOf(code))) {
                List<String> all = Stream.of(OWN, MAGIC, MAGIC_OF).flatMap(Set::stream).sorted().toList();
                node.warn(code.group() + " isn't something it can show. Use one of " + String.join(", ", all) + "." + Suggest.closest(keyOf(code), all));
            } else if (code.group("rest") != null && !code.group("rest").matches("\\d")) {
                node.warn("the end of " + code.group() + " has to be the number of decimals, like :0");
            }
        }
    }

    private static String number(double value, @Nullable String decimals) {
        if (decimals != null && decimals.matches("\\d")) return String.format(Locale.ROOT, "%." + decimals + "f", value);
        // 20 instead of 20.0, and 12.3 instead of 12.300000190734863
        return String.format(Locale.ROOT, "%.2f", value).replaceAll("\\.?0+$", "");
    }

    private Placeholders() {}
}
