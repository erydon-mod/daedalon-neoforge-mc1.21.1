package com.oliver.daedalon.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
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
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;

/**
 * Invisible per-cell interaction geometry for a fountain basin anchor.
 *
 * <p>Vanilla only checks shapes belonging to the block cells immediately around
 * a ray or entity. These parts let the large model use vanilla raycasting and
 * collision without rendering or storing a second copy of the fountain.</p>
 */
public final class FountainBasinPartBlock extends Block implements SimpleWaterloggedBlock {
    private static final int HORIZONTAL_OFFSET_BIAS = 2;

    public static final IntegerProperty OFFSET_X = IntegerProperty.create("offset_x", 0, 4);
    public static final IntegerProperty OFFSET_Y = IntegerProperty.create(
            "offset_y", 0, FountainBasinGeometry.MAX_PART_Y
    );
    public static final IntegerProperty OFFSET_Z = IntegerProperty.create("offset_z", 0, 4);
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    private static final BooleanProperty LOUTERION = BooleanProperty.create("louterion");

    public FountainBasinPartBlock(Properties settings) {
        // The visible owner emits material-correct debris when broken. These
        // invisible hit cells use an empty model and must not emit missing-texture debris.
        super(settings.dynamicShape().noTerrainParticles());
        registerDefaultState(getStateDefinition().any()
                .setValue(OFFSET_X, HORIZONTAL_OFFSET_BIAS)
                .setValue(OFFSET_Y, 0)
                .setValue(OFFSET_Z, HORIZONTAL_OFFSET_BIAS)
                .setValue(LOUTERION, false)
                .setValue(WATERLOGGED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(OFFSET_X, OFFSET_Y, OFFSET_Z, WATERLOGGED, LOUTERION);
    }

    @Override
    public FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighbor,
                                                 LevelAccessor world, BlockPos pos, BlockPos neighborPos) {
        if (state.getValue(WATERLOGGED)) world.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(world));
        return super.updateShape(state, direction, neighbor, world, pos, neighborPos);
    }

    public BlockState stateForOffset(int offsetX, int offsetY, int offsetZ) {
        return defaultBlockState()
                .setValue(OFFSET_X, offsetX + HORIZONTAL_OFFSET_BIAS)
                .setValue(OFFSET_Y, offsetY)
                .setValue(OFFSET_Z, offsetZ + HORIZONTAL_OFFSET_BIAS);
    }

    BlockState louterionStateForOffset(BlockPos offset) {
        return stateForOffset(offset.getX(), offset.getY(), offset.getZ()).setValue(LOUTERION, true);
    }

    static boolean isLouterionPart(BlockState state) {
        return state.getBlock() instanceof FountainBasinPartBlock && state.getValue(LOUTERION);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        int offsetX = offsetX(state);
        int offsetZ = offsetZ(state);
        return withHorizontalOffset(
                state,
                FountainPartOffsetTransform.rotatedX(offsetX, offsetZ, rotation),
                FountainPartOffsetTransform.rotatedZ(offsetX, offsetZ, rotation)
        );
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        int offsetX = offsetX(state);
        int offsetZ = offsetZ(state);
        return withHorizontalOffset(
                state,
                FountainPartOffsetTransform.mirroredX(offsetX, mirror),
                FountainPartOffsetTransform.mirroredZ(offsetZ, mirror)
        );
    }

    @Override
    public VoxelShape getShape(BlockState state,
                                      BlockGetter world,
                                      BlockPos pos,
                                      CollisionContext context) {
        Anchor anchor = resolveAnchor(world, pos, state);
        if (anchor == null) {
            return Shapes.empty();
        }
        if (LouterionBasinBlock.isLarge(anchor.state())) {
            return LouterionBasinBlock.geometry(anchor.state()).part(anchor.state().getValue(LouterionBasinBlock.WATERLOGGED),
                    offsetX(state), state.getValue(OFFSET_Y), offsetZ(state));
        }
        return FountainBasinBlock.outlinePartShape(
                world,
                anchor.pos(),
                anchor.state(),
                offsetX(state),
                state.getValue(OFFSET_Y),
                offsetZ(state)
        );
    }

