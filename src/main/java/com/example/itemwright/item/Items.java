package com.example.itemwright.item;

import com.example.itemwright.ItemwrightMod;
import com.example.itemwright.config.GameLookup;
import com.example.itemwright.config.Needs;
import com.example.itemwright.config.Problems;
import com.example.itemwright.config.YamlFolder;
import com.example.itemwright.forge.Forges;
import com.example.itemwright.network.ItemListPayload;
import com.example.itemwright.slots.Slotting;
import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The loaded items.
 *
 * Loading goes in two steps, because items and other mods need each other. A mob can drop an item, so the items have to be
 * there before Mobwright reads its mobs. But a skill of an item can summon a mob or cast a spell, so skills are read last.
 */
@EventBusSubscriber(modid = ItemwrightMod.MODID)
public final class Items {
    private static Map<String, ItemDefinition> items = Map.of();
    private static Problems problems = new Problems();
    private static List<String> keptOld = List.of(), brokenItems = List.of();
    /** Counts how often everything was read. */
    private static int generation;
    private static Path folder = ItemwrightMod.folder();
    /** Mods that use our items and want to look again when those change. They can add themselves at the same moment. */
    private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();

    public static Map<String, ItemDefinition> all() { return items; }

    static int generation() { return generation; }

    public static List<Problems.Problem> problems() { return problems.all(); }

    /** Items, slots, attunements and forges whose new version was broken, so the previous one is still in use. */
    public static List<String> keptOld() { return keptOld; }

    public static void onChange(Runnable listener) { LISTENERS.add(listener); }

    public static void reload(MinecraftServer server) { reload(server, folder); }

    /** Reads the files from another folder, for tests (also other mods' tests). */
    public static void reload(MinecraftServer server, Path from) {
        folder = from;
        readItems(server);
        LISTENERS.forEach(Runnable::run);
        readSkills();
        PacketDistributor.sendToAllPlayers(ItemListPayload.current());
    }

    private static void readItems(MinecraftServer server) {
        problems = new Problems();
        List<String> kept = new ArrayList<>();
        GameLookup lookup = new GameLookup(server.registryAccess());
        List<Runnable> checks = new ArrayList<>();
        items = Map.copyOf(YamlFolder.load(folder, "items", "item", problems, items, ItemDefinition::file, kept,
                (id, node) -> ItemDefinition.parse(id, node, lookup, checks)));
        brokenItems = List.copyOf(kept);
        Slotting.read(folder, lookup, problems, kept, checks);
        Forges.read(folder, lookup, problems, kept, checks);
        // Items, slots, attunements and forges all use each other's names.
        checks.forEach(Runnable::run);
        keptOld = List.copyOf(kept);
    }

    private static void readSkills() {
        Needs.checkNames();
        Map<String, ItemDefinition> ready = new TreeMap<>();
        // The old version of a broken item keeps the skills it had. Its mistakes were already reported.
        new TreeMap<>(items).forEach((id, item) -> ready.put(id, brokenItems.contains(id) ? item : item.withSkills(SkillReaders.read(item))));
        items = Map.copyOf(ready);
        Slotting.finish();
        generation++;
        ItemwrightMod.LOGGER.info("Loaded {} items, {} kinds of slots, {} attunements and {} forges", items.size(), Slotting.kinds().size(), Slotting.attunements().size(), Forges.kinds().size());
        problems.all().forEach(problem -> ItemwrightMod.LOGGER.warn("{}", problem));
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void beforeOtherMods(ServerAboutToStartEvent event) { readItems(event.getServer()); }

    /** By now every mod has loaded its files. Nothing in the world has moved yet. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    static void afterOtherMods(ServerStartingEvent event) { readSkills(); }

    @SubscribeEvent
    static void onStopped(ServerStoppedEvent event) {
        items = Map.of();
        keptOld = brokenItems = List.of();
        Slotting.clear();
        Forges.clear();
    }

    /** When someone joins. Their game needs the items for the creative menu and the Spell Forge. */
    @SubscribeEvent
    static void onSync(OnDatapackSyncEvent event) {
        ItemListPayload list = ItemListPayload.current();
        event.getRelevantPlayers().forEach(player -> PacketDistributor.sendToPlayer(player, list));
    }

    private Items() {}
}
