package com.example.itemwright;

import com.example.itemwright.api.ItemwrightApi;
import com.example.itemwright.item.Items;
import com.example.itemwright.network.ItemListPayload;
import com.example.itemwright.slots.Slots;
import com.example.itemwright.slots.Slotting;
import io.netty.buffer.Unpooled;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.network.connection.ConnectionType;
import net.neoforged.testframework.junit.EphemeralTestServerProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(EphemeralTestServerProvider.class)
class SlotTest {
    private static final Vec3 SPOT = new Vec3(8.5, -60, 8.5);
    // Nothing here is called rune or fire, because the mod shouldn't care.
    private static final String SLOTS = """
            socket:
              name: "&bA socket"
            hole:
              fits:
                emerald: { luck: 1 }
                "#minecraft:coals": { luck: 3 }
              items: { "#minecraft:swords": 1, diamond_sword: 3, armor: 2 }
            """;
    private static final String ATTUNEMENTS = """
            blood:
              name: "&cBlood"
              bonuses:
                - { at: 1, gear: weapon, each: true, stats: { damage: 2, speed: 10% } }
                - { at: 1, gear: armor, stats: { health: 4 } }
                - { at: 2-3, gear: [sword, wand], text: Small, skills: [ { when: attack, do: [ x ] } ] }
                - { at: 4, gear: [sword, wand], text: Big, skills: [ { when: attack, do: [ x ] }, { when: use, do: [ x ] } ] }
                - { at: 2, gear: helmet, text: Thorns, skills: [ { when: hurt, do: [ x ] } ] }
                - { at: 1, needs: { luck: 3 }, text: Both, skills: [ { when: kill, do: [ x ] } ] }
            luck:
              bonuses: [ { stats: { luck: 1 }, each: true } ]
            """;
    private static final String ITEMS = """
            blade: { item: iron_sword, slots: { socket: 4, hole: 1 } }
            cap: { item: leather_helmet, slots: { socket: 2 } }
            stick_wand: { item: stick, gear: wand, slots: { socket: 1-3 } }
            drop: { item: redstone, fits: socket, gives: { blood: 1 } }
            flask: { item: potion, fits: [ socket, hole ], gives: { blood: 4 } }
            fake_emerald: { item: emerald }
            pliers: { item: shears, takes-out: { from: socket, used-up: false } }
            hammer: { item: flint, takes-out: { breaks: 100% } }
            """;

    @TempDir
    Path folder;
    private TestServer game;
    private final List<String> done = new ArrayList<>();

    @BeforeEach
    void setUp(MinecraftServer server) {
        game = new TestServer(server, folder);
        game.wake(SPOT);
        ItemwrightApi.addSkills("do", (item, number, file, where, skill, problem) -> (user, other) -> {
            done.add(item + "#" + number);
            return 0L;
        }, user -> false);
    }

    @AfterEach
    void cleanUp() { game.cleanUp(); }

    private List<String> load(String slots, String attunements, String items) throws Exception {
        for (String name : List.of("slots", "attunements")) Files.createDirectories(folder.resolve(name));
        Files.writeString(folder.resolve("slots/test.yml"), slots);
        Files.writeString(folder.resolve("attunements/test.yml"), attunements);
        return game.load(items);
    }

    private ServerPlayer start() throws Exception {
        assertEquals(List.of(), load(SLOTS, ATTUNEMENTS, ITEMS));
        return game.addPlayer(SPOT);
    }

    /** Right-clicks on the item in the first place of the hotbar while holding something with the mouse. */
    private static ItemStack click(ServerPlayer player, ItemStack held) {
        player.inventoryMenu.setCarried(held);
        player.inventoryMenu.clicked(36, 1, ClickType.PICKUP, player);
        return player.inventoryMenu.getCarried();
    }

    private static ItemStack held(ServerPlayer player, ItemStack stack) {
        Slotting.refresh(stack, RandomSource.create());
        player.getInventory().selected = 0;
        player.getInventory().setItem(0, stack);
        return stack;
    }

    private static List<String> lines(ItemStack stack) { return stack.get(ModComponents.SLOTS.get()).lines().stream().map(line -> line.getString()).toList(); }

