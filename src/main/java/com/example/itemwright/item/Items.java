package com.example.itemwright.item;

import com.example.itemwright.ItemwrightMod;
import com.example.itemwright.config.GameLookup;
import com.example.itemwright.config.Problems;
import com.example.itemwright.config.YamlFolder;
import com.example.itemwright.network.ItemListPayload;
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
    private static List<String> keptOld = List.of();
    private static Path folder = ItemwrightMod.folder();
    /** Mods that use our items and want to look again when those change. */
    private static final List<Runnable> LISTENERS = new ArrayList<>();

    public static Map<String, ItemDefinition> all() { return items; }

    public static List<Problems.Problem> problems() { return problems.all(); }

    /** Items whose new version was broken, so the previous one is still in use. */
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
        items = Map.copyOf(YamlFolder.load(folder, "items", "item", problems, items, ItemDefinition::file, kept,
                (id, node) -> ItemDefinition.parse(id, node, lookup)));
        keptOld = List.copyOf(kept);
    }

    private static void readSkills() {
        Map<String, ItemDefinition> ready = new TreeMap<>();
        // The old version of a broken item keeps the skills it had. Its mistakes were already reported.
        new TreeMap<>(items).forEach((id, item) -> ready.put(id, keptOld.contains(id) ? item : item.withSkills(SkillReaders.read(item))));
        items = Map.copyOf(ready);
        ItemwrightMod.LOGGER.info("Loaded {} items", items.size());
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
        keptOld = List.of();
    }

    /** When someone joins. Their game needs the items for the creative menu and the Spell Forge. */
    @SubscribeEvent
    static void onSync(OnDatapackSyncEvent event) {
        ItemListPayload list = ItemListPayload.current();
        event.getRelevantPlayers().forEach(player -> PacketDistributor.sendToPlayer(player, list));
    }

    private Items() {}
}
