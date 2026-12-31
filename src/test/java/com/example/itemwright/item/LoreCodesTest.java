package com.example.itemwright.item;

import com.example.itemwright.TestServer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.testframework.junit.EphemeralTestServerProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Codes like %player:health% in the lore of an item. */
@ExtendWith(EphemeralTestServerProvider.class)
class LoreCodesTest {
    @Test
    void playersGetTheirOwnValues(MinecraftServer server, @TempDir Path folder) throws Exception {
        TestServer game = new TestServer(server, folder);
        assertEquals(List.of(), game.load("""
                charm:
                  item: stick
                  lore: [ "&7Life: &c%player:health:0%/%player:max-health%", "For %player:name%, 100% real" ]
                """));
        FakePlayer player = game.addPlayer(new Vec3(8.5, -60, 8.5));
        game.run(level -> {
            player.setHealth(12.3f);
            assertEquals(Set.of("%player:health:0%", "%player:max-health%", "%player:name%"), LoreCodes.codes());
            assertEquals(Map.of("%player:health:0%", "12", "%player:max-health%", "20", "%player:name%", "Tester"), LoreCodes.valuesFor(player));
        });
        List<String> problems = game.load("""
                charm:
                  item: stick
                  name: "%player:name%"
                  lore: [ "%player:helth%", "%player:mana%", "%target:name%" ]
                """);
        assertEquals(4, problems.size(), problems.toString());
        assertTrue(problems.toString().contains("only work in the lore"), problems.toString());
        assertTrue(problems.toString().contains("Did you mean 'health'?"), problems.toString());
        assertTrue(problems.toString().contains("needs the Spellwright mod"), problems.toString());
        assertTrue(problems.toString().contains("an item has no target"), problems.toString());
        game.run(level -> assertEquals("0", LoreCodes.valuesFor(player).get("%player:mana%"), "no Spellwright here"));
        game.cleanUp();
    }
}
