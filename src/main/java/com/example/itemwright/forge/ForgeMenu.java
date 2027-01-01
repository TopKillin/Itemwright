package com.example.itemwright.forge;

import com.example.itemwright.link.RolesLink;
import com.example.itemwright.network.ForgeOptionsPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerListener;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;

/**
 * The window of a forge: the grid, the anvil where the result lands, what you add to it there, and a list of what you can do.
 * The server works out the list and sends it, because players don't have the files.
 */
public final class ForgeMenu extends AbstractContainerMenu {
    /** How many different things you can add on the anvil. */
    public static final int MATERIALS = 4;
    /** Where things are in the window. */
    public static final int GRID_X = 8, GRID_Y = 18, ANVIL_X = 98, ANVIL_Y = 36, INVENTORY_Y = 148;
    private static final int OWN = ForgeBlockEntity.SIZE;

    /** Null on the player's side. */
    @Nullable
    private final ForgeBlockEntity forge;
    private final Player player;
    private final ContainerData progress;
    private final ContainerListener listener = container -> changed = true;
    private boolean changed = true;
    /** What the last list was made from, besides the items. */
    private List<Object> last = List.of();

    /** What to show, on the player's side. Null until the server has sent it. */
    public ForgeOptionsPayload shown;

    /** For the player's side. */
    public ForgeMenu(int id, Inventory inventory) { this(id, inventory, null); }

    public ForgeMenu(int id, Inventory inventory, @Nullable ForgeBlockEntity forge) {
        super(Forges.MENU.get(), id);
        this.forge = forge;
        this.player = inventory.player;
        Container inside = forge == null ? new SimpleContainer(OWN) : forge.inside;
        for (int i = 0; i < Crafting.CELLS; i++) addSlot(new Slot(inside, i, GRID_X + i % 3 * 18, GRID_Y + i / 3 * 18));
        addSlot(new Slot(inside, ForgeBlockEntity.ANVIL, ANVIL_X, ANVIL_Y) {
            @Override
            public int getMaxStackSize() { return 1; }
        });
        for (int i = 0; i < MATERIALS; i++) addSlot(new Slot(inside, ForgeBlockEntity.FIRST_MATERIAL + i, 134 + i % 2 * 18, 27 + i / 2 * 18));
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) addSlot(new Slot(inventory, 9 + row * 9 + column, 8 + column * 18, INVENTORY_Y + row * 18));
        }
        for (int column = 0; column < 9; column++) addSlot(new Slot(inventory, column, 8 + column * 18, INVENTORY_Y + 58));
        progress = forge == null ? new SimpleContainerData(1) : new ContainerData() {
            @Override
            public int get(int index) { return forge.part(); }

            @Override
            public void set(int index, int value) {}

            @Override
            public int getCount() { return 1; }
        };
        addDataSlots(progress);
        if (forge != null) forge.inside.addListener(listener);
    }

    /** How far it is with what's in the grid, from 0 to 1. */
    public float progress() { return progress.get(0) / 1000f; }

    private Map<Block, Integer> around() { return ForgeKind.look(player.level(), forge.getBlockPos()); }

    /** Only on the server. */
    public List<ForgeOption> options() { return Forges.options(player, around(), forge.grid(), forge.onAnvil(), forge.materials()); }

    /** Runs every tick on the server. The blocks around it, your levels and the files can change while it's open. */
    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (forge == null || !(player instanceof ServerPlayer receiver) || !changed && player.tickCount % 10 != 0) return;
        Map<Block, Integer> around = around();
        List<Object> now = List.of(around, player.experienceLevel, player.hasInfiniteMaterials(), Forges.everything(), Forges.allowed(player));
        if (!changed && now.equals(last)) return;
        changed = false;
        last = now;
        Component title = Forges.title(around);
        PacketDistributor.sendToPlayer(receiver, new ForgeOptionsPayload(containerId, title == null ? Forges.BLOCK.get().getName() : title, options()));
    }

    /** Every click in the window comes through here. Whoever changes the grid is the one who crafts. */
    @Override
    public void clicked(int slot, int button, ClickType type, Player player) {
        List<ItemStack> before = forge == null ? List.of() : forge.grid().stream().map(ItemStack::copy).toList();
        super.clicked(slot, button, type, player);
        if (forge != null && player instanceof ServerPlayer smith && !ItemStack.listMatches(before, forge.grid())) forge.usedBy(smith);
    }

    /** The player chose something from the list. */
    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (forge == null || !(player.level() instanceof ServerLevel level)) return false;
        List<ItemStack> materials = forge.materials();
        Forges.Made made = Forges.make(id, player, around(), forge.onAnvil(), materials);
        if (made == null) return false;
        if (!player.hasInfiniteMaterials()) player.giveExperienceLevels(-made.levels());
        for (int i = 0; i < materials.size(); i++) {
            int amount = made.costs()[i];
            if (amount == 0) continue;
            ItemStack bucket = materials.get(i).getCraftingRemainingItem(); // what's left of a bucket of lava
            materials.get(i).shrink(amount);
            if (made.usedUp() && !bucket.isEmpty()) ItemHandlerHelper.giveItemToPlayer(player, bucket.copyWithCount(amount));
        }
        forge.inside.setItem(ForgeBlockEntity.ANVIL, made.stack());
        // Filling the slots of an item isn't work, or you could do that again and again.
        if (made.forged() && RolesLink.source != null) RolesLink.source.work((ServerPlayer) player, "anvil", made.stack());
        BlockPos pos = forge.getBlockPos();
        level.playSound(null, pos, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.7f, 0.9f + level.random.nextFloat() * 0.2f);
        level.sendParticles(ParticleTypes.LAVA, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, 8, 0.2, 0.1, 0.2, 0);
        return true;
    }

    @Override
    public boolean stillValid(Player player) { return forge == null || Container.stillValidBlockEntity(forge, player); }

    @Override
    public void removed(Player player) {
        super.removed(player);
        if (forge != null) forge.inside.removeListener(listener);
    }

    /** Shift-click. */
    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        // The player's own game doesn't know what belongs where, so it waits for the server.
        if (forge == null) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;
        ItemStack stack = slot.getItem(), before = stack.copy();
        if (index < OWN) {
            if (!moveItemStackTo(stack, OWN, slots.size(), true)) return ItemStack.EMPTY;
        } else if (forge.isWorking()) {
            // More of the same. Anything else would stop it, so that's kept ready for when it's done.
            for (int i = 0; i < Crafting.CELLS && !stack.isEmpty(); i++) {
                if (ItemStack.isSameItemSameComponents(slots.get(i).getItem(), stack)) moveItemStackTo(stack, i, i + 1, false);
            }
            if (!stack.isEmpty() && stack.getCount() == before.getCount() && !moveItemStackTo(stack, ForgeBlockEntity.FIRST_MATERIAL, OWN, false)) return ItemStack.EMPTY;
        } else {
            boolean added = !forge.onAnvil().isEmpty() && Forges.goesWith(stack, forge.onAnvil(), around());
            boolean gear = forge.onAnvil().isEmpty() && forge.grid().stream().allMatch(ItemStack::isEmpty) && Forges.worksOn(stack, around());
            int from = added ? ForgeBlockEntity.FIRST_MATERIAL : gear ? ForgeBlockEntity.ANVIL : 0;
            int to = added ? OWN : gear ? ForgeBlockEntity.FIRST_MATERIAL : ForgeBlockEntity.ANVIL;
            if (!moveItemStackTo(stack, from, to, false)) return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, stack);
        // The game tries again until nothing moves any more.
        return stack.getCount() == before.getCount() ? ItemStack.EMPTY : before;
    }
}
