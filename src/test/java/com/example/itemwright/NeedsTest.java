package com.example.itemwright;

import com.example.itemwright.api.ItemwrightApi;
import com.example.itemwright.config.Placeholders;
import com.example.itemwright.forge.ForgeBlockEntity;
import com.example.itemwright.forge.ForgeMenu;
import com.example.itemwright.forge.Forges;
import com.example.itemwright.link.RolesLink;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.testframework.junit.EphemeralTestServerProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Items and recipes for some classes and jobs only. A pretend Spellwright says what the player is. */
@ExtendWith(EphemeralTestServerProvider.class)
class NeedsTest {
    private static final BlockPos FORGE = new BlockPos(8, 100, 8);
    private static final String ITEMS = """
            staff:
              item: iron_sword
              needs: { class: [ mage, priest ], magic-level: 5 }
              stats: { damage: 12, health: 10 }
              skills: [ { when: use, do: [ x ] } ]
            plain: { item: iron_sword }
            """;
    private static final String FORGES = """
            smithy:
              crafts: [ { items: { iron_ingot: 1 }, gives: plain, time: 1, needs: { job-level: { smith: 10 } } } ]
              anvil: [ { item: stick, gives: plain, needs: { job-level: { smith: 3 }, not: { class: mage } } } ]
            """;

    private static final class Pretend implements RolesLink.Source {
        String role = "";
        int smith = 1, magic = 1;
        boolean on = true;
        final List<String> work = new ArrayList<>();

        @Override public boolean hasClasses() { return on; }
        @Override public boolean hasJobs() { return on; }
        @Override public boolean hasLevels() { return on; }
        @Override public boolean isClass(ServerPlayer player, String id) { return id.equals("any") ? !role.isEmpty() : role.equals(id); }
        @Override public int jobLevel(ServerPlayer player, String job) { return smith; }
        @Override public int magicLevel(ServerPlayer player) { return magic; }
        @Override public Map<String, String> classes() { return Map.of("mage", "Fire Mage", "priest", "Priest"); }
        @Override public Map<String, String> jobs() { return Map.of("smith", "Smith"); }
        @Override public void work(ServerPlayer player, String action, ItemStack made) { work.add(action + " " + ItemwrightApi.idOf(made)); }
    }

    @TempDir
    Path folder;
    private TestServer game;
    private ServerPlayer player;
    private final Pretend roles = new Pretend();
    private int used;

