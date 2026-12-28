package com.example.itemwright.forge;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/** An anvil on a furnace. */
public final class ForgeBlock extends HorizontalDirectionalBlock implements EntityBlock {
    /** It's making something. */
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    private static final MapCodec<ForgeBlock> CODEC = simpleCodec(ForgeBlock::new);
    private static final VoxelShape BASE = Block.box(0, 0, 0, 16, 9, 16);
    private static final VoxelShape ALONG_Z = Shapes.or(BASE, Block.box(5, 9, 3, 11, 12, 13), Block.box(3, 12, 0, 13, 16, 16));
    private static final VoxelShape ALONG_X = Shapes.or(BASE, Block.box(3, 9, 5, 13, 12, 11), Block.box(0, 12, 3, 16, 16, 13));

    public ForgeBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(LIT, false));
    }

    @Override
    protected MapCodec<ForgeBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING, LIT); }

    /** The fire looks at the player. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) { return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite()); }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        // The anvil lies across.
        return state.getValue(FACING).getAxis() == Direction.Axis.Z ? ALONG_X : ALONG_Z;
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) { return false; }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!level.isClientSide) player.openMenu(getMenuProvider(state, level, pos));
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected MenuProvider getMenuProvider(BlockState state, Level level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof ForgeBlockEntity forge
                ? new SimpleMenuProvider((id, inventory, player) -> new ForgeMenu(id, inventory, forge), getName()) : null;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new ForgeBlockEntity(pos, state); }

    @Override
    @SuppressWarnings("unchecked")
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide || type != Forges.BLOCK_ENTITY.get() ? null : (BlockEntityTicker<T>) (BlockEntityTicker<ForgeBlockEntity>) ForgeBlockEntity::tick;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock()) && level.getBlockEntity(pos) instanceof ForgeBlockEntity forge) Containers.dropContents(level, pos, forge.inside);
        super.onRemove(state, level, pos, newState, moved);
    }

    /** Shows which blocks help: something flies from them to the forge, like the letters around an enchanting table. */
    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (state.getValue(LIT)) {
            double x = pos.getX() + 0.5, y = pos.getY(), z = pos.getZ() + 0.5;
            if (random.nextInt(8) == 0) level.playLocalSound(x, y, z, SoundEvents.BLASTFURNACE_FIRE_CRACKLE, SoundSource.BLOCKS, 1, 1, false);
            Direction front = state.getValue(FACING), side = front.getClockWise();
            double along = random.nextDouble() * 0.6 - 0.3;
            level.addParticle(ParticleTypes.SMOKE, x + front.getStepX() * 0.52 + side.getStepX() * along, y + random.nextDouble() * 0.5,
                    z + front.getStepZ() * 0.52 + side.getStepZ() * along, 0, 0, 0);
        }
        List<ForgeKind> kinds = Forges.client;
        if (kinds.isEmpty()) return;
        var around = ForgeKind.look(level, pos);
        List<ForgeKind> working = kinds.stream().filter(kind -> kind.works(around)).toList();
        if (working.isEmpty()) return;
        for (BlockPos spot : ForgeKind.spots(pos)) {
            if (random.nextInt(12) != 0 || spot.equals(pos)) continue;
            BlockState there = level.getBlockState(spot);
            for (ForgeKind kind : working) {
                if (!kind.uses(there)) continue;
                double x = spot.getX() - pos.getX() + random.nextDouble() - 0.5, y = spot.getY() - pos.getY(), z = spot.getZ() - pos.getZ() + random.nextDouble() - 0.5;
                // The game made these letters differently: you say where they end, and where they came from.
                if (kind.particle() == ParticleTypes.ENCHANT) level.addParticle(kind.particle(), pos.getX() + 0.5, pos.getY() + 1.8, pos.getZ() + 0.5, x, y - 1, z);
                else level.addParticle(kind.particle(), pos.getX() + 0.5 + x, spot.getY() + 1.05, pos.getZ() + 0.5 + z, -x * 0.04, 0.02, -z * 0.04);
                break;
            }
        }
    }
}