    @Override
    public VoxelShape getInteractionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return getShape(state, world, pos, CollisionContext.empty());
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state,
                                        BlockGetter world,
                                        BlockPos pos,
                                        CollisionContext context) {
        Anchor anchor = resolveAnchor(world, pos, state);
        if (anchor == null) {
            return Shapes.empty();
        }
        if (LouterionBasinBlock.isLarge(anchor.state())) {
            return LouterionBasinBlock.geometry(anchor.state()).part(false, offsetX(state), state.getValue(OFFSET_Y), offsetZ(state));
        }
        return FountainBasinBlock.collisionPartShape(
                world,
                anchor.pos(),
                anchor.state(),
                offsetX(state),
                state.getValue(OFFSET_Y),
                offsetZ(state)
        );
    }

    @Override
    public VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return Shapes.empty();
    }

    // Lighting runs off-thread. Vanilla's default transparency query asks for
    // the outline, which would synchronously load the anchor's chunk while that
    // chunk is waiting for lighting. Invisible interaction cells never occlude.
    @Override
    public int getLightBlock(BlockState state, BlockGetter world, BlockPos pos) {
        return 0;
    }

    @Override
    public boolean propagatesSkylightDown(BlockState state, BlockGetter world, BlockPos pos) {
        return true;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader world, BlockPos pos, BlockState state) {
        Anchor anchor = resolveAnchor(world, pos, state);
        return anchor == null
                ? ItemStack.EMPTY
                : anchor.state().getBlock().getCloneItemStack(world, anchor.pos(), anchor.state());
    }

    // Keep the hit in its real cell until vanilla validates reach. The anchor
    // stores contained bowl water. Only the raised base's open edge cells carry
    // ordinary surrounding water; upper interaction cells remain fluid-free.
    @Override
    public boolean canPlaceLiquid(Player player, BlockGetter world, BlockPos pos, BlockState state, Fluid fluid) {
        Anchor anchor = resolveAnchor(world, pos, state);
        return anchor != null && ((SimpleWaterloggedBlock) anchor.state().getBlock())
                .canPlaceLiquid(player, world, anchor.pos(), anchor.state(), fluid);
    }

    @Override
    public boolean placeLiquid(LevelAccessor world, BlockPos pos, BlockState state, FluidState fluid) {
        Anchor anchor = resolveAnchor(world, pos, state);
        return anchor != null && ((SimpleWaterloggedBlock) anchor.state().getBlock())
                .placeLiquid(world, anchor.pos(), anchor.state(), fluid);
    }

    @Override
    public ItemStack pickupBlock(Player player, LevelAccessor world, BlockPos pos, BlockState state) {
        Anchor anchor = resolveAnchor(world, pos, state);
        return anchor == null ? ItemStack.EMPTY
                : ((SimpleWaterloggedBlock) anchor.state().getBlock())
                        .pickupBlock(player, world, anchor.pos(), anchor.state());
    }

    @Override
    public ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack usedStack, BlockState state,
                              Level world,
                              BlockPos pos,
                              Player player,
                              InteractionHand hand,
                              BlockHitResult hit) {
        Anchor anchor = resolveAnchor(world, pos, state);
        if (anchor == null) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        return anchor.state().useItemOn(
                usedStack,
                world,
                player,
                hand,
                hit.withPosition(anchor.pos())
        );
    }

    @Override
    public float getDestroyProgress(BlockState state, Player player, BlockGetter world, BlockPos pos) {
        Anchor anchor = resolveAnchor(world, pos, state);
        if (anchor != null && LouterionBasinBlock.isLarge(anchor.state())) {
            return anchor.state().getDestroyProgress(player, world, anchor.pos());
        }
        return super.getDestroyProgress(state, player, world, pos);
    }

    @Override
    public BlockState playerWillDestroy(Level world, BlockPos pos, BlockState state, Player player) {
        if (!world.isClientSide) {
            Anchor anchor = resolveAnchor(world, pos, state);
            if (anchor != null) {
                world.destroyBlock(anchor.pos(), !player.isCreative(), player);
            }
        }
        return super.playerWillDestroy(world, pos, state, player);
    }

    public static BlockPos resolveAnchorPos(BlockGetter world, BlockPos partPos, BlockState partState) {
        Anchor anchor = resolveAnchor(world, partPos, partState);
        return anchor == null ? null : anchor.pos();
    }

    @Override public boolean canBeReplaced(BlockState state, BlockPlaceContext context) {
        return TallDecorPlacement.placingIntoHelper(context)
                || resolveAnchorPos(context.getLevel(), context.getClickedPos(), state) == null;
    }

    public static boolean isOwnedBy(BlockState partState,
                                    BlockPos partPos,
                                    BlockPos expectedAnchorPos) {
        if (!(partState.getBlock() instanceof FountainBasinPartBlock)) {
            return false;
        }
        return anchorPos(partPos, partState).equals(expectedAnchorPos);
    }

    private static Anchor resolveAnchor(BlockGetter world, BlockPos partPos, BlockState partState) {
        if (!(partState.getBlock() instanceof FountainBasinPartBlock)) {
            return null;
        }
        BlockPos anchorPos = anchorPos(partPos, partState);
        boolean louterionPart = partState.getValue(LOUTERION);
        if (world instanceof LevelReader view && !view.hasChunkAt(anchorPos)) return null;
        BlockState anchorState = world.getBlockState(anchorPos);
        boolean valid = louterionPart
                ? LouterionBasinBlock.isLarge(anchorState)
                    && !LouterionBasinBlock.geometry(anchorState).part(true, offsetX(partState), partState.getValue(OFFSET_Y), offsetZ(partState)).isEmpty()
                : anchorState.getBlock() instanceof FountainBasinBlock
                    && !FountainBasinBlock.outlinePartShape(world, anchorPos, anchorState,
                    offsetX(partState), partState.getValue(OFFSET_Y), offsetZ(partState)).isEmpty();
        return valid ? new Anchor(anchorPos, anchorState) : null;
    }

    static BlockPos anchorPos(BlockPos partPos, BlockState state) {
        return partPos.offset(
                -offsetX(state),
                -state.getValue(OFFSET_Y),
                -offsetZ(state)
        );
    }

    private static int offsetX(BlockState state) {
        return state.getValue(OFFSET_X) - HORIZONTAL_OFFSET_BIAS;
    }

    private static int offsetZ(BlockState state) {
        return state.getValue(OFFSET_Z) - HORIZONTAL_OFFSET_BIAS;
    }

    private static BlockState withHorizontalOffset(BlockState state, int offsetX, int offsetZ) {
        return state
                .setValue(OFFSET_X, offsetX + HORIZONTAL_OFFSET_BIAS)
                .setValue(OFFSET_Z, offsetZ + HORIZONTAL_OFFSET_BIAS);
    }

    private record Anchor(BlockPos pos, BlockState state) {
    }
}
