package com.example.itemwright;

import com.example.itemwright.forge.Forges;
import com.example.itemwright.item.Pull;
import com.example.itemwright.link.MagicSpellsLink;
import com.example.itemwright.network.ForgeOptionsPayload;
import com.example.itemwright.network.ItemListPayload;
import com.example.itemwright.network.LoreCodesPayload;
import com.mojang.logging.LogUtils;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * Itemwright: make your own items in text files, for players and for other mods.
 *
 * Where to find what:
 *  - item/     reading, recognising and updating items, and when their skills go off
 *  - slots/    slots in items, what fits in them and what that does
 *  - forge/    the forge: which blocks belong around it, and what it makes
 *  - api/      what other mods can use
 *  - link/     working together with the Spellwright mod
 *  - config/   reading YAML files with good error messages
 *  - network/  telling players' games which items there are
 *  - client/   the page in the creative menu
 *  - command/  /itemwright
 */
@Mod(ItemwrightMod.MODID)
public class ItemwrightMod {
    public static final String MODID = "itemwright";
    public static final Logger LOGGER = LogUtils.getLogger();

    /** One of every item of the server you're playing on. Always empty on a dedicated server. */
    public static volatile Map<String, ItemStack> clientItems = Map.of();

    public ItemwrightMod(IEventBus modEventBus) {
        ModComponents.COMPONENTS.register(modEventBus);
        Forges.register(modEventBus);
        ModTabs.TABS.register(modEventBus);
        modEventBus.addListener(ItemwrightMod::registerPayloads);
        Pull.start();
        MagicSpellsLink.start();
        prepareFolder(folder(), FMLPaths.CONFIGDIR.get().resolve("mobwright/items"),
                ModList.get().isLoaded("magicspells"), ModList.get().isLoaded("mobwright"));
        // Everything else uses @EventBusSubscriber classes, which NeoForge finds automatically.
    }

    /** config/itemwright */
    public static Path folder() { return FMLPaths.CONFIGDIR.get().resolve(MODID); }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        // The method is only looked up when a message arrives, so a dedicated server never needs the client classes.
        event.registrar("4").playToClient(ItemListPayload.TYPE, ItemListPayload.CODEC,
                (payload, context) -> com.example.itemwright.client.ClientItems.receive(payload))
                .playToClient(ForgeOptionsPayload.TYPE, ForgeOptionsPayload.CODEC,
                        (payload, context) -> com.example.itemwright.client.ForgeScreen.receive(payload))
                .playToClient(LoreCodesPayload.TYPE, LoreCodesPayload.CODEC,
                        (payload, context) -> com.example.itemwright.client.LoreText.receive(payload));
    }

    /**
     * First start only. Items made with an older Mobwright are copied. The old files stay where they are, but nothing
     * reads them any more. Without those you get examples, for the mods you have.
     */
    static void prepareFolder(Path folder, Path old, boolean spells, boolean mobs) {
        // An older Itemwright didn't have slots or forges yet, so these are looked at separately.
        boolean slots = !Files.exists(folder.resolve("slots")) && !Files.exists(folder.resolve("attunements"));
        boolean forges = !Files.exists(folder.resolve("forges"));
        try {
            if (!Files.exists(folder.resolve("items")) && !copyOld(folder.resolve("items"), old)) {
                copyExample(folder, "items/examples.yml");
                if (spells) copyExample(folder, "items/examples-magicspells.yml");
                if (mobs) copyExample(folder, "items/examples-mobwright.yml");
            }
            if (forges) {
                copyExample(folder, "forges/examples.yml");
                copyExample(folder, "items/examples-forge.yml");
                copyExample(folder, "slots/examples-forge.yml");
                copyExample(folder, spells ? "attunements/examples-forge-magicspells.yml" : "attunements/examples-forge.yml");
            }
            // These came later. The note says you had them, so they don't come back after you delete them.
            Path had = folder.resolve(".examples");
            if (!Files.exists(had)) {
                copyExample(folder, "slots/examples-runes.yml");
                copyExample(folder, "attunements/examples-runes.yml");
                copyExample(folder, "items/examples-runes.yml");
                copyExample(folder, "forges/examples-runes.yml");
                Files.writeString(had, "Itemwright put examples-runes.yml in these folders. With this file here, it won't do that again.\n");
            }
            if (!slots) return;
            copyExample(folder, "slots/examples.yml");
            copyExample(folder, "attunements/examples.yml");
            copyExample(folder, "items/examples-slots.yml");
            if (!spells) return;
            copyExample(folder, "attunements/examples-magicspells.yml");
            copyExample(folder, "items/examples-slots-magicspells.yml");
        } catch (IOException e) {
            LOGGER.error("Couldn't fill {}", folder, e);
        }
    }

    /** @return false if there was nothing to copy */
    private static boolean copyOld(Path target, Path old) throws IOException {
        List<Path> files = new ArrayList<>();
        if (Files.isDirectory(old)) {
            try (Stream<Path> all = Files.walk(old)) {
                all.filter(Files::isRegularFile).forEach(files::add);
            }
        }
        for (Path file : files) {
            Path copy = target.resolve(old.relativize(file).toString());
            Files.createDirectories(copy.getParent());
            Files.copy(file, copy);
        }
        if (files.isEmpty()) return false;
        LOGGER.info("Copied {} item files from {} to {}. Change them there from now on", files.size(), old, target);
        return true;
    }

    private static void copyExample(Path folder, String name) throws IOException {
        Path target = folder.resolve(name);
        if (Files.exists(target)) return;
        Files.createDirectories(target.getParent());
        try (InputStream in = ItemwrightMod.class.getResourceAsStream("/examples/" + name)) {
            if (in == null) throw new IOException("missing from the mod: " + name);
            Files.copy(in, target);
        }
    }
}
