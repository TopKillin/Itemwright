package com.example.itemwright.forge;

import com.example.itemwright.config.Needs;
import com.example.itemwright.item.ItemNeeds;
import com.example.itemwright.link.RolesLink;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.Containers;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/** What's inside one forge, and how far it is. It goes on when nobody looks, like a furnace. */
public final class ForgeBlockEntity extends BlockEntity {
    /** The places: first the grid, then what lies on the anvil, then what's added to that. */
    static final int ANVIL = Crafting.CELLS, FIRST_MATERIAL = ANVIL + 1, SIZE = FIRST_MATERIAL + ForgeMenu.MATERIALS;

    final SimpleContainer inside = new SimpleContainer(SIZE);
    /** How many ticks it has been busy with what's in the grid now. */
    private int progress;
    private Forges.Found current;
    private boolean changed = true;
    /** Who last put something in the grid. Some things can only be made by some players. */
    @Nullable private UUID smith;
    /** What we last knew about the smith, for when they leave while it's working. */
    private boolean mayCraft;

    public ForgeBlockEntity(BlockPos pos, BlockState state) {
        super(Forges.BLOCK_ENTITY.get(), pos, state);
        inside.addListener(container -> {
            changed = true;
            setChanged();
        });
    }

    List<ItemStack> grid() { return inside.getItems().subList(0, ANVIL); }

    ItemStack onAnvil() { return inside.getItem(ANVIL); }

    List<ItemStack> materials() { return inside.getItems().subList(FIRST_MATERIAL, SIZE); }

    boolean isWorking() { return current != null && current.problem() == null; }

    /** From 0 to 1000. */
    int part() { return isWorking() ? (int) (1000L * progress / current.crafting().ticks()) : 0; }

    /** Runs every tick on the server. */
    public static void tick(Level level, BlockPos pos, BlockState state, ForgeBlockEntity forge) {
        // The blocks around it and the files can change too. Looking for that twice a second is enough.
        if (forge.changed || level.getGameTime() % 10 == 0 && !forge.grid().stream().allMatch(ItemStack::isEmpty)) forge.look();
        boolean working = forge.isWorking();
        if (working) {
            forge.progress++;
            forge.setChanged();
            if (forge.progress >= forge.current.crafting().ticks()) forge.finish((ServerLevel) level);
        }
        if (state.getValue(ForgeBlock.LIT) != working) level.setBlock(pos, state.setValue(ForgeBlock.LIT, working), 3);
    }

    void usedBy(ServerPlayer player) {
        if (player.getUUID().equals(smith)) return;
        smith = player.getUUID();
        mayCraft = false;
        changed = true;
        setChanged();
    }

    /** Null if they left, or went to another world. */
    @Nullable
    private ServerPlayer smith() { return smith != null && level.getPlayerByUUID(smith) instanceof ServerPlayer player ? player : null; }

    @Nullable
    private String missing(@Nullable ServerPlayer player, Needs needs) {
        return needs.isEmpty() || player == null && mayCraft ? null : player == null ? needs.missing(null) : ItemNeeds.missing(player, needs);
    }

    private void look() {
        changed = false;
        ServerPlayer player = smith();
        Forges.Found found = Forges.find(ForgeKind.look(level, worldPosition), grid(), onAnvil(), needs -> missing(player, needs));
        if (player != null) mayCraft = found != null && missing(player, found.crafting().needs()) == null;
        // Without a "current" it was just loaded, and goes on where it was.
        if (found == null || current != null && !current.crafting().equals(found.crafting())) progress = 0;
        current = found;
    }

    private void finish(ServerLevel level) {
        look(); // is everything still right?
        if (!isWorking()) return;
        ItemStack made = current.crafting().make(level.random);
        int[] costs = current.costs();
        if (RolesLink.source != null && smith() != null) RolesLink.source.work(smith(), "craft", made);
        progress = 0;
        for (int i = 0; i < costs.length; i++) {
            if (costs[i] == 0) continue;
            ItemStack stack = inside.getItem(i);
            ItemStack left = stack.getCraftingRemainingItem().copyWithCount(costs[i]); // a bucket, after the lava is used
            stack.shrink(costs[i]);
            if (left.isEmpty()) continue;
            if (stack.isEmpty()) inside.setItem(i, left);
            else Containers.dropItemStack(level, worldPosition.getX(), worldPosition.getY() + 1, worldPosition.getZ(), left);
        }
        if (onAnvil().isEmpty()) inside.setItem(ANVIL, made);
        else onAnvil().grow(made.getCount());
        inside.setChanged();
        level.playSound(null, worldPosition, SoundEvents.LAVA_EXTINGUISH, SoundSource.BLOCKS, 0.4f, 1.4f);
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ContainerHelper.saveAllItems(tag, inside.getItems(), registries);
        tag.putInt("progress", progress);
        if (smith != null) tag.putUUID("smith", smith);
        tag.putBoolean("mayCraft", mayCraft);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        inside.getItems().clear();
        ContainerHelper.loadAllItems(tag, inside.getItems(), registries);
        progress = tag.getInt("progress");
        smith = tag.hasUUID("smith") ? tag.getUUID("smith") : null;
        mayCraft = tag.getBoolean("mayCraft");
        current = null;
        changed = true;
    }
}
