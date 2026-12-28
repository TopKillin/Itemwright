package com.example.itemwright.slots;

import com.example.itemwright.item.CustomItems;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What fits where. Players' games get this from the server, because in the creative menu everything happens on their side.
 *
 * @param kinds       the names of empty slots
 * @param attunements the names of attunements
 * @param pieces      the items that fit in slots. For how they are written, see {@link Gear#match}
 * @param tools       the items that take things out again
 * @param forgeOnly   the kinds of slots that only a forge can fill
 */
public record SlotRules(Map<String, Component> kinds, Map<String, Component> attunements, Map<String, Piece> pieces, Map<String, Tool> tools, List<String> forgeOnly) {
    /**
     * @param kinds the kinds of slots it fits in
     * @param gives how much of which attunement it gives
     */
    public record Piece(List<String> kinds, Map<String, Integer> gives) {
        static final StreamCodec<RegistryFriendlyByteBuf, Piece> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Piece::kinds,
                ByteBufCodecs.map(LinkedHashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT), Piece::gives, Piece::new);
    }

    /**
     * @param kinds  the kinds of slots it works on. Empty: all
     * @param breaks how likely it is that what comes out is lost
     * @param usedUp each use costs one
     */
    public record Tool(List<String> kinds, float breaks, boolean usedUp) {
        static final StreamCodec<RegistryFriendlyByteBuf, Tool> CODEC = StreamCodec.composite(
                ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Tool::kinds, ByteBufCodecs.FLOAT, Tool::breaks,
                ByteBufCodecs.BOOL, Tool::usedUp, Tool::new);

        boolean worksOn(String kind) { return kinds.isEmpty() || kinds.contains(kind); }
    }

    private static final StreamCodec<RegistryFriendlyByteBuf, Map<String, Component>> NAMES =
            ByteBufCodecs.map(LinkedHashMap::new, ByteBufCodecs.STRING_UTF8, ComponentSerialization.STREAM_CODEC);
    public static final StreamCodec<RegistryFriendlyByteBuf, SlotRules> CODEC = StreamCodec.composite(NAMES, SlotRules::kinds, NAMES, SlotRules::attunements,
            ByteBufCodecs.map(LinkedHashMap::new, ByteBufCodecs.STRING_UTF8, Piece.CODEC), SlotRules::pieces,
            ByteBufCodecs.map(LinkedHashMap::new, ByteBufCodecs.STRING_UTF8, Tool.CODEC), SlotRules::tools, ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), SlotRules::forgeOnly, SlotRules::new);

    public static final SlotRules NONE = new SlotRules(Map.of(), Map.of(), Map.of(), Map.of(), List.of());

    /** The ones of the server you're playing on. */
    public static volatile SlotRules client = NONE;

    @Nullable
    public Piece pieceOf(ItemStack stack) { return find(pieces, stack); }

    /** Something can go in this slot by hand. */
    public boolean fitsByHand(Piece piece, String kind) { return piece.kinds().contains(kind) && !forgeOnly.contains(kind); }

    @Nullable
    public Tool toolOf(ItemStack stack) { return find(tools, stack); }

    @Nullable
    private static <T> T find(Map<String, T> entries, ItemStack stack) {
        String custom = CustomItems.idOf(stack);
        if (custom == null) return entries.isEmpty() ? null : find(entries, stack, Set.of());
        // Something you made from an emerald isn't an emerald.
        T found = entries.get("itemwright:" + custom);
        return found != null ? found : entries.get(custom);
    }

    /** The entry that fits this item best. */
    @Nullable
    static <T> T find(Map<String, T> entries, ItemStack stack, Set<String> words) {
        T best = null;
        int bestScore = 0;
        for (Map.Entry<String, T> entry : entries.entrySet()) {
            int score = Gear.match(entry.getKey(), stack, words);
            if (score <= bestScore) continue;
            best = entry.getValue();
            bestScore = score;
        }
        return best;
    }

    /** "blood_moon" to "Blood moon", for things without a name. */
    public static String title(String id) {
        String words = id.replace('_', ' ').replace('-', ' ').trim();
        return words.isEmpty() ? id : Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }
}
