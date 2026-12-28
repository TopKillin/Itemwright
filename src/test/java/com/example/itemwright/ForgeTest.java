package com.example.itemwright;

import com.example.itemwright.api.ItemwrightApi;
import com.example.itemwright.forge.ForgeBlock;
import com.example.itemwright.forge.ForgeBlockEntity;
import com.example.itemwright.forge.ForgeMenu;
import com.example.itemwright.forge.ForgeOption;
import com.example.itemwright.forge.Forges;
import com.example.itemwright.network.ForgeOptionsPayload;
import com.example.itemwright.network.ItemListPayload;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.testframework.junit.EphemeralTestServerProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(EphemeralTestServerProvider.class)
class ForgeTest {
    /** High up, so the ground doesn't count. */
    private static final BlockPos FORGE = new BlockPos(8, 100, 8);
    private static final int ANVIL = 9;
    private static final String FORGES = """
            red:
              name: "&cRed one"
              around: { redstone_block: 2, "#minecraft:logs": 1, oak_log: 3 }
              anvil:
                - { item: sword, with: { berry: 1, gold_ingot: 3 }, power: 6, levels: 5, slots: { belly: 1 }, puts-in: belly }
                - { item: [ iron_sword, stone_sword ], with: { lava_bucket: 1 }, gives: better }
                - { item: sword, with: { flint: 1 }, slots: { rune: 1-3 } }
            dark:
              needs: { stone: 3, lava: 1 }
              anvil: [ { item: stick, gives: diamond, levels: 1 } ]
            grid:
              around: { sponge: 1 }
              crafts:
                - { gives: better, time: 2, slots: { rune: 2-3 }, grid: [ [ none, iron_ingot ], [ stick, "#minecraft:planks" ] ] }
                - { gives: better, time: 1, power: 5, slots: { rune: 6 }, grid: [ [ none, iron_ingot ], [ stick, "#minecraft:planks" ] ] }
                - { gives: arrow, amount: 4, time: 0.5, items: { flint: 3, berry: 1, lava_bucket: 1 } }
            """;
    private static final String ITEMS = """
            better: { item: diamond_sword, slots: { rune: 1 } }
            fire_berry: { item: apple, gear: berry, fits: belly, gives: { fire: 1 } }
            ice_berry: { item: apple, gear: berry, fits: belly, gives: { ice: 1 } }
            """;

    @TempDir
    Path folder;
    private TestServer game;
    private ServerPlayer player;

