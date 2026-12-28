package com.example.itemwright;

import com.example.itemwright.api.ItemwrightApi;
import com.example.itemwright.item.CustomItems;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.event.EventHooks;
import net.neoforged.testframework.junit.EphemeralTestServerProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(EphemeralTestServerProvider.class)
class ItemTest {
    static final Vec3 SPOT = new Vec3(8.5, -60, 8.5);

    @TempDir
    Path folder;
    private TestServer game;
    /** What the pretend skills did: "item#number user other". */
    private final List<String> done = new ArrayList<>();
    private long wait;

    @BeforeEach
    void setUp(MinecraftServer server) {
        game = new TestServer(server, folder);
        game.run(level -> level.setChunkForced(0, 0, true));
        // Takes the place of Mobwright.
        ItemwrightApi.addSkills("do", (item, number, file, where, skill, problem) -> {
            if (skill.toString().contains("broken")) {
                problem.accept(file + " (" + where + "): broken on purpose", true);
                return null;
            }
            return (user, other) -> {
                if (wait > 0) return wait;
                done.add(item + "#" + number + " " + user.getType().toShortString() + " " + (other == null ? "-" : other.getType().toShortString()));
                return 0L;
            };
        }, user -> false);
    }

    @AfterEach
    void cleanUp() { game.cleanUp(); }

    private void load(String yaml) throws Exception { assertEquals(List.of(), game.load(yaml)); }

    private void assertProblem(String yaml, String words) throws Exception {
        String problems = game.load(yaml).toString();
        assertTrue(problems.contains(words), () -> "'" + words + "' isn't in: " + problems);
    }

    private Mob zombie(EquipmentSlot slot, String item) {
        return game.call(level -> {
            Mob mob = EntityType.ZOMBIE.create(level);
            mob.moveTo(SPOT);
            mob.setNoAi(true);
            mob.setItemSlot(slot, ItemwrightApi.create(item));
            level.addFreshEntity(mob);
            return mob;
        });
    }

    private void hit(LivingEntity victim, ServerPlayer attacker, float amount) {
        game.run(level -> {
            victim.invulnerableTime = 0;
            victim.hurt(level.damageSources().playerAttack(attacker), amount);
        });
    }