    private static double stat(ItemStack stack, String name) {
        double[] sum = {0};
        stack.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> { if (attribute.getRegisteredName().endsWith(name)) sum[0] += modifier.amount(); });
        return sum[0];
    }

    @Test
    void thingsAddUpInSlots() throws Exception {
        ServerPlayer player = start();
        game.run(level -> {
            ItemStack blade = held(player, ItemwrightApi.create("blade"));
            assertEquals(Map.of("socket", 4, "hole", 1), ItemwrightApi.slots(blade));
            assertEquals(List.of("◇ A socket", "◇ A socket", "◇ A socket", "◇ A socket", "◇ Hole slot"), lines(blade));
            double before = stat(blade, "attack_damage");
            ItemStack left = click(player, ItemwrightApi.create("drop").copyWithCount(5));
            assertEquals(4, left.getCount());
            assertEquals(Map.of("blood", 1), ItemwrightApi.attunements(blade));
            assertEquals(before + 2, stat(blade, "attack_damage"), 0.001);
            assertTrue(lines(blade).contains(" 2 Blood: Small"), lines(blade).toString());
            click(player, left);
            assertEquals(before + 4, stat(blade, "attack_damage"), 0.001);
            assertEquals(0.2, stat(blade, "movement_speed"), 0.001);
            assertTrue(lines(blade).contains(" Small"));
            CommonHooks.onItemRightClick(player, InteractionHand.MAIN_HAND);
            assertEquals(List.of(), done);

            click(player, left);
            click(player, left);
            assertEquals(1, left.getCount());
            assertFalse(lines(blade).contains(" Small"), "Big took its place");
            CommonHooks.onItemRightClick(player, InteractionHand.MAIN_HAND);
            assertEquals(List.of("attunements/blood#3"), done);
            // Full: it stays where it is, and the two don't trade places.
            assertEquals(1, click(player, left).getCount());
            assertSame(blade, player.getInventory().getItem(0));
            // An emerald only fits in the other kind.
            assertEquals(1, click(player, new ItemStack(net.minecraft.world.item.Items.EMERALD, 2)).getCount());
            assertEquals(Map.of("blood", 4, "luck", 1), ItemwrightApi.attunements(blade));
        });
    }

    @Test
    void oneStrongOneIsEnoughAndGearDecides() throws Exception {
        ServerPlayer player = start();
        Mob zombie = game.call(level -> {
            Mob mob = EntityType.ZOMBIE.create(level);
            mob.moveTo(SPOT);
            mob.setNoAi(true);
            level.addFreshEntity(mob);
            return mob;
        });
        game.run(level -> {
            ItemStack blade = held(player, ItemwrightApi.create("blade"));
            click(player, ItemwrightApi.create("flask"));
            ItemStack cap = held(player, ItemwrightApi.create("cap"));
            click(player, ItemwrightApi.create("flask"));
            zombie.setItemSlot(EquipmentSlot.HEAD, cap);
            held(player, blade);
            zombie.hurt(level.damageSources().playerAttack(player), 1);
            assertEquals(Set.of("attunements/blood#2", "attunements/blood#4"), Set.copyOf(done));
            done.clear();
            // A combination.
            click(player, new ItemStack(net.minecraft.world.item.Items.COAL));
            assertEquals(3, ItemwrightApi.attunements(blade).get("luck"));
            zombie.invulnerableTime = 0;
            zombie.hurt(level.damageSources().playerAttack(player), 1000);
            assertEquals(List.of("attunements/blood#2", "attunements/blood#5"), done);
        });
        game.ticks(3);
        game.run(level -> assertEquals(24, zombie.getMaxHealth(), 0.01));
        game.run(level -> { // your own word for gear
            ItemStack wand = held(player, ItemwrightApi.create("stick_wand"));
            assertEquals(1, wand.getMaxStackSize());
            click(player, ItemwrightApi.create("flask"));
            assertTrue(lines(wand).contains(" Big"));
            assertEquals(0, stat(wand, "attack_damage"), "it isn't a weapon");
        });
    }

    @Test
    void takingOut() throws Exception {
        ServerPlayer player = start();
        game.run(level -> {
            ItemStack blade = held(player, ItemwrightApi.create("blade"));
            click(player, ItemwrightApi.create("drop"));
            click(player, new ItemStack(net.minecraft.world.item.Items.EMERALD));
            assertEquals(1, click(player, ItemwrightApi.create("pliers")).getCount());
            assertEquals(Map.of("luck", 1), ItemwrightApi.attunements(blade));
            assertEquals(1, player.getInventory().items.stream().filter(stack -> "drop".equals(ItemwrightApi.idOf(stack))).count());
            assertEquals(0, stat(blade, "movement_speed"));
            assertTrue(click(player, ItemwrightApi.create("hammer")).isEmpty(), "used up");
            assertEquals(Map.of(), ItemwrightApi.attunements(blade));
            assertEquals(0, player.getInventory().countItem(net.minecraft.world.item.Items.EMERALD), "it broke");
        });
    }

    @Test
    void normalItemsGetSlotsToo() throws Exception {
        ServerPlayer player = start();
        game.run(level -> {
            assertEquals(Map.of("hole", 1), ItemwrightApi.slots(held(player, new ItemStack(net.minecraft.world.item.Items.IRON_SWORD))));
            assertEquals(Map.of("hole", 3), ItemwrightApi.slots(held(player, new ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD))));
            assertEquals(Map.of("hole", 2), ItemwrightApi.slots(held(player, new ItemStack(net.minecraft.world.item.Items.IRON_BOOTS))));
            assertEquals(Map.of(), ItemwrightApi.slots(held(player, new ItemStack(net.minecraft.world.item.Items.IRON_PICKAXE))));
            assertEquals(Map.of(), ItemwrightApi.slots(held(player, new ItemStack(net.minecraft.world.item.Items.DIRT))));
            ItemStack sword = held(player, new ItemStack(net.minecraft.world.item.Items.IRON_SWORD));
            click(player, ItemwrightApi.create("fake_emerald"));
            assertEquals(Map.of(), ItemwrightApi.attunements(sword), "something made from an emerald isn't one");
        });
        game.run(level -> { // for forging
            ItemStack pickaxe = new ItemStack(net.minecraft.world.item.Items.IRON_PICKAXE);
            assertTrue(ItemwrightApi.setSlots(pickaxe, "socket", 5));
            assertEquals(Map.of("socket", 5), ItemwrightApi.slots(pickaxe));
            assertFalse(ItemwrightApi.setSlots(pickaxe, "socket", 13));
            assertFalse(ItemwrightApi.setSlots(pickaxe, "nothing", 1));
            assertFalse(ItemwrightApi.setSlots(new ItemStack(net.minecraft.world.item.Items.DIRT), "socket", 1));
            held(player, pickaxe);
            click(player, ItemwrightApi.create("drop"));
            assertTrue(ItemwrightApi.setSlots(pickaxe, "socket", 0));
            assertEquals(Map.of("socket", 1), ItemwrightApi.slots(pickaxe), "a filled one stays");
        });
    }

    @Test
    void slotsAreRolledOnceAndKept() throws Exception {
        ServerPlayer player = start();
        Set<Integer> seen = new HashSet<>();
        game.run(level -> {
            assertFalse(ItemwrightApi.create("stick_wand").has(ModComponents.SLOTS.get()));
            for (int i = 0; i < 100; i++) seen.add(ItemwrightApi.slots(held(player, ItemwrightApi.create("stick_wand"))).get("socket"));
            held(player, ItemwrightApi.create("blade"));
            click(player, ItemwrightApi.create("flask"));
        });
        assertEquals(Set.of(1, 2, 3), seen);
        // Fewer slots and other bonuses in the files: what's in it stays, and it does what the new file says.
        assertEquals(List.of(), load(SLOTS, ATTUNEMENTS.replace("damage: 2", "damage: 5"), ITEMS.replace("{ socket: 4, hole: 1 }", "{ socket: 1 }, name: New")));
        game.run(level -> {
            for (int i = 0; i < 20; i++) { // pretend players don't tick by themselves
                player.tickCount++;
                net.neoforged.neoforge.event.EventHooks.fireEntityTickPost(player);
            }
            ItemStack blade = player.getInventory().getItem(0);
            assertEquals("New", blade.getHoverName().getString());
            assertEquals(Map.of("socket", 4, "hole", 1), ItemwrightApi.slots(blade));
            assertEquals(Map.of("blood", 4), ItemwrightApi.attunements(blade));
            assertEquals(5 + 20, stat(blade, "attack_damage"), 0.01);
            // Saving, and sending it to a player.
            assertTrue(ItemStack.matches(blade, ItemStack.parse(level.registryAccess(), blade.save(level.registryAccess())).orElseThrow()));
            RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess(), ConnectionType.NEOFORGE);
            ItemStack.STREAM_CODEC.encode(buffer, blade);
            assertTrue(ItemStack.matches(blade, ItemStack.STREAM_CODEC.decode(buffer)));
            ItemListPayload.CODEC.encode(buffer, ItemListPayload.current());
            assertEquals(Slotting.rules(), ItemListPayload.CODEC.decode(buffer).slots());
        });
    }

    @Test
    void explainsMistakes() throws Exception {
        assertTrue(load(SLOTS, ATTUNEMENTS, "a: { item: stick, slots: { sockt: 1 } }").toString().contains("Did you mean 'socket'"));
        assertTrue(load(SLOTS, ATTUNEMENTS, "a: { item: stick, fits: socket, gives: { blod: 1 } }").toString().contains("Did you mean 'blood'"));
        assertTrue(load(SLOTS, ATTUNEMENTS, "a: { item: stick, gives: { blood: 1 } }").toString().contains("needs 'fits'"));
        assertTrue(load(SLOTS, ATTUNEMENTS, "a: { item: stick, slots: { socket: 3-1 } }").toString().contains("low to high"));
        assertTrue(load(SLOTS, ATTUNEMENTS, "a: { item: stick, slots: { socket: 13 } }").toString().contains("between 0 and 12"));
        assertTrue(load(SLOTS, "blood: { bonuses: [ { gear: swrd, stats: { damage: 1 } } ] }", "").toString().contains("Did you mean 'sword'"));
        assertTrue(load(SLOTS, "blood: { bonuses: [ { at: 2 } ] }", "").toString().contains("does nothing"));
        assertTrue(load("hole: { fits: { emerld: { luck: 1 } } }", ATTUNEMENTS, "").toString().contains("Did you mean 'emerald'"));
        assertEquals(0, Items.all().size());
    }

    @Test
    void examplesAndReadmeHaveNoProblems() throws Exception {
        ItemwrightMod.prepareFolder(folder.resolve("examples"), folder.resolve("nothing"), false, false);
        assertEquals(List.of(), game.call(level -> ItemwrightApi.reload(game.server(), folder.resolve("examples"))));
        assertEquals(6, Slotting.attunements().size());
        // What an older version made is kept, and only the slots are added.
        Files.createDirectories(folder.resolve("older/items"));
        ItemwrightMod.prepareFolder(folder.resolve("older"), folder.resolve("nothing"), true, true);
        try (Stream<Path> files = Files.list(folder.resolve("older/items"))) {
            assertEquals(Set.of("examples-slots.yml", "examples-slots-magicspells.yml", "examples-forge.yml", "examples-runes.yml"), files.map(file -> file.getFileName().toString()).collect(Collectors.toSet()));
        }

        String readme = Files.readString(Path.of("../../README.md")).replace("\r", "");
        String[] blocks = readme.substring(readme.indexOf("## 4. Slots"), readme.indexOf("## 5.")).split("```yaml\n");
        List<String> texts = Stream.of(blocks).skip(1).map(block -> block.substring(0, block.indexOf("```"))).toList();
        List<String> problems = load(texts.get(0), texts.get(1), texts.get(2));
        assertEquals(1, problems.size(), problems.toString());
        assertTrue(problems.getFirst().contains("Spellwright mod"));
    }

    @Test
    void theForcePullRuneIsReadyToUse() throws Exception {
        ItemwrightMod.prepareFolder(folder.resolve("new"), folder.resolve("nothing"), false, false);
        assertEquals(List.of(), game.call(level -> ItemwrightApi.reload(game.server(), folder.resolve("new"))));
        ServerPlayer player = game.addPlayer(SPOT);
        for (double distance : new double[]{6, 12, 25}) {
            game.wake(SPOT.add(distance, 0, 0));
            Mob husk = game.call(level -> {
                Mob mob = EntityType.HUSK.create(level);
                mob.moveTo(SPOT.add(distance, 0, 0));
                mob.setSilent(true);
                mob.goalSelector.removeAllGoals(goal -> true);
                mob.targetSelector.removeAllGoals(goal -> true);
                level.addFreshEntity(mob);
                return mob;
            });
            game.ticks(5);
            game.run(level -> {
                ItemStack rod = held(player, new ItemStack(net.minecraft.world.item.Items.FISHING_ROD));
                assertEquals(Map.of("rod_rune", 1), ItemwrightApi.slots(rod));
                CommonHooks.onItemRightClick(player, InteractionHand.MAIN_HAND); // nothing on the hook
                assertTrue(click(player, ItemwrightApi.create("force_pull_rune")).isEmpty());
                assertEquals(Map.of("force_pull", 1), ItemwrightApi.attunements(rod));
                var hook = new net.minecraft.world.entity.projectile.FishingHook(player, level, 0, 0);
                level.addFreshEntity(hook);
                net.neoforged.fml.util.ObfuscationReflectionHelper.setPrivateValue(net.minecraft.world.entity.projectile.FishingHook.class, hook, husk, "hookedIn");
                assertSame(hook, player.fishing);
                assertNull(CommonHooks.onItemRightClick(player, InteractionHand.MAIN_HAND), "the rod still does its own thing");
                hook.discard();
            });
            game.ticks(45);
            double left = husk.position().distanceTo(player.position());
            assertTrue(left < 4, distance + " blocks away, now " + left);
            game.run(level -> husk.discard());
        }
        // Deleted files stay away.
        Files.delete(folder.resolve("new/items/examples-runes.yml"));
        ItemwrightMod.prepareFolder(folder.resolve("new"), folder.resolve("nothing"), false, false);
        assertFalse(Files.exists(folder.resolve("new/items/examples-runes.yml")));
    }
}
