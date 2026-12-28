package com.example.itemwright.forge;

import com.example.itemwright.config.ConfigNode;
import com.example.itemwright.config.GameLookup;
import com.example.itemwright.config.TextColors;
import com.example.itemwright.slots.SlotRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a forge becomes with the right blocks around it. Players' games know these too, for the particles.
 *
 * Blocks are written as an id ({@code redstone_block}) or a tag ({@code "#minecraft:logs"}).
 *
 * @param needs  how many of which blocks have to be there before it works at all
 * @param around how much power every block gives
 */
public record ForgeKind(String id, Component name, Map<String, Integer> needs, Map<String, Integer> around, ParticleOptions particle) {
    /** How far away blocks count. Up and down, it goes from the floor under the forge to one block above it. */
    static final int REACH = 2;

    private static final StreamCodec<RegistryFriendlyByteBuf, Map<String, Integer>> BLOCKS =
            ByteBufCodecs.map(LinkedHashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT);
    public static final StreamCodec<RegistryFriendlyByteBuf, ForgeKind> CODEC = StreamCodec.composite(ByteBufCodecs.STRING_UTF8, ForgeKind::id,
            ComponentSerialization.STREAM_CODEC, ForgeKind::name, BLOCKS, ForgeKind::needs, BLOCKS, ForgeKind::around,
            ParticleTypes.STREAM_CODEC, ForgeKind::particle, ForgeKind::new);

    static ForgeKind parse(String id, ConfigNode node, GameLookup lookup, List<Runnable> checks) {
        String name = node.text("name", SlotRules.title(id));
        Map<String, Integer> needs = blocks(node, "needs", checks), around = blocks(node, "around", checks);
        ParticleOptions particle = ParticleTypes.ENCHANT;
        Holder<ParticleType<?>> found = lookup.find(node.get("particle"), BuiltInRegistries.PARTICLE_TYPE, "particle");
        if (found != null && found.value() instanceof SimpleParticleType simple) particle = simple;
        else if (found != null) node.get("particle").error("this particle needs more options, so it can't be used here");
        return new ForgeKind(id, TextColors.parse(name), needs, around, particle);
    }

    /** Reads {@code { stone: 8, lava: 1 }}, or just {@code stone} for one. */
    private static Map<String, Integer> blocks(ConfigNode node, String option, List<Runnable> checks) {
        Map<String, Integer> blocks = new LinkedHashMap<>();
        ConfigNode written = node.get(option);
        if (written == null) return blocks;
        if (written.isMap()) {
            for (String key : written.keys()) {
                blocks.put(key, written.integer(key, 1, 1, 100));
                checks.add(() -> check(written.get(key), key));
            }
        } else {
            for (ConfigNode each : node.items(option)) {
                String key = each.asText();
                if (key == null) continue;
                blocks.put(key, 1);
                checks.add(() -> check(each, key));
            }
        }
        return blocks;
    }

    private static void check(ConfigNode node, String key) {
        if (key.startsWith("#")) {
            ResourceLocation tag = ResourceLocation.tryParse(key.substring(1));
            if (tag == null || BuiltInRegistries.BLOCK.getTag(TagKey.create(Registries.BLOCK, tag)).isEmpty()) node.warn("there is no block tag called '" + key + "'");
            return;
        }
        ResourceLocation id = ResourceLocation.tryParse(key);
        if (id == null || !BuiltInRegistries.BLOCK.containsKey(id)) node.warn("there is no block called '" + key + "'." + GameLookup.closest(key, BuiltInRegistries.BLOCK.keySet(), Set.of()));
    }

    // ------------------------------------------------------------------ in the world

    /** Every spot that counts, including the forge itself. */
    static Iterable<BlockPos> spots(BlockPos forge) { return BlockPos.betweenClosed(forge.offset(-REACH, -1, -REACH), forge.offset(REACH, 1, REACH)); }

    /** Counts the blocks around a forge. */
    static Map<Block, Integer> look(BlockGetter level, BlockPos forge) {
        Map<Block, Integer> found = new HashMap<>();
        for (BlockPos spot : spots(forge)) {
            BlockState state = level.getBlockState(spot);
            if (!spot.equals(forge) && !state.isAir() && counts(state)) found.merge(state.getBlock(), 1, Integer::sum);
        }
        return found;
    }

    /** Lava that only flows past isn't worth as much as a bucket of it. */
    private static boolean counts(BlockState state) { return !(state.getBlock() instanceof LiquidBlock) || state.getFluidState().isSource(); }

    private static boolean matches(String key, Block block) {
        if (!key.startsWith("#")) return BuiltInRegistries.BLOCK.getKey(block).equals(ResourceLocation.tryParse(key));
        ResourceLocation tag = ResourceLocation.tryParse(key.substring(1));
        return tag != null && block.builtInRegistryHolder().is(TagKey.create(Registries.BLOCK, tag));
    }

    /** How many of these there are. */
    static int count(String key, Map<Block, Integer> found) {
        return found.entrySet().stream().filter(each -> matches(key, each.getKey())).mapToInt(Map.Entry::getValue).sum();
    }

    private int powerOf(Block block) {
        int power = 0;
        for (Map.Entry<String, Integer> entry : around.entrySet()) {
            if (!matches(entry.getKey(), block)) continue;
            if (!entry.getKey().startsWith("#")) return entry.getValue(); // the block itself wins from its tags
            power = Math.max(power, entry.getValue());
        }
        return power;
    }

    public int power(Map<Block, Integer> found) { return found.entrySet().stream().mapToInt(each -> powerOf(each.getKey()) * each.getValue()).sum(); }

    public boolean works(Map<Block, Integer> found) {
        if (needs.isEmpty() && around.isEmpty()) return true; // every forge is one of these
        return needs.isEmpty() ? power(found) > 0 : needs.entrySet().stream().allMatch(need -> count(need.getKey(), found) >= need.getValue());
    }

    /** It does something for this forge, so it gets particles. */
    boolean uses(BlockState state) {
        return counts(state) && (powerOf(state.getBlock()) > 0 || needs.keySet().stream().anyMatch(key -> matches(key, state.getBlock())));
    }

    /** Something to show for a block or a tag. */
    static ItemStack iconOf(String key) {
        for (Block block : BuiltInRegistries.BLOCK) {
            if (!matches(key, block)) continue;
            return block instanceof LiquidBlock liquid ? new ItemStack(liquid.fluid.getBucket()) : new ItemStack(block);
        }
        return ItemStack.EMPTY;
    }

    /** "Redstone block" for a block or a tag. */
    static Component nameOf(String key) {
        ResourceLocation id = ResourceLocation.tryParse(key.startsWith("#") ? key.substring(1) : key);
        if (id == null) return Component.literal(key);
        if (!key.startsWith("#") && BuiltInRegistries.BLOCK.containsKey(id)) return BuiltInRegistries.BLOCK.get(id).getName();
        return Component.literal(SlotRules.title(id.getPath().substring(id.getPath().lastIndexOf('/') + 1)));
    }
}
