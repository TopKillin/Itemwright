package com.example.itemwright.config;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.arguments.item.ItemParser;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/** Turns names from the item files ("iron_axe", "minecraft:sharpness") into real game things. */
public final class GameLookup {
    private final HolderLookup.Provider registries;

    public GameLookup(HolderLookup.Provider registries) { this.registries = registries; }

    /** Finds an entry in one of the game's registries, noting a problem on {@code node} if there's no such thing. */
    @Nullable
    public <T> Holder<T> find(@Nullable ConfigNode node, Registry<T> registry, String kind) {
        if (node == null) return null;
        String text = node.asText();
        return text == null ? null : find(node, text, registry, kind);
    }

    /** The same for a name that isn't the value of the node, for example because it's the option itself. */
    @Nullable
    public <T> Holder<T> find(ConfigNode node, String text, Registry<T> registry, String kind) {
        ResourceLocation id = ResourceLocation.tryParse(text);
        if (id != null) {
            Optional<Holder.Reference<T>> found = registry.getHolder(ResourceKey.create(registry.key(), id));
            if (found.isPresent()) return found.get();
        }
        node.error("there is no " + kind + " called '" + text + "'." + closest(text, registry.keySet(), Set.of()));
        return null;
    }

    /** The same for things that come from data packs and so can be different in every world, like enchantments. */
    @Nullable
    public <T> Holder<T> findIn(ConfigNode node, String text, ResourceKey<Registry<T>> registry, String kind) {
        ResourceLocation id = ResourceLocation.tryParse(text);
        HolderLookup.RegistryLookup<T> all = registries.lookupOrThrow(registry);
        Optional<Holder.Reference<T>> found = id == null ? Optional.empty() : all.get(ResourceKey.create(registry, id));
        if (found.isPresent()) return found.get();
        node.error("there is no " + kind + " called '" + text + "'."
                + closest(text, all.listElementIds().map(ResourceKey::location).toList(), Set.of()));
        return null;
    }

    /**
     * " Did you mean 'x'?" for a name that doesn't exist. If it's something from another mod, the name of that mod was
     * probably forgotten: "arlong" instead of "thatmod:arlong".
     *
     * @param ours names from the user's own files that are fine too
     */
    public static String closest(String typed, Collection<ResourceLocation> ids, Collection<String> ours) {
        if (!typed.contains(":")) {
            for (ResourceLocation id : ids) {
                if (id.getPath().equals(typed)) return " Did you mean '" + id + "'?";
            }
        }
        List<String> known = new ArrayList<>(names(ids.stream(), typed));
        known.addAll(ours);
        return Suggest.closest(typed, known);
    }

    /** These ids, written the way the user wrote theirs (with or without "minecraft:"). */
    private static List<String> names(Stream<ResourceLocation> ids, String typed) {
        return ids
                .map(key -> key.getNamespace().equals("minecraft") && !typed.contains(":") ? key.getPath() : key.toString())
                .toList();
    }

    /** A normal item written like in /give: {@code iron_axe} or {@code iron_axe[unbreakable={}]}. */
    @Nullable
    public ItemStack normalItem(ConfigNode node) {
        String text = node.asText();
        if (text == null) return null;
        String plainId = text.split("\\[", 2)[0];
        ResourceLocation id = ResourceLocation.tryParse(plainId);
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) {
            node.error("there is no item called '" + plainId + "'." + closest(plainId, BuiltInRegistries.ITEM.keySet(), Set.of()));
            return null;
        }
        try {
            StringReader reader = new StringReader(text);
            ItemParser.ItemResult result = new ItemParser(registries).parse(reader);
            if (reader.canRead()) {
                node.error("there is extra text after the item: '" + reader.getRemaining() + "'");
                return null;
            }
            return new ItemStack(result.item(), 1, result.components());
        } catch (CommandSyntaxException e) {
            node.error("can't read this item: " + e.getMessage());
            return null;
        }
    }
}
