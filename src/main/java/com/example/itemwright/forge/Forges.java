package com.example.itemwright.forge;

import com.example.itemwright.ItemwrightMod;
import com.example.itemwright.config.ConfigNode;
import com.example.itemwright.config.GameLookup;
import com.example.itemwright.config.Needs;
import com.example.itemwright.config.Problems;
import com.example.itemwright.config.YamlFolder;
import com.example.itemwright.item.ItemNeeds;
import com.example.itemwright.slots.Range;
import com.example.itemwright.slots.Slotting;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import javax.annotation.Nullable;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Stream;

/** The forge block and everything from config/itemwright/forges: which blocks make which forge, and what that can do. */
public final class Forges {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ItemwrightMod.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ItemwrightMod.MODID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, ItemwrightMod.MODID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ItemwrightMod.MODID);

    public static final DeferredBlock<ForgeBlock> BLOCK = BLOCKS.register("forge", () -> new ForgeBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.METAL).requiresCorrectToolForDrops().strength(5, 1200).sound(SoundType.ANVIL).lightLevel(state -> state.getValue(ForgeBlock.LIT) ? 13 : 0).noOcclusion()));
    public static final DeferredItem<BlockItem> ITEM = ITEMS.registerSimpleBlockItem(BLOCK);
    public static final DeferredHolder<MenuType<?>, MenuType<ForgeMenu>> MENU = MENUS.register("forge", () -> new MenuType<>(ForgeMenu::new, FeatureFlags.DEFAULT_FLAGS));

    @SuppressWarnings("DataFlowIssue") // the game itself also uses null here
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ForgeBlockEntity>> BLOCK_ENTITY = BLOCK_ENTITIES.register("forge",
            () -> BlockEntityType.Builder.of(ForgeBlockEntity::new, BLOCK.get()).build(null));

    /** The number of the option to put things in the slots of an item. That's always there, also without files. */
    private static final int ADD = Integer.MAX_VALUE;

    /** One entry from the files. */
    private record Entry(ForgeKind kind, String file, List<Crafting> crafts, List<Forging> anvil) {}

    /** Something you can do on the anvil. Its place in {@link #anvil} is its number. */
    private record Numbered(ForgeKind kind, Forging forging) {}

    private static Map<String, Entry> entries = Map.of();
    private static List<Numbered> anvil = List.of();
    /** The ones of the server you're playing on. */
    public static volatile List<ForgeKind> client = List.of();

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        MENUS.register(bus);
        BLOCK_ENTITIES.register(bus);
    }

    // ------------------------------------------------------------------ loading

    /** @param kept gets the names of what stays like it was, because the new version is broken */
    public static void read(Path folder, GameLookup lookup, Problems problems, List<String> kept, List<Runnable> checks) {
        setEntries(YamlFolder.load(folder, "forges", "forge", problems, entries, Entry::file, kept, (id, node) -> parse(id, node, lookup, checks)));
    }

    private static void setEntries(Map<String, Entry> loaded) {
        entries = new TreeMap<>(loaded);
        List<Numbered> numbered = new ArrayList<>();
        entries.values().forEach(entry -> entry.anvil().forEach(forging -> numbered.add(new Numbered(entry.kind(), forging))));
        anvil = List.copyOf(numbered);
    }

    @Nullable
    private static Entry parse(String id, ConfigNode node, GameLookup lookup, List<Runnable> checks) {
        if (!node.isMap()) {
            node.error("a forge needs options under it, like 'around: { redstone_block: 1 }'");
            return null;
        }
        ForgeKind kind = ForgeKind.parse(id, node, lookup, checks);
        List<Crafting> crafts = new ArrayList<>();
        for (ConfigNode each : node.items("crafts")) {
            Crafting crafting = Crafting.parse(each, checks);
            if (crafting != null) crafts.add(crafting);
        }
        List<Forging> anvil = new ArrayList<>();
        for (ConfigNode each : node.items("anvil")) {
            Forging forging = Forging.parse(each, checks);
            if (forging != null) anvil.add(forging);
        }
        if (crafts.isEmpty() && anvil.isEmpty()) node.warn("this forge can't do anything yet. Add 'crafts:' or 'anvil:'");
        node.finish();
        return new Entry(kind, node.file(), List.copyOf(crafts), List.copyOf(anvil));
    }

    public static void clear() { setEntries(Map.of()); }

    /** Everything all forges can do, to see if the files were read again. */
    static Object everything() { return entries; }

    public static List<ForgeKind> kinds() { return entries.values().stream().map(Entry::kind).toList(); }

    // ------------------------------------------------------------------ the grid

    /**
     * What the things in a grid can become.
     *
     * @param costs   what it takes from every place
     * @param problem why it doesn't start. Null: it can
     */
    record Found(ForgeKind kind, Crafting crafting, int[] costs, @Nullable Component problem) {}

    /**
     * With the same things for more than one, the one that needs the most power counts, as long as there is enough.
     *
     * @param missing what whoever uses the forge is missing for something, or null if they can do it
     */
    @Nullable
    static Found find(Map<Block, Integer> around, List<ItemStack> grid, ItemStack onAnvil, Function<Needs, String> missing) {
        if (grid.stream().allMatch(ItemStack::isEmpty)) return null;
        Found best = null;
        for (Entry entry : entries.values()) {
            if (!entry.kind().works(around)) continue;
            int power = entry.kind().power(around);
            for (Crafting crafting : entry.crafts()) {
                int[] costs = crafting.costs(grid);
                if (costs == null) continue;
                String who = missing.apply(crafting.needs());
                boolean enough = power >= crafting.power() && who == null;
                boolean better = best == null || (best.problem() == null) != enough ? best == null || enough
                        : enough ? crafting.power() > best.crafting().power() : crafting.power() < best.crafting().power();
                if (better) best = new Found(entry.kind(), crafting, costs, enough ? null : Component.literal(power < crafting.power() ? "Power " + power + " of " + crafting.power() : who));
            }
        }
        if (best == null || best.problem() != null || onAnvil.isEmpty()) return best;
        ItemStack made = best.crafting().make(RandomSource.create());
        boolean room = ItemStack.isSameItemSameComponents(made, onAnvil) && onAnvil.getCount() + made.getCount() <= onAnvil.getMaxStackSize();
        return room ? best : new Found(best.kind(), best.crafting(), best.costs(), Component.literal("Clear the anvil"));
    }

    // ------------------------------------------------------------------ for the window

    /** "Blood forge (12)", or null if these blocks don't make it any kind of forge. */
    @Nullable
    static Component title(Map<Block, Integer> around) {
        MutableComponent title = null;
        for (ForgeKind kind : kinds()) {
            if (!kind.works(around)) continue;
            title = title == null ? Component.empty() : title.append(", ");
            title.append(kind.name());
            if (!kind.around().isEmpty()) title.append(" (" + kind.power(around) + ")");
        }
        return title;
    }

    /** Something can be done with this item on the anvil here. */
    static boolean worksOn(ItemStack stack, Map<Block, Integer> around) {
        return !Slotting.slotsOf(stack).isEmpty() || anvil.stream().anyMatch(each -> each.kind().works(around) && each.forging().worksOn(stack));
    }

    /** This can be added to what lies on the anvil. */
    static boolean goesWith(ItemStack stack, ItemStack onAnvil, Map<Block, Integer> around) {
        return Slotting.slotsOf(onAnvil).keySet().stream().anyMatch(kind -> Slotting.fits(stack, kind)) || anvil.stream().anyMatch(each -> each.kind().works(around)
                && each.forging().worksOn(onAnvil) && each.forging().with().keySet().stream().anyMatch(key -> Forging.matches(key, stack)));
    }

    /** What's going on, and everything that can be done here. With an item on the anvil: only what works on that. */
    static List<ForgeOption> options(Player player, Map<Block, Integer> around, List<ItemStack> grid, ItemStack item, List<ItemStack> materials) {
        List<ForgeOption> options = new ArrayList<>();
        Found found = find(around, grid, item, needs -> missing(player, needs));
        if (found != null) options.add(craft(player, found.kind(), found.crafting(), around, true, found.problem()));
        if (!item.isEmpty()) {
            if (!Slotting.slotsOf(item).isEmpty()) options.add(add(item, materials));
        } else if (found == null) {
            for (Entry entry : entries.values()) {
                if (!entry.kind().works(around)) continue;
                int power = entry.kind().power(around);
                for (Crafting crafting : entry.crafts()) {
                    // A better version of the same thing takes its place.
                    boolean old = entry.crafts().stream().anyMatch(other -> other.isSameAs(crafting) && other.power() > crafting.power() && other.power() <= power
                            && missing(player, other.needs()) == null);
                    if (!old) options.add(craft(player, entry.kind(), crafting, around, false, null));
                }
            }
        }
        if (found == null || !item.isEmpty()) {
            for (int i = 0; i < anvil.size(); i++) {
                ForgeKind kind = anvil.get(i).kind();
                Forging forging = anvil.get(i).forging();
                if (kind.works(around) && (item.isEmpty() || forging.worksOn(item))) options.add(option(i, kind, forging, player, around, item, materials));
            }
        }
        if (options.isEmpty() && kinds().stream().noneMatch(kind -> kind.works(around))) {
            for (ForgeKind kind : kinds()) options.add(missing(kind, around));
        }
        return options;
    }

    /** @param there the right things are in the grid */
    private static ForgeOption craft(Player player, ForgeKind kind, Crafting crafting, Map<Block, Integer> around, boolean there, @Nullable Component problem) {
        int power = kind.power(around);
        String missing = missing(player, crafting.needs());
        if (power < crafting.power()) problem = Component.literal("Power " + power + " of " + crafting.power());
        else if (missing != null) problem = Component.literal(missing);
        List<Component> details = new ArrayList<>();
        details.add(crafting.title());
        crafting.takes().forEach((key, amount) -> details.add(there ? line(true, Component.literal(amount + "x ").append(Forging.nameOf(key)))
                : Component.literal(" " + amount + "x ").append(Forging.nameOf(key)).withStyle(ChatFormatting.GRAY)));
        if (crafting.power() > 0) details.add(line(power >= crafting.power(), Component.literal("Power: " + power + " of " + crafting.power())));
        showNeeds(player, crafting.needs(), details);
        details.add(Component.literal(" Takes " + crafting.time()).withStyle(ChatFormatting.GRAY));
        showSlots(crafting.slots(), details);
        if (!there) details.add(Component.literal("Click to see it in the grid").withStyle(ChatFormatting.DARK_GRAY));
        Component note = problem != null ? problem : Component.literal(there ? "Takes " + crafting.time() : "Craft it: " + crafting.time());
        ItemStack icon = Forging.pictureOf(crafting.gives()).copyWithCount(crafting.amount());
        return ForgeOption.of(there ? ForgeOption.IN_GRID : problem == null || power >= crafting.power() ? ForgeOption.EXAMPLE : ForgeOption.BLOCKS, there && problem == null, icon, crafting.title(), note, details, crafting.pictures());
    }

    /** What this player is missing. In Creative that's nothing. */
    @Nullable
    private static String missing(Player player, Needs needs) { return player instanceof ServerPlayer known ? ItemNeeds.missing(known, needs) : null; }

    private static void showNeeds(Player player, Needs needs, List<Component> details) {
        for (Needs.Need need : needs.all()) details.add(line(player.isCreative() || need.isMet(player instanceof ServerPlayer known ? known : null), Component.literal(need.text())));
    }

    /** What this player can and can't do, to see if that changed. */
    static List<Boolean> allowed(Player player) {
        return Stream.concat(entries.values().stream().flatMap(entry -> entry.crafts().stream()).map(Crafting::needs), anvil.stream().map(each -> each.forging().needs()))
                .filter(needs -> !needs.isEmpty()).map(needs -> missing(player, needs) == null).toList();
    }

    private static void showSlots(Map<String, Range> slots, List<Component> details) {
        slots.forEach((slot, range) -> details.add(gain(Component.literal("Gets " + (range.min() == range.max() ? "" : range.min() + "-") + range.max() + "x ").append(Slotting.nameOf(slot)))));
    }

    /** Putting things in the slots an item has already. */
    private static ForgeOption add(ItemStack item, List<ItemStack> materials) {
        ItemStack result = item.copy();
        boolean fits = Arrays.stream(addAll(result, materials)).sum() > 0;
        boolean something = materials.stream().anyMatch(stack -> !stack.isEmpty());
        List<Component> details = new ArrayList<>();
        details.add(Component.literal("Put it in the slots"));
        MutableComponent kinds = Component.literal(" Add something for a ").withStyle(ChatFormatting.GRAY);
        int count = 0;
        for (String kind : Slotting.slotsOf(item).keySet()) kinds.append(count++ == 0 ? "" : " or ").append(Slotting.nameOf(kind));
        details.add(kinds);
        ItemStack icon = materials.stream().filter(stack -> !stack.isEmpty()).findFirst().orElse(item).copyWithCount(1);
        Component note = Component.literal(fits ? "Ready" : something ? "No empty slot for it" : "Add something");
        return ForgeOption.of(ADD, fits, icon, Component.literal("Put it in the slots"), note, details, List.of());
    }

    /** Puts in as much as fits. Answers how many of each. */
    private static int[] addAll(ItemStack item, List<ItemStack> materials) {
        int[] used = new int[materials.size()];
        for (int i = 0; i < used.length; i++) {
            ItemStack stack = materials.get(i);
            for (String kind : Slotting.slotsOf(item).keySet()) {
                while (used[i] < stack.getCount() && Slotting.fits(stack, kind) && Slotting.putIn(item, kind, stack.copyWithCount(1))) used[i]++;
            }
        }
        return used;
    }

    private static ForgeOption option(int id, ForgeKind kind, Forging forging, Player player, Map<Block, Integer> around, ItemStack item, List<ItemStack> materials) {
        int power = kind.power(around);
        int[] costs = forging.costs(materials);
        boolean enoughLevels = player.hasInfiniteMaterials() || player.experienceLevel >= forging.levels();
        Forging.Result result = item.isEmpty() || costs == null ? null : forging.forge(item, materials, costs, RandomSource.create());

        Component problem = null;
        String missing = missing(player, forging.needs());
        if (power < forging.power()) problem = Component.literal("Power " + power + " of " + forging.power());
        else if (missing != null) problem = Component.literal(missing);
        else if (item.isEmpty()) problem = Component.literal("Add: ").append(Forging.nameOf(forging.item().getFirst()));
        else if (costs == null) problem = Component.literal("Needs more items");
        else if (result.problem() != null) problem = result.problem();
        else if (!enoughLevels) problem = Component.literal("Needs " + levels(forging.levels()));

        List<Component> details = new ArrayList<>();
        details.add(forging.title());
        MutableComponent items = Component.empty();
        for (String key : forging.item()) items.append(items.getSiblings().isEmpty() ? "" : " / ").append(Forging.nameOf(key));
        details.add(line(!item.isEmpty(), Component.literal("Item: ").append(items)));
        forging.with().forEach((key, amount) -> {
            int have = materials.stream().filter(stack -> Forging.matches(key, stack)).mapToInt(ItemStack::getCount).sum();
            details.add(line(have >= amount, Component.literal(amount + "x ").append(Forging.nameOf(key))));
        });
        if (forging.power() > 0) details.add(line(power >= forging.power(), Component.literal("Power: " + power + " of " + forging.power())));
        showNeeds(player, forging.needs(), details);
        if (forging.levels() > 0) details.add(line(enoughLevels, Component.literal(levels(forging.levels()))));
        if (forging.gives() != null) details.add(gain(Component.literal("Turns into ").append(Forging.nameOf(forging.gives()))));
        showSlots(forging.slots(), details);
        if (forging.putsIn() != null) details.add(gain(Component.literal("Goes into its ").append(Slotting.nameOf(forging.putsIn()))));

        Component note = problem != null ? problem : Component.literal(forging.levels() > 0 ? levels(forging.levels()) : "Ready");
        return ForgeOption.of(id, problem == null, forging.icon().copyWithCount(1), forging.title(), note, details, List.of());
    }

    /** For a forge without the right blocks around it: what could be built. */
    private static ForgeOption missing(ForgeKind kind, Map<Block, Integer> around) {
        List<Component> details = new ArrayList<>();
        details.add(kind.name());
        details.add(Component.literal("Place around the forge:").withStyle(ChatFormatting.GRAY));
        kind.needs().forEach((key, amount) -> {
            int have = ForgeKind.count(key, around);
            details.add(line(have >= amount, Component.literal(have + " of " + amount + "x ").append(ForgeKind.nameOf(key))));
        });
        kind.around().forEach((key, power) -> details.add(Component.literal(" ").append(ForgeKind.nameOf(key)).append(": +" + power + " power").withStyle(ChatFormatting.GRAY)));
        String first = kind.needs().entrySet().stream().filter(need -> ForgeKind.count(need.getKey(), around) < need.getValue()).map(Map.Entry::getKey).findFirst()
                .orElseGet(() -> kind.around().keySet().iterator().next());
        return ForgeOption.of(ForgeOption.BLOCKS, false, ForgeKind.iconOf(first), kind.name(), Component.literal("Place ").append(ForgeKind.nameOf(first)), details, List.of());
    }

    private static Component line(boolean done, MutableComponent text) { return Component.literal(" ").append(text).withStyle(done ? ChatFormatting.GREEN : ChatFormatting.RED); }

    private static Component gain(MutableComponent text) { return text.withStyle(ChatFormatting.AQUA); }

    private static String levels(int amount) { return amount + (amount == 1 ? " level" : " levels"); }

    /**
     * @param costs  what it takes from every material slot
     * @param usedUp that is gone afterwards, so an empty bucket comes back
     * @param forged it was something from the files, and not just filling slots
     */
    record Made(ItemStack stack, int[] costs, int levels, boolean usedUp, boolean forged) {}

    /** Does something on the anvil, after checking everything again. Null if it can't be done. Nothing is taken yet. */
    @Nullable
    static Made make(int id, Player player, Map<Block, Integer> around, ItemStack item, List<ItemStack> materials) {
        if (id == ADD && item.getCount() == 1) {
            ItemStack result = item.copy();
            int[] used = addAll(result, materials);
            if (Arrays.stream(used).sum() == 0) return null;
            Slotting.refresh(result, player.getRandom());
            return new Made(result, used, 0, false, false);
        }
        if (id < 0 || id >= anvil.size() || item.isEmpty()) return null;
        ForgeKind kind = anvil.get(id).kind();
        Forging forging = anvil.get(id).forging();
        if (!kind.works(around) || kind.power(around) < forging.power() || !forging.worksOn(item) || missing(player, forging.needs()) != null) return null;
        if (!player.hasInfiniteMaterials() && player.experienceLevel < forging.levels()) return null;
        int[] costs = forging.costs(materials);
        if (costs == null) return null;
        Forging.Result result = forging.forge(item, materials, costs, player.getRandom());
        return result.problem() != null ? null : new Made(result.stack(), costs, forging.levels(), forging.putsIn() == null, true);
    }

    private Forges() {}
}
