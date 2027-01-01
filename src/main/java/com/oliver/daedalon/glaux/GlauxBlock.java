package com.oliver.daedalon.glaux;

import com.oliver.daedalon.block.TallDecorPlacement;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.LevelAccessor;
import org.jetbrains.annotations.Nullable;

/** The lower cell owns this two-metre ornament. A free upper cell holds its second half. */
public final class GlauxBlock extends DoublePlantBlock implements EntityBlock {
    private static final com.mojang.serialization.MapCodec<GlauxBlock> CODEC = simpleCodec(GlauxBlock::new);
    @Override public com.mojang.serialization.MapCodec<GlauxBlock> codec() { return CODEC; }
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public GlauxBlock(Properties settings) {
        super(settings);
        registerDefaultState(getStateDefinition().any().setValue(HALF, DoubleBlockHalf.LOWER).setValue(FACING, Direction.SOUTH));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder); builder.add(FACING);
    }
    @Override public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        return context.getLevel().isOutsideBuildHeight(context.getClickedPos().above()) ? null
                : defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }
    @Override public boolean canSurvive(BlockState state, LevelReader world, BlockPos pos) {
        if (state.getValue(HALF) == DoubleBlockHalf.UPPER) {
            BlockState lower = world.getBlockState(pos.below());
            return lower.is(this) && lower.getValue(HALF) == DoubleBlockHalf.LOWER && lower.getValue(FACING) == state.getValue(FACING);
        }
        return world.getBlockState(pos.below()).isFaceSturdy(world, pos.below(), Direction.UP);
    }
    @Override public void setPlacedBy(Level world, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (world.getBlockState(pos.above()).isAir()) {
            world.setBlock(pos.above(), state.setValue(HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
        }
    }
    @Override public boolean canBeReplaced(BlockState state, BlockPlaceContext context) {
        if (state.getValue(HALF) == DoubleBlockHalf.UPPER) {
            return TallDecorPlacement.placingIntoHelper(context)
                    || !canSurvive(state, context.getLevel(), context.getClickedPos());
        }
        return super.canBeReplaced(state, context);
    }
    @Override public BlockState playerWillDestroy(Level world, BlockPos pos, BlockState state, Player player) {
        if (!world.isClientSide && !player.isCreative() && state.getValue(HALF) == DoubleBlockHalf.UPPER) {
            BlockPos owner = pos.below();
            BlockState lower = world.getBlockState(owner);
            if (lower.is(this) && lower.getValue(HALF) == DoubleBlockHalf.LOWER) {
                world.destroyBlock(owner, true, player);
            }
        }
        return super.playerWillDestroy(world, pos, state, player);
    }
    @Override public BlockState updateShape(BlockState state,Direction direction,BlockState neighborState,LevelAccessor world,BlockPos pos,BlockPos neighborPos) {
        boolean paired=state.getValue(HALF)==DoubleBlockHalf.LOWER?direction==Direction.UP:direction==Direction.DOWN;
        if(paired&&neighborState.is(this)&&neighborState.getValue(HALF)!=state.getValue(HALF))
            return state.setValue(FACING,neighborState.getValue(FACING));
        if (state.getValue(HALF) == DoubleBlockHalf.LOWER && direction == Direction.UP) return state;
        return super.updateShape(state,direction,neighborState,world,pos,neighborPos);
    }
    @Override public @Nullable BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return state.getValue(HALF) == DoubleBlockHalf.LOWER ? new GlauxBlockEntity(pos, state) : null;
    }
    @Override public ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack stack, BlockState state, Level world, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (player.isShiftKeyDown() || player.getMainHandItem().is(net.minecraft.world.item.Items.DEBUG_STICK)
                || player.getOffhandItem().is(net.minecraft.world.item.Items.DEBUG_STICK)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        return ItemInteractionResult.SUCCESS;
    }
    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }
    @Override public BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(FACING, rotation.rotate(state.getValue(FACING))); }
    @Override public BlockState mirror(BlockState state, Mirror mirror) { return rotate(state, mirror.getRotation(state.getValue(FACING))); }
    @Override public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return GlauxShape.get(state.getValue(HALF) == DoubleBlockHalf.UPPER, state.getValue(FACING));
    }
    @Override public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) { return getShape(state, world, pos, context); }
    @Override public VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) { return Shapes.empty(); }
    public static float rotationDegrees(Direction facing) {
        return switch (facing) { case SOUTH -> 0; case EAST -> 90; case NORTH -> 180; case WEST -> 270; default -> 0; };
    }
}