    @BeforeEach
    void setUp(MinecraftServer server) {
        game = new TestServer(server, folder);
        game.run(level -> {
            level.setChunkForced(0, 0, true);
            level.setBlock(FORGE, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), 2);
            level.setBlock(FORGE, Forges.BLOCK.get().defaultBlockState(), 2);
        });
        player = game.addPlayer(new Vec3(8.5, 101, 6.5));
        ItemwrightApi.addSkills("do", (item, number, file, where, skill, problem) -> (user, other) -> {
            used++;
            return 0L;
        }, user -> false);
        RolesLink.source = roles;
    }

    @AfterEach
    void cleanUp() {
        RolesLink.source = null;
        game.cleanUp();
    }

    private List<String> load(String forges, String items) throws Exception {
        Files.createDirectories(folder.resolve("forges"));
        Files.writeString(folder.resolve("forges/test.yml"), forges);
        return game.load(items);
    }

    /** What the game does when something is put in your hand, and then the end of that tick. */
    private void hold(ItemStack stack) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        stack.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> player.getAttribute(attribute).addOrUpdateTransientModifier(modifier));
        tick();
    }

    private void tick() { NeoForge.EVENT_BUS.post(new PlayerTickEvent.Post(player)); }

    private double damage() { return player.getAttributeValue(Attributes.ATTACK_DAMAGE); }

    @Test
    void onlyTheRightClassCanUseIt() throws Exception {
        assertEquals(List.of(), load(FORGES, ITEMS));
        game.run(level -> {
            ItemStack staff = ItemwrightApi.create("staff");
            assertEquals("%player:needs:staff%", staff.get(DataComponents.LORE).lines().getLast().getString());
            assertEquals("\u00a77Needs \u00a7cFire Mage or Priest\u00a77, \u00a7cMagic level 5", Placeholders.valueOf("%player:needs:staff%", player));
            hold(staff);
            assertEquals(1, damage(), 0.01);
            assertEquals(20, player.getMaxHealth(), 0.01);
            CommonHooks.onItemRightClick(player, InteractionHand.MAIN_HAND);
            assertEquals(0, used);

            roles.role = "priest";
            tick();
            assertEquals(1, damage(), 0.01, "the magic level is still too low");
            roles.magic = 5;
            assertEquals("\u00a77Needs \u00a7aFire Mage or Priest\u00a77, \u00a7aMagic level 5", Placeholders.valueOf("%player:needs:staff%", player));
            tick();
            assertEquals(12, damage(), 0.01, "it works without taking it in your hand again");
            assertEquals(30, player.getMaxHealth(), 0.01);
            CommonHooks.onItemRightClick(player, InteractionHand.MAIN_HAND);
            assertEquals(1, used);

            roles.role = "";
            tick();
            assertEquals(1, damage(), 0.01);
            hold(ItemwrightApi.create("plain"));
            assertEquals(6, damage(), 0.01, "other items aren't touched");
            player.setGameMode(GameType.CREATIVE);
            hold(staff);
            assertEquals(12, damage(), 0.01);
            player.setGameMode(GameType.SURVIVAL);
            roles.on = false;
            tick();
            assertEquals(12, damage(), 0.01, "classes are switched off in Spellwright");
        });
    }

    private static void wait(ServerLevel level, int ticks) {
        for (int i = 0; i < ticks; i++) ForgeBlockEntity.tick(level, FORGE, level.getBlockState(FORGE), (ForgeBlockEntity) level.getBlockEntity(FORGE));
    }

    private static List<String> notes(ForgeMenu menu) { return menu.options().stream().map(option -> option.name().getString() + ": " + option.note().getString()).toList(); }

    @Test
    void onlyASmithCanForgeIt() throws Exception {
        assertEquals(List.of(), load(FORGES, ITEMS));
        game.run(level -> {
            ForgeBlockEntity forge = (ForgeBlockEntity) level.getBlockEntity(FORGE);
            ForgeMenu menu = new ForgeMenu(7, player.getInventory(), forge);
            assertEquals(List.of("Iron Sword: Needs Smith level 10", "Iron Sword: Needs Smith level 3"), notes(menu));
            menu.setCarried(new ItemStack(Items.IRON_INGOT, 3));
            menu.clicked(0, 0, ClickType.PICKUP, player);
            assertEquals(3, menu.getSlot(0).getItem().getCount());
            wait(level, 30);
            assertTrue(menu.getSlot(9).getItem().isEmpty());
            assertEquals(List.of("Iron Sword: Needs Smith level 10"), notes(menu));

            roles.smith = 10;
            wait(level, 1); // it notices twice a second, or right away when something changes
            menu.getSlot(0).setChanged();
            wait(level, 10);
            // The smith can leave while it's working, also when the world is loaded again.
            level.removePlayerImmediately(player, net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_WITH_PLAYER);
            forge.loadWithComponents(forge.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
            wait(level, 15);
            assertEquals("plain", ItemwrightApi.idOf(menu.getSlot(9).getItem()));
            assertEquals(List.of(), roles.work, "nobody there to learn from it");
            level.addNewPlayer(player);
        });
        ServerPlayer other = game.addPlayer(new Vec3(8.5, 101, 6.5));
        game.run(level -> {
            ForgeBlockEntity forge = (ForgeBlockEntity) level.getBlockEntity(FORGE);
            ForgeMenu menu = new ForgeMenu(7, other.getInventory(), forge);
            menu.getSlot(9).set(ItemStack.EMPTY);
            menu.clicked(0, 1, ClickType.PICKUP, other);
            wait(level, 20);
            assertEquals(List.of("craft plain"), roles.work);

            menu.getSlot(0).set(ItemStack.EMPTY);
            menu.getSlot(9).set(new ItemStack(Items.STICK));
            roles.role = "mage";
            assertEquals(List.of("Iron Sword: Needs not Fire Mage"), notes(menu));
            int id = menu.options().getFirst().id();
            assertFalse(menu.clickMenuButton(other, id));
            roles.role = "";
            assertTrue(menu.clickMenuButton(other, id));
            assertEquals(List.of("craft plain", "anvil plain"), roles.work);
        });
    }

    @Test
    void mistakesAreReported() throws Exception {
        String problems = load("f: { crafts: [ { items: { dirt: 1 }, gives: stick, needs: { job-level: { smth: 2 } } } ] }",
                "a: { item: stick, needs: { class: [ mag, any ], level: 3 } }\nb: { item: stick, needs: mage }").toString();
        assertTrue(problems.contains("no class called 'mag'. Did you mean 'mage'?"), problems);
        assertTrue(problems.contains("no job called 'smth'. Did you mean 'smith'?"), problems);
        assertTrue(problems.contains("'level'"), problems);
        assertTrue(problems.contains("this is written like { class: fire_mage }"), problems);

        RolesLink.source = null;
        problems = load(FORGES, ITEMS).toString();
        assertTrue(problems.contains("'class' needs Spellwright 0.1.0-beta.10 or newer"), problems);
        game.run(level -> {
            ItemStack staff = ItemwrightApi.create("staff");
            assertNull(staff.get(DataComponents.LORE) == null || staff.get(DataComponents.LORE).lines().isEmpty() ? null : staff.get(DataComponents.LORE));
            hold(staff);
            assertEquals(12, damage(), 0.01, "without Spellwright nobody is locked out");
        });
    }

    @Test
    void theExampleInTheReadmeWorks() throws Exception {
        RolesLink.source = null; // it has the names of the real Spellwright
        String readme = Files.readString(Path.of("../../README.md")).replace("\r", "");
        String example = readme.substring(readme.indexOf("ember_staff:"), readme.indexOf("```", readme.indexOf("ember_staff:")));
        for (String problem : game.load(example)) assertTrue(problem.contains("Spellwright"), problem);
        game.run(level -> assertEquals("Ember Staff", ItemwrightApi.create("ember_staff").getHoverName().getString()));
    }
}
