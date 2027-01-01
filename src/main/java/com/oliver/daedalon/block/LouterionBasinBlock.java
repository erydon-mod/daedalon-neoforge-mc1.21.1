package com.oliver.daedalon.block;

import com.oliver.daedalon.item.LouterionBasinItem;
import com.oliver.daedalon.registry.ModBlocks;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;

import java.util.List;

/** Shared placement and contained water for the Louterion and Pege. */
public final class LouterionBasinBlock extends FixedDecorBlock implements SimpleWaterloggedBlock {
    public static final EnumProperty<TwoSizeDecorBlock.Size> SIZE = TwoSizeDecorBlock.SIZE;
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    public static final float LARGE_SCALE = 2.0F;

    final LouterionBasinGeometry geometry;

    public LouterionBasinBlock(Properties settings) {
        this(settings, Style.LOUTERION_BASIN);
    }

    public LouterionBasinBlock(Properties settings, Style style) {
        super(settings.pushReaction(PushReaction.BLOCK), style);
        geometry = switch (style) {
            case LOUTERION_BASIN -> LouterionBasinGeometry.LOUTERION;
            case PEGE_FOUNTAIN -> LouterionBasinGeometry.PEGE;
            default -> throw new IllegalArgumentException("Unsupported basin style " + style);
        };
        registerDefaultState(defaultBlockState().setValue(SIZE, TwoSizeDecorBlock.Size.SMALL).setValue(WATERLOGGED, false));
    }

    public List<FountainWaterShape> waterSurfaces() {
        return geometry.surfaces;
    }

    static LouterionBasinGeometry geometry(BlockState state) {
        return ((LouterionBasinBlock) state.getBlock()).geometry;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SIZE, WATERLOGGED);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        var world = context.getLevel();
        BlockPos pos = context.getClickedPos();
        FluidState fluid = world.getFluidState(pos);
        BlockState state = defaultBlockState().setValue(WATERLOGGED, fluid.getType() == Fluids.WATER);
        var properties = context.getItemInHand().get(DataComponents.BLOCK_STATE);
        if (properties != null) {
            state = state.setValue(SIZE, java.util.Objects.requireNonNullElse(properties.get(SIZE), TwoSizeDecorBlock.Size.SMALL));
        }
        return canSurvive(state, world, pos) ? state : null;
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader world, BlockPos pos) {
        if (!isLarge(state)) return true;
        for (BlockPos offset : geometry.largeOffsets) {
            BlockPos cell = pos.offset(offset);
            if (world.isOutsideBuildHeight(cell) || !world.getWorldBorder().isWithinBounds(cell)) return false;
        }
        return true;
    }

    @Override
    public void onPlace(BlockState state, Level world, BlockPos pos, BlockState previous, boolean notify) {
        super.onPlace(state, world, pos, previous, notify);
        if (!world.isClientSide && !previous.is(this) && isLarge(state)) occupyParts(world, pos);
    }

    @Override
    public void onRemove(BlockState state, Level world, BlockPos pos, BlockState next, boolean moved) {
        if (!world.isClientSide) {
            if (next.is(this) && isLarge(next)) {
                // Also repairs accessible cells of older Large placements on their next edit.
                occupyParts(world, pos);
            } else if (isLarge(state) && (!isLarge(next) || geometry(next) != geometry)) {
                releaseParts(world, pos);
            }
        }
        super.onRemove(state, world, pos, next, moved);
    }

    @Override
    public ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack usedStack, BlockState state, Level world, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!world.isClientSide && isLarge(state)) occupyParts(world, pos);
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    void occupyParts(Level world, BlockPos anchor) {
        FountainBasinPartBlock part = ModBlocks.fountainBasinPart();
        for (BlockPos offset : geometry.largeOffsets) {
            BlockPos cell = anchor.offset(offset);
            if (!canCheckPart(world, cell)) continue;
            BlockState existing = world.getBlockState(cell);
            BlockState desired = part.louterionStateForOffset(offset);
            // Older Large saves had no part cells. Restore the accessible pieces
            // without touching occupied cells, forcing chunk loads, or changing water/size.
            if (existing != desired && (existing.isAir() || FountainBasinPartBlock.isOwnedBy(existing, cell, anchor))) {
                world.setBlock(cell, desired, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
            }
        }
    }

    private static boolean canCheckPart(LevelReader world, BlockPos cell) {
        return !world.isOutsideBuildHeight(cell) && world.getWorldBorder().isWithinBounds(cell) && world.hasChunkAt(cell);
    }

    private void releaseParts(Level world, BlockPos anchor) {
        for (BlockPos offset : geometry.largeOffsets) {
            BlockPos cell = anchor.offset(offset);
            if (!canCheckPart(world, cell)) continue;
            BlockState existing = world.getBlockState(cell);
            if (FountainBasinPartBlock.isLouterionPart(existing) && FountainBasinPartBlock.isOwnedBy(existing, cell, anchor)) {
                BlockState released = existing.getValue(FountainBasinPartBlock.WATERLOGGED)
                        ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
                world.setBlock(cell, released, Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
            }
        }
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        boolean wet = state.getValue(WATERLOGGED);
        return isLarge(state) ? geometry.part(wet, 0, 0, 0) : geometry.outline(false, wet);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return isLarge(state) ? geometry.part(false, 0, 0, 0) : geometry.collision(false);
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader world, BlockPos pos, BlockState state) {
        if (isLarge(state) && asItem() instanceof LouterionBasinItem basinItem) {
            return basinItem.largeStack();
        }
        return super.getCloneItemStack(world, pos, state);
    }

    public static boolean isLarge(BlockState state) {
        return state.getBlock() instanceof LouterionBasinBlock && state.getValue(SIZE) == TwoSizeDecorBlock.Size.LARGE;
    }

    public static VoxelShape fullCollisionShape(BlockState state) {
        return geometry(state).collision(isLarge(state));
    }

    @Override
    public boolean canPlaceLiquid(Player player, BlockGetter world, BlockPos pos, BlockState state, Fluid fluid) {
        return !state.getValue(WATERLOGGED) && fluid == Fluids.WATER;
    }

    @Override
    public boolean placeLiquid(LevelAccessor world, BlockPos pos, BlockState state, FluidState fluid) {
        if (!canPlaceLiquid(null, world, pos, state, fluid.getType())) return false;
        // The contained surface is drawn by the OBJ model. Leave the world fluid empty.
        return world.isClientSide() || world.setBlock(pos, state.setValue(WATERLOGGED, true), Block.UPDATE_ALL);
    }

    @Override
    public ItemStack pickupBlock(Player player, LevelAccessor world, BlockPos pos, BlockState state) {
        if (!state.getValue(WATERLOGGED)) return ItemStack.EMPTY;
        if (!world.isClientSide() && !world.setBlock(pos, state.setValue(WATERLOGGED, false), Block.UPDATE_ALL)) {
            return ItemStack.EMPTY;
        }
        return new ItemStack(Items.WATER_BUCKET);
    }
}