    @BeforeEach
    void setUp(MinecraftServer server) {
        game = new TestServer(server, folder);
        game.run(level -> {
            level.setChunkForced(0, 0, true);
            BlockPos.betweenClosed(FORGE.offset(-4, -3, -4), FORGE.offset(4, 3, 4)).forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2));
            level.setBlock(FORGE, Forges.BLOCK.get().defaultBlockState(), 2);
        });
        player = game.addPlayer(new Vec3(8.5, 101, 6.5));
    }

    @AfterEach
    void cleanUp() { game.cleanUp(); }

    private List<String> load(String forges, String items) throws Exception {
        write("slots", "belly: {}\nrune: {}");
        write("attunements", "fire: { bonuses: [ { stats: { damage: 3 } } ] }\nice: { bonuses: [ { stats: { damage: 1 } } ] }");
        write("forges", forges);
        return game.load(items);
    }

    private void write(String kind, String text) throws Exception {
        Files.createDirectories(folder.resolve(kind));
        Files.writeString(folder.resolve(kind + "/test.yml"), text);
    }

    private static void put(ServerLevel level, Block block, int x, int y, int z) { level.setBlock(FORGE.offset(x, y, z), block.defaultBlockState(), 2); }

    /** Opens the forge with these things on the anvil and next to it. */
    private ForgeMenu open(ServerLevel level, ItemStack... inside) {
        ForgeMenu menu = new ForgeMenu(7, player.getInventory(), (ForgeBlockEntity) level.getBlockEntity(FORGE));
        for (int i = 0; i < 14; i++) menu.getSlot(i).set(i >= ANVIL && i - ANVIL < inside.length ? inside[i - ANVIL] : ItemStack.EMPTY);
        return menu;
    }

    /** The game does this every tick. Here nothing else happens in between. */
    private static void wait(ServerLevel level, int ticks) {
        for (int i = 0; i < ticks; i++) ForgeBlockEntity.tick(level, FORGE, level.getBlockState(FORGE), (ForgeBlockEntity) level.getBlockEntity(FORGE));
    }

    private static ItemStack onAnvil(ForgeMenu menu) { return menu.getSlot(ANVIL).getItem(); }

    private static List<String> notes(ForgeMenu menu) { return menu.options().stream().map(option -> option.name().getString() + ": " + option.note().getString()).toList(); }

    private static ItemStack item(net.minecraft.world.item.Item item, int count) { return new ItemStack(item, count); }

    @Test
    void theBlocksAroundItDecide() throws Exception {
        assertEquals(List.of(), load(FORGES, ITEMS));
        game.run(level -> {
            assertEquals(List.of("Dark: Place Stone", "Grid: Place Sponge", "Red one: Place Block of Redstone"), notes(open(level)));
            put(level, Blocks.REDSTONE_BLOCK, 3, 0, 0); // too far away, too low and too high
            put(level, Blocks.REDSTONE_BLOCK, 2, -2, 0);
            put(level, Blocks.REDSTONE_BLOCK, 2, 2, 0);
            assertEquals(3, notes(open(level)).size());
            put(level, Blocks.REDSTONE_BLOCK, 2, 1, -2);
            put(level, Blocks.BIRCH_LOG, -2, -1, 0);
            put(level, Blocks.OAK_LOG, 1, 0, 0);
            assertEquals(3, open(level).options().size());
            assertTrue(open(level).options().getFirst().details().toString().contains("Power: 6 of 6"), "2 + 1 + 3");

            // The other one works at the same time, but only with a real source of lava.
            for (int x = -1; x < 2; x++) put(level, Blocks.STONE, x, -1, 0);
            level.setBlock(FORGE.offset(0, -1, 2), Blocks.LAVA.defaultBlockState().setValue(LiquidBlock.LEVEL, 3), 2);
            assertEquals(3, open(level).options().size());
            put(level, Blocks.LAVA, 0, -1, 2);
            assertEquals(4, open(level).options().size());
            assertEquals(List.of("Diamond: Needs 1 level"), notes(open(level, item(Items.STICK, 1))));
            assertEquals(List.of(), notes(open(level, item(Items.DIRT, 1))));
        });
    }

    /** Fills the grid, row by row. */
    private ForgeMenu craft(ServerLevel level, ItemStack... grid) {
        ForgeMenu menu = open(level);
        for (int i = 0; i < grid.length; i++) menu.getSlot(i).set(grid[i]);
        return menu;
    }

    @Test
    void craftingTakesTime() throws Exception {
        assertEquals(List.of(), load(FORGES, ITEMS));
        game.run(level -> {
            ItemStack none = ItemStack.EMPTY;
            // In a corner, and the other way around.
            ForgeMenu menu = craft(level, none, none, none, none, item(Items.IRON_INGOT, 2), none, none, item(Items.BIRCH_PLANKS, 1), item(Items.STICK, 1));
            wait(level, 60);
            assertTrue(onAnvil(menu).isEmpty(), "the blocks around it aren't there yet");
            put(level, Blocks.SPONGE, 2, 0, 0);
            ForgeBlockEntity forge = (ForgeBlockEntity) level.getBlockEntity(FORGE);
            menu.getSlot(4).set(item(Items.IRON_INGOT, 2));
            wait(level, 30);
            assertEquals(List.of("Diamond Sword: Takes 2 seconds"), notes(menu));
            assertTrue(menu.options().getFirst().ready());
            assertTrue(level.getBlockState(FORGE).getValue(ForgeBlock.LIT));
            // Shift-click doesn't disturb it.
            player.getInventory().setItem(0, item(Items.IRON_INGOT, 1));
            player.getInventory().setItem(1, item(Items.DIRT, 1));
            menu.quickMoveStack(player, 14 + 27);
            menu.quickMoveStack(player, 14 + 28);
            assertEquals(3, menu.getSlot(4).getItem().getCount());
            assertTrue(menu.getSlot(ANVIL + 1).getItem().is(Items.DIRT));
            menu.getSlot(4).set(item(Items.IRON_INGOT, 2));
            assertTrue(onAnvil(menu).isEmpty());
            // It goes on where it was after leaving the world.
            forge.loadWithComponents(forge.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
            wait(level, 9);
            assertTrue(onAnvil(menu).isEmpty());
            wait(level, 1);
            assertEquals("better", ItemwrightApi.idOf(onAnvil(menu)));
            assertTrue(Set.of(2, 3).contains(ItemwrightApi.slots(onAnvil(menu)).get("rune")));
            assertEquals(1, menu.getSlot(4).getItem().getCount());
            assertTrue(menu.getSlot(8).getItem().isEmpty());
            wait(level, 1);
            assertFalse(level.getBlockState(FORGE).getValue(ForgeBlock.LIT));

            // The anvil has to be empty for the next one. A stronger forge gives more.
            for (int x = -2; x < 3; x++) put(level, Blocks.SPONGE, x, 0, -2);
            menu.getSlot(7).set(item(Items.OAK_PLANKS, 1));
            menu.getSlot(8).set(item(Items.STICK, 1));
            wait(level, 60);
            assertEquals("Diamond Sword: Clear the anvil", notes(menu).getFirst());
            onAnvil(menu).setCount(0);
            menu.getSlot(8).set(item(Items.STICK, 1));
            wait(level, 20);
            assertEquals(Map.of("rune", 6), ItemwrightApi.slots(onAnvil(menu)));

            // Anywhere in the grid, in stacks.
            menu = craft(level, item(Items.FLINT, 2), none, item(Items.LAVA_BUCKET, 1), ItemwrightApi.create("ice_berry"), none, item(Items.FLINT, 1), item(Items.DIRT, 1));
            wait(level, 20);
            assertTrue(onAnvil(menu).isEmpty(), "dirt doesn't belong here");
            menu.getSlot(6).set(none);
            wait(level, 9);
            menu.getSlot(6).set(item(Items.DIRT, 1)); // starts again
            wait(level, 1);
            menu.getSlot(6).set(none);
            wait(level, 9);
            assertTrue(onAnvil(menu).isEmpty());
            wait(level, 1);
            assertEquals(4, onAnvil(menu).getCount());
            assertTrue(menu.getSlot(2).getItem().is(Items.BUCKET));
            assertTrue(menu.getSlot(0).getItem().isEmpty());
        });
    }

    @Test
    void fillingSlotsOnTheAnvil() throws Exception {
        assertEquals(List.of(), load(FORGES, ITEMS));
        write("slots", "belly: { by-hand: false }\nrune: {}");
        assertEquals(List.of(), game.load(ITEMS));
        game.run(level -> { // no blocks around it are needed
            ItemStack sword = item(Items.IRON_SWORD, 1);
            ItemwrightApi.setSlots(sword, "belly", 3);
            player.getInventory().setItem(0, sword);
            player.inventoryMenu.setCarried(ItemwrightApi.create("fire_berry"));
            player.inventoryMenu.clicked(36, 1, net.minecraft.world.inventory.ClickType.PICKUP, player);
            assertEquals(Map.of(), ItemwrightApi.attunements(sword), "not by hand");
            player.inventoryMenu.setCarried(ItemStack.EMPTY);
            player.getInventory().clearContent();

            ItemStack onIt = item(Items.IRON_SWORD, 1);
            ItemwrightApi.setSlots(onIt, "belly", 3);
            ForgeMenu menu = open(level, onIt, ItemwrightApi.create("fire_berry"), item(Items.DIRT, 5), ItemwrightApi.create("ice_berry").copyWithCount(5));
            assertEquals(List.of("Put it in the slots: Ready"), notes(menu));
            assertTrue(menu.clickMenuButton(player, menu.options().getFirst().id()));
            assertEquals(Map.of("fire", 1, "ice", 2), ItemwrightApi.attunements(onAnvil(menu)));
            assertEquals(3, menu.getSlot(ANVIL + 3).getItem().getCount());
            assertEquals(5, menu.getSlot(ANVIL + 2).getItem().getCount());
            assertFalse(menu.clickMenuButton(player, menu.options().getFirst().id()));
        });
    }

    @Test
    void aWeaponEatsSomething() throws Exception {
        assertEquals(List.of(), load(FORGES, ITEMS));
        game.run(level -> {
            for (int x = -1; x < 1; x++) put(level, Blocks.REDSTONE_BLOCK, x, 0, 2);
            ItemStack sword = item(Items.GOLDEN_SWORD, 1);
            ForgeMenu menu = open(level, sword, ItemwrightApi.create("fire_berry").copyWithCount(2), item(Items.GOLD_INGOT, 2), item(Items.GOLD_INGOT, 2));
            player.setExperienceLevels(4);
            ForgeOption option = menu.options().getFirst();
            assertEquals("Power 4 of 6", option.note().getString());
            assertFalse(menu.clickMenuButton(player, option.id()));
            put(level, Blocks.REDSTONE_BLOCK, 1, 0, 2);
            assertEquals("Needs 5 levels", menu.options().getFirst().note().getString());
            assertFalse(menu.clickMenuButton(player, option.id()));
            player.setExperienceLevels(7);
            assertTrue(menu.options().getFirst().ready());
            assertTrue(menu.clickMenuButton(player, option.id()));

            ItemStack result = onAnvil(menu);
            assertTrue(result.is(Items.GOLDEN_SWORD));
            assertEquals(Map.of("belly", 1), ItemwrightApi.slots(result));
            assertEquals(Map.of("fire", 1), ItemwrightApi.attunements(result));
            assertEquals(2, player.experienceLevel);
            assertEquals(1, menu.getSlot(ANVIL + 1).getItem().getCount());
            assertTrue(menu.getSlot(ANVIL + 2).getItem().isEmpty());
            assertEquals(1, menu.getSlot(ANVIL + 3).getItem().getCount());
            // It's full now, also for another kind.
            player.setExperienceLevels(50);
            menu.getSlot(ANVIL + 1).set(ItemwrightApi.create("ice_berry"));
            menu.getSlot(ANVIL + 2).set(item(Items.GOLD_INGOT, 9));
            assertEquals("No empty slot for it", menu.options().getFirst().note().getString());
            assertEquals("No empty Belly slot", menu.options().get(1).note().getString());
            assertFalse(menu.clickMenuButton(player, option.id()));
            assertFalse(menu.clickMenuButton(player, -1));
            assertFalse(menu.clickMenuButton(player, 99));
            assertEquals(9, menu.getSlot(ANVIL + 2).getItem().getCount());
            assertEquals(50, player.experienceLevel);
        });
    }

    @Test
    void turningIntoSomethingElse() throws Exception {
        assertEquals(List.of(), load(FORGES, ITEMS));
        game.run(level -> {
            put(level, Blocks.REDSTONE_BLOCK, 2, 0, 2);
            ItemStack sword = item(Items.IRON_SWORD, 1);
            sword.set(DataComponents.CUSTOM_NAME, Component.literal("Bob"));
            sword.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS), 3);
            ItemwrightApi.setSlots(sword, "belly", 1);
            ForgeMenu menu = open(level, sword, item(Items.LAVA_BUCKET, 1));
            assertEquals(List.of("Put it in the slots: No empty slot for it", "Berry: Power 2 of 6", "Diamond Sword: Ready", "Rune slot: Needs more items"), notes(menu));
            assertTrue(menu.clickMenuButton(player, menu.options().get(2).id()));
            ItemStack result = menu.getSlot(ANVIL).getItem();
            assertEquals("better", ItemwrightApi.idOf(result));
            assertEquals("Bob", result.getHoverName().getString());
            assertEquals(1, result.getEnchantments().size());
            assertEquals(Map.of("belly", 1, "rune", 1), ItemwrightApi.slots(result));
            assertEquals(1, player.getInventory().countItem(Items.BUCKET), "the bucket comes back");
        });
        Set<Integer> seen = new HashSet<>();
        game.run(level -> { // every time at least one more slot, until it has the most
            for (int i = 0; i < 60; i++) {
                ItemStack sword = item(Items.IRON_SWORD, 1);
                ItemwrightApi.setSlots(sword, "rune", 1);
                ForgeMenu menu = open(level, sword, item(Items.FLINT, 9));
                assertTrue(menu.clickMenuButton(player, menu.options().get(3).id()));
                seen.add(ItemwrightApi.slots(menu.getSlot(ANVIL).getItem()).get("rune"));
                menu.clickMenuButton(player, menu.options().get(3).id());
                assertFalse(menu.clickMenuButton(player, menu.options().get(3).id()));
                assertEquals("It has these already", menu.options().get(3).note().getString());
            }
        });
        assertEquals(Set.of(2, 3), seen);
    }

    @Test
    void theWindow() throws Exception {
        assertEquals(List.of(), load(FORGES, ITEMS));
        game.run(level -> {
            put(level, Blocks.REDSTONE_BLOCK, 2, 0, 2);
            player.getInventory().setItem(0, item(Items.IRON_SWORD, 1));
            player.getInventory().setItem(1, item(Items.GOLD_INGOT, 64));
            ForgeMenu menu = open(level);
            menu.quickMoveStack(player, 14 + 27);
            menu.quickMoveStack(player, 14 + 28);
            assertTrue(menu.getSlot(ANVIL).getItem().is(Items.IRON_SWORD));
            assertEquals(64, menu.getSlot(ANVIL + 1).getItem().getCount());
            assertTrue(player.getInventory().isEmpty());
            menu.broadcastChanges();
            assertTrue(menu.stillValid(player));
            menu.removed(player); // everything stays inside
            assertTrue(player.getInventory().isEmpty());

            RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess(), ConnectionType.NEOFORGE);
            ForgeOptionsPayload.CODEC.encode(buffer, new ForgeOptionsPayload(3, Component.literal("a"), menu.options()));
            assertEquals(menu.options().size(), ForgeOptionsPayload.CODEC.decode(buffer).options().size());
            ItemListPayload.CODEC.encode(buffer, ItemListPayload.current());
            assertEquals(Forges.kinds(), ItemListPayload.CODEC.decode(buffer).forges());

            level.setBlock(FORGE, Blocks.AIR.defaultBlockState(), 2);
            assertEquals(65, level.getEntitiesOfClass(ItemEntity.class, new AABB(FORGE).inflate(2)).stream().mapToInt(each -> each.getItem().getCount()).sum(), "it falls out");
            assertFalse(menu.stillValid(player));
            CraftingInput table = CraftingInput.of(2, 1, List.of(item(Items.ANVIL, 1), item(Items.BLAST_FURNACE, 1)));
            assertTrue(level.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, table, level).orElseThrow().value()
                    .assemble(table, level.registryAccess()).is(Forges.ITEM.get()));
            assertEquals(1, Block.getDrops(Forges.BLOCK.get().defaultBlockState(), level, FORGE, null, player, item(Items.IRON_PICKAXE, 1)).size());
        });
    }

    @Test
    void explainsMistakes() throws Exception {
        String makes = " anvil: [ { item: stick, gives: diamond } ] }";
        assertTrue(load("a: { around: { redstone_blok: 1 }," + makes, "").toString().contains("Did you mean 'redstone_block'"));
        assertEquals(List.of(), load("a: {" + makes, ""), "without blocks every forge can do it");
        assertTrue(load("a: { crafts: [ { gives: stick } ] }", "").toString().contains("say what goes in the grid"));
        assertTrue(load("a: { crafts: [ { gives: stick, grid: [ [ none ] ] } ] }", "").toString().contains("nothing in this grid"));
        assertTrue(load("a: { crafts: [ { gives: stick, grid: [ [ dirt, dirt, dirt, dirt ] ] } ] }", "").toString().contains("at most 3 things"));
        assertTrue(load("a: { crafts: [ { items: { dirt: 1 } } ] }", "").toString().contains("'gives' is missing"));
        assertTrue(load("a: { crafts: [ { gives: stick, items: { dit: 1 } } ] }", "").toString().contains("Did you mean 'dirt'"));
        assertTrue(load("a: { around: stone, particle: dust," + makes, "").toString().contains("more options"));
        assertTrue(load("a: { around: stone, anvil: [ { item: stick } ] }", "").toString().contains("does nothing"));
        assertTrue(load("a: { around: stone, anvil: [ { gives: stick } ] }", "").toString().contains("'item' is missing"));
        assertTrue(load("a: { around: stone, anvil: [ { item: stick, gives: diamnd } ] }", "").toString().contains("Did you mean 'diamond'"));
        assertTrue(load("a: { around: stone, anvil: [ { item: stick, slots: { bely: 1 } } ] }", "").toString().contains("Did you mean 'belly'"));
        assertTrue(load("a: { around: stone, anvil: [ { item: stick, slots: { belly: 1 }, puts-in: belly } ] }", "").toString().contains("needs 'with'"));
        assertEquals(List.of(), load("a: { around: [ stone, lava ]," + makes, ""));
    }

    @Test
    void examplesAndReadmeHaveNoProblems() throws Exception {
        ItemwrightMod.prepareFolder(folder.resolve("examples"), folder.resolve("nothing"), false, false);
        assertEquals(List.of(), game.call(level -> ItemwrightApi.reload(game.server(), folder.resolve("examples"))));
        assertEquals(3, Forges.kinds().size());

        String readme = Files.readString(Path.of("../../README.md")).replace("\r", "");
        String section = readme.substring(readme.indexOf("## 5. The forge"), readme.indexOf("## 6."));
        List<String> texts = Stream.of(section.split("```yaml\n")).skip(1).map(block -> block.substring(0, block.indexOf("```"))).toList();
        write("slots", texts.get(1));
        write("attunements", texts.get(2));
        write("forges", texts.get(0) + texts.get(4));
        assertEquals(List.of(), game.load(texts.get(3)));
    }
}