    @Test
    void itemsGetWhatTheFileSays() throws Exception {
        load("""
                big_sword:
                  item: iron_sword
                  name: "&cBig Sword"
                  lore: [ one, "&btwo" ]
                  stats: { damage: 12, attack-speed: 1, health: 10, speed: 50% }
                  enchantments: { sharpness: 7 }
                  durability: 99
                  rarity: rare
                cap:
                  item: leather_helmet
                  color: "#ff0000"
                  stats: { armor: 5 }
                """);
        assertEquals(Set.of("big_sword", "cap"), ItemwrightApi.ids());
        assertTrue(ItemwrightApi.create("nothing").isEmpty());
        Mob knight = zombie(EquipmentSlot.MAINHAND, "big_sword");
        game.run(level -> knight.setItemSlot(EquipmentSlot.HEAD, ItemwrightApi.create("cap")));
        game.ticks(3);
        game.run(level -> {
            ItemStack sword = knight.getMainHandItem();
            assertEquals("big_sword", ItemwrightApi.idOf(sword));
            assertNull(ItemwrightApi.idOf(new ItemStack(Items.IRON_SWORD)));
            assertEquals("Big Sword", sword.getHoverName().getString());
            assertEquals(99, sword.getMaxDamage());
            assertEquals(2, sword.get(DataComponents.LORE).lines().size());
            assertEquals(7, sword.getEnchantmentLevel(level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.SHARPNESS)));
            // 3 of the zombie, and 11 on top, because the 12 on the item counts the 1 of a bare hand.
            assertEquals(14, knight.getAttributeValue(Attributes.ATTACK_DAMAGE), 0.01);
            assertEquals(30, knight.getMaxHealth(), 0.01);
            assertEquals(0.23 * 1.5, knight.getAttributeValue(Attributes.MOVEMENT_SPEED), 0.01);
            assertEquals(2 + 5, knight.getAttributeValue(Attributes.ARMOR), 0.01, "instead of the 1 of a leather cap");
        });
    }

    @Test
    void itemsChangeWithTheFile() throws Exception {
        load("blade:\n  item: iron_sword\n  name: Old\n  stats: { damage: 5 }\n");
        ServerPlayer player = game.addPlayer(SPOT);
        game.run(level -> {
            ItemStack blade = ItemwrightApi.create("blade");
            blade.setDamageValue(50);
            blade.set(DataComponents.CUSTOM_NAME, Component.literal("Bob's"));
            blade.enchant(level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.LOOTING), 2);
            player.getInventory().setItem(3, blade);
        });
        load("blade:\n  item: diamond_sword\n  name: New\n  stats: { damage: 9 }\n");
        refresh(player);
        game.run(level -> {
            ItemStack blade = player.getInventory().getItem(3);
            assertTrue(blade.is(Items.DIAMOND_SWORD));
            assertEquals("New", blade.get(DataComponents.ITEM_NAME).getString());
            assertEquals("Bob's", blade.getHoverName().getString());
            assertEquals(50, blade.getDamageValue());
            assertEquals(2, blade.getEnchantmentLevel(level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.LOOTING)));
            assertTrue(CustomItems.like(ItemwrightApi.create("blade")).test(blade));
            assertFalse(CustomItems.like(new ItemStack(Items.DIAMOND_SWORD)).test(blade), "nobody loses it as a normal sword");
        });
    }

    private void refresh(ServerPlayer player) {
        for (int i = 0; i < 21; i++) {
            game.run(level -> { // pretend players don't tick by themselves
                player.tickCount++;
                EventHooks.fireEntityTickPost(player);
            });
        }
    }

    /** What a sword from Mobwright beta 5 looks like in a saved world. */
    @Test
    void itemsFromOldMobwrightWorldsStillWork() throws Exception {
        load("blade:\n  item: iron_sword\n  name: New\n  skills: [ { when: attack, do: [ x ] } ]\n");
        ServerPlayer player = game.addPlayer(SPOT);
        game.run(level -> {
            CompoundTag tag = new CompoundTag(), components = new CompoundTag(), mark = new CompoundTag();
            mark.putString("id", "blade");
            mark.putInt("version", 1234);
            components.put("mobwright:item", mark);
            components.putInt("minecraft:damage", 7);
            tag.putString("id", "minecraft:iron_sword");
            tag.putInt("count", 1);
            tag.put("components", components);
            ItemStack old = ItemStack.parseOptional(level.registryAccess(), tag);
            assertEquals("blade", ItemwrightApi.idOf(old));
            player.getInventory().setItem(0, old);
            assertTrue(old.save(level.registryAccess()).toString().contains("itemwright:item"), "it's saved with its new name");
        });
        refresh(player);
        game.run(level -> {
            assertEquals("New", player.getInventory().getItem(0).getHoverName().getString());
            assertEquals(7, player.getInventory().getItem(0).getDamageValue());
        });
    }

    @Test
    void skillsGoOffAtTheRightMoment() throws Exception {
        load("""
                wand:
                  item: stick
                  skills:
                    - { when: use, do: [ x ] }
                    - { when: attack, do: [ x ] }
                    - { when: kill, do: [ x ] }
                boots:
                  item: iron_boots
                  skills: [ { when: hurt, do: [ x ] } ]
                """);
        Mob wearing = zombie(EquipmentSlot.FEET, "boots");
        Mob holding = zombie(EquipmentSlot.MAINHAND, "boots");
        ServerPlayer player = game.addPlayer(SPOT);
        game.run(level -> player.setItemInHand(InteractionHand.MAIN_HAND, ItemwrightApi.create("wand")));
        game.run(level -> CommonHooks.onItemRightClick(player, InteractionHand.MAIN_HAND));
        assertEquals(List.of("wand#1 player -"), done);
        wait = 20;
        game.run(level -> CommonHooks.onItemRightClick(player, InteractionHand.MAIN_HAND));
        assertEquals(1, done.size(), "it has to cool down");
        wait = 0;

        done.clear();
        hit(wearing, player, 1);
        assertEquals(Set.of("wand#2 player zombie", "boots#1 zombie player"), Set.copyOf(done));
        done.clear();
        hit(holding, player, 1000);
        assertEquals(Set.of("wand#2 player zombie", "wand#3 player zombie"), Set.copyOf(done), "boots do nothing in a hand");
    }

    @Test
    void aBrokenSkillDoesNotTakeTheItemAway() throws Exception {
        List<String> problems = game.load("a:\n  item: stick\n  skills:\n    - { when: attack, do: broken }\n    - { when: use, do: fine }\n");
        assertEquals(List.of("items/test.yml (a > skills #1): broken on purpose"), problems);
        assertEquals(1, com.example.itemwright.item.Items.all().get("a").skills().size());
        // But a mistake in the item itself keeps the version from before.
        assertEquals(1, game.load("a:\n  item: stik\n").size());
        assertEquals(1, com.example.itemwright.item.Items.all().get("a").skills().size());
    }

    /** Mods start at the same time. This went wrong in beta 1: sometimes items couldn't cast spells. */
    @Test
    void modsCanAddSkillsAtTheSameMoment() throws Exception {
        var kinds = com.example.itemwright.item.SkillReaders.class.getDeclaredField("KINDS");
        kinds.setAccessible(true);
        java.util.Map<?, ?> map = (java.util.Map<?, ?>) kinds.get(null);
        int before = map.size();
        java.util.stream.IntStream.range(0, 20000).parallel().forEach(i ->
                ItemwrightApi.addSkills("test" + i, (item, number, file, where, skill, problem) -> null, user -> false));
        try {
            assertEquals(before + 20000, map.size());
        } finally {
            map.keySet().removeIf(key -> key.toString().startsWith("test"));
        }
    }

    @Test
    void explainsMistakes() throws Exception {
        assertProblem("a:\n  item: iron_swort\n", "Did you mean 'iron_sword'");
        assertProblem("a:\n  item: stick\n  enchantments: { sharpnes: 1 }\n", "Did you mean 'sharpness'");
        assertProblem("a:\n  item: stick\n  stats: { damge: 1 }\n", "Did you mean 'damage'");
        assertProblem("a:\n  item: stick\n  nam: x\n", "Did you mean 'name'");
        assertProblem("a:\n  item: stick\n  skills: [ { when: death, do: [ x ] } ]\n", "use, hook, consume");
        assertProblem("a:\n  item: stick\n  skills: [ { when: use } ]\n", "Add 'spell:'");
        assertProblem("a:\n  item: stick\n  skills: [ { when: use, do: x, spell: y } ]\n", "only one of 'spell', 'do' and 'pull'");
        assertProblem("a:\n  item: stick\n  skills: [ { when: timer, do: x } ]\n", "'every' is missing");
        assertProblem("a:\n  item: stick\n  skills: [ { when: consume, do: [ x ] } ]\n", "can't eat");
        assertProblem("bread:\n  item: stick\n", "already a normal item");
    }

    @Test
    void examplesAndReadmeHaveNoProblems() throws Exception {
        try (InputStream in = ItemTest.class.getResourceAsStream("/examples/items/examples.yml")) { load(new String(in.readAllBytes(), "UTF-8")); }
        assertTrue(ItemwrightApi.ids().contains("guard_sword"));
        // Tests run in build/minecraft-junit.
        String readme = Files.readString(Path.of("../../README.md")).replace("\r", "");
        int start = readme.indexOf("```yaml\n") + "```yaml\n".length();
        load(readme.substring(start, readme.indexOf("```", start)));
        assertEquals(1, ItemwrightApi.ids().size());
    }

    @Test
    void filesOfOldMobwrightAreCopied() throws Exception {
        Path old = folder.resolve("mobwright/items");
        Files.createDirectories(old.resolve("more"));
        Files.writeString(old.resolve("mine.yml"), "a");
        Files.writeString(old.resolve("more/others.yml"), "b");
        ItemwrightMod.prepareFolder(folder.resolve("new"), old, true, true);
        assertEquals("a", Files.readString(folder.resolve("new/items/mine.yml")));
        assertEquals("b", Files.readString(folder.resolve("new/items/more/others.yml")));
        assertFalse(Files.exists(folder.resolve("new/items/examples.yml")));
        assertTrue(Files.exists(old.resolve("mine.yml")), "the old ones stay");

        ItemwrightMod.prepareFolder(folder.resolve("empty"), folder.resolve("nothing"), true, false);
        assertTrue(Files.exists(folder.resolve("empty/items/examples.yml")));
        assertTrue(Files.exists(folder.resolve("empty/items/examples-magicspells.yml")));
        assertFalse(Files.exists(folder.resolve("empty/items/examples-mobwright.yml")));
    }
}
