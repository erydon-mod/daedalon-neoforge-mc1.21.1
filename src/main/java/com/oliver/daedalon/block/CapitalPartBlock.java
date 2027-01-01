package com.oliver.daedalon.block;

import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;

/** Invisible selection and collision cells belonging to a double capital. */
public final class CapitalPartBlock extends Block {
    public static final IntegerProperty X = IntegerProperty.create("offset_x", 0, 1);
    public static final IntegerProperty Y = IntegerProperty.create("offset_y", 0, 1);
    public static final IntegerProperty Z = IntegerProperty.create("offset_z", 0, 1);

    public CapitalPartBlock(Properties settings) { super(settings.dynamicShape().noTerrainParticles()); }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(X, Y, Z);
    }

    public BlockState stateForOffset(int x, int y, int z) {
        return defaultBlockState().setValue(X, x).setValue(Y, y).setValue(Z, z);
    }

    @Override public BlockState rotate(BlockState state, Rotation rotation) {
        int x = state.getValue(X), z = state.getValue(Z);
        return switch (rotation) {
            case CLOCKWISE_90 -> state.setValue(X, 1 - z).setValue(Z, x);
            case CLOCKWISE_180 -> state.setValue(X, 1 - x).setValue(Z, 1 - z);
            case COUNTERCLOCKWISE_90 -> state.setValue(X, z).setValue(Z, 1 - x);
            default -> state;
        };
    }

    @Override public BlockState mirror(BlockState state, Mirror mirror) {
        return switch (mirror) {
            case LEFT_RIGHT -> state.setValue(Z, 1 - state.getValue(Z));
            case FRONT_BACK -> state.setValue(X, 1 - state.getValue(X));
            default -> state;
        };
    }

    public static BlockPos anchorPos(BlockPos pos, BlockState state) {
        return pos.offset(-state.getValue(X), -state.getValue(Y), -state.getValue(Z));
    }

    /** Recover helper offsets changed by older debug sticks without borrowing a neighbouring assembly. */
    public static BlockPos resolveAnchorPos(BlockGetter world, BlockPos pos, BlockState state) {
        BlockPos expected = anchorPos(pos, state);
        BlockState expectedState=world.getBlockState(expected);
        if (expectedState.getBlock() instanceof CapitalBlock && expectedState.getValue(CapitalBlock.SIZE)==CapitalBlock.Size.DOUBLE) return expected;
        BlockPos found = null;
        for (int y=0;y<2;y++) for (int x=0;x<2;x++) for (int z=0;z<2;z++) {
            BlockPos candidate=pos.offset(-x,-y,-z);
            if (!candidate.equals(expected) && isCompleteCapital(world,candidate)) {
                if (found!=null) return null;
                found=candidate;
            }
        }
        return found;
    }

    private static boolean isCompleteCapital(BlockGetter world, BlockPos anchor) {
        BlockState state=world.getBlockState(anchor);
        if (!(state.getBlock() instanceof CapitalBlock) || state.getValue(CapitalBlock.SIZE)!=CapitalBlock.Size.DOUBLE) return false;
        for (int y=0;y<2;y++) for (int x=0;x<2;x++) for (int z=0;z<2;z++)
            if (x+y+z>0 && !(world.getBlockState(anchor.offset(x,y,z)).getBlock() instanceof CapitalPartBlock)) return false;
        return true;
    }

    public static void repairOffsets(net.minecraft.world.level.LevelAccessor world,BlockPos anchor) {
        for (int y=0;y<2;y++) for (int x=0;x<2;x++) for (int z=0;z<2;z++) {
            if (x+y+z==0) continue;
            BlockPos pos=anchor.offset(x,y,z);
            BlockState part=world.getBlockState(pos);
            if (part.getBlock() instanceof CapitalPartBlock && anchor.equals(resolveAnchorPos(world, pos, part))) {
                BlockState corrected=part.setValue(X,x).setValue(Y,y).setValue(Z,z);
                if (corrected!=part) world.setBlock(pos,corrected,Block.UPDATE_CLIENTS);
            }
        }
    }

    public static boolean isOwnedBy(BlockState state, BlockPos pos, BlockPos anchor) {
        return state.getBlock() instanceof CapitalPartBlock && anchorPos(pos, state).equals(anchor);
    }

    @Override public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        BlockPos anchor = resolveAnchorPos(world, pos, state);
        if (anchor==null) return Shapes.empty();
        BlockState anchorState = world.getBlockState(anchor);
        return anchorState.getBlock() instanceof CapitalBlock capital
                && anchorState.getValue(CapitalBlock.SIZE) == CapitalBlock.Size.DOUBLE
                ? capital.shapeForCell(anchorState, pos.getX()-anchor.getX(),pos.getY()-anchor.getY(),pos.getZ()-anchor.getZ())
                : Shapes.empty();
    }

    @Override public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return getShape(state, world, pos, context);
    }

    @Override public boolean canBeReplaced(BlockState state, BlockPlaceContext context) {
        return TallDecorPlacement.placingIntoHelper(context)
                || getShape(state, context.getLevel(), context.getClickedPos(), CollisionContext.empty()).isEmpty();
    }

    @Override public VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) { return Shapes.empty(); }
    @Override public int getLightBlock(BlockState state, BlockGetter world, BlockPos pos) { return 0; }
    @Override public boolean propagatesSkylightDown(BlockState state, BlockGetter world, BlockPos pos) { return true; }
    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }

    @Override public BlockState updateShape(BlockState state, Direction direction, BlockState neighbour,
            LevelAccessor world, BlockPos pos, BlockPos neighbourPos) {
        if (direction == Direction.DOWN && state.getValue(Y) == 0) {
            BlockPos anchor = resolveAnchorPos(world, pos, state);
            if (anchor != null) CapitalBlock.refreshSupport(world, anchor, world.getBlockState(anchor));
        }
        return state;
    }

    @Override public ItemStack getCloneItemStack(LevelReader world, BlockPos pos, BlockState state) {
        BlockPos anchorPos=resolveAnchorPos(world,pos,state);
        BlockState anchor=anchorPos==null ? null : world.getBlockState(anchorPos);
        return anchor!=null && anchor.getBlock() instanceof CapitalBlock ? anchor.getBlock().asItem().getDefaultInstance() : ItemStack.EMPTY;
    }

    @Override public ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack usedStack, BlockState state, Level world, BlockPos pos,
                                        Player player, InteractionHand hand, BlockHitResult hit) {
        BlockPos anchor = resolveAnchorPos(world, pos, state);
        if (anchor==null) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!world.isClientSide) repairOffsets(world,anchor);
        BlockState anchorState = world.getBlockState(anchor);
        return anchorState.getBlock() instanceof CapitalBlock capital
                && anchorState.getValue(CapitalBlock.SIZE) == CapitalBlock.Size.DOUBLE
                ? capital.useItemOn(usedStack, anchorState, world, anchor, player, hand, hit.withPosition(anchor))
                : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override public BlockState playerWillDestroy(Level world, BlockPos pos, BlockState state, Player player) {
        if (!world.isClientSide) {
            BlockPos anchor = resolveAnchorPos(world, pos, state);
            if (anchor==null) { return super.playerWillDestroy(world,pos,state,player); }
            repairOffsets(world,anchor);
            BlockState anchorState = world.getBlockState(anchor);
            if (anchorState.getBlock() instanceof CapitalBlock
                    && anchorState.getValue(CapitalBlock.SIZE) == CapitalBlock.Size.DOUBLE) {
                world.destroyBlock(anchor, !player.isCreative(), player);
            }
        }
        return super.playerWillDestroy(world, pos, state, player);
    }
}
