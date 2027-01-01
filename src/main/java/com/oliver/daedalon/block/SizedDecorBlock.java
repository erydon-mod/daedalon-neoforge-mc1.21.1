package com.oliver.daedalon.block;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import com.oliver.daedalon.registry.ModBlocks;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;

/** A ground-anchored obelisk with Small, Medium and Large heights of two, three and five blocks. */
public final class SizedDecorBlock extends Block {
    public static final EnumProperty<Size> SIZE = new EnumProperty<>("size", Size.class, java.util.List.of(Size.values())) {
        @Override public java.util.Optional<Size> getValue(String name) {
            // The unpublished four-size review build used this value for the same five-block model.
            return super.getValue("extra_large".equals(name) ? "large" : name);
        }
    };
    public static final BooleanProperty OFFSET = BooleanProperty.create("offset");
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape[] SHAPES = createShapes();
    private static final VoxelShape[][] OFFSET_SHAPES = createOffsetShapes();

    public SizedDecorBlock(Properties settings) {
        super(settings);
        registerDefaultState(getStateDefinition().any().setValue(SIZE, Size.MEDIUM)
                .setValue(OFFSET, false).setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(SIZE, OFFSET, FACING); }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return collisionShape(state);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return collisionShape(state);
    }

    @Override public VoxelShape getInteractionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return collisionShape(state);
    }

    private static VoxelShape collisionShape(BlockState state) {
        return state.getValue(SIZE) == Size.LARGE ? ObeliskPartsGeometry.collision(state, 0, 0, 0) : fullShape(state);
    }

    @Override
    public VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) { return Shapes.empty(); }

    @Override
    public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState candidate = defaultBlockState().setValue(FACING, context.getHorizontalDirection());
        var properties = context.getItemInHand().get(DataComponents.BLOCK_STATE);
        if (properties != null) {
            candidate = candidate.setValue(SIZE, java.util.Optional.ofNullable(properties.get(SIZE)).orElse(Size.MEDIUM))
                    .setValue(OFFSET, java.util.Optional.ofNullable(properties.get(OFFSET)).orElse(false))
                    .setValue(FACING, java.util.Optional.ofNullable(properties.get(FACING)).orElse(candidate.getValue(FACING)));
        }
        return canChangeSize(context.getLevel(), context.getClickedPos(), candidate) ? candidate : null;
    }

    @Override public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override public BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    /** Small and Medium have one owner cell. Check the five-block model against the world limits. */
    public static boolean canChangeSize(LevelAccessor world, BlockPos anchor, BlockState state) {
        if (state.getValue(SIZE) != Size.LARGE) return true;
        for (BlockPos offset : ObeliskPartsGeometry.offsets(state)) {
            BlockPos part = anchor.offset(offset);
            if (world.isOutsideBuildHeight(part) || !world.getWorldBorder().isWithinBounds(part)) return false;
        }
        return true;
    }

    @Override public void onPlace(BlockState state, Level world, BlockPos pos, BlockState previous, boolean notify) {
        super.onPlace(state, world, pos, previous, notify);
        if (!world.isClientSide && !previous.is(this) && state.getValue(SIZE) == Size.LARGE) syncParts(world, pos, state);
    }

    @Override public void onRemove(BlockState state, Level world, BlockPos pos, BlockState next, boolean moved) {
        if (!world.isClientSide && (state.getValue(SIZE) == Size.LARGE
                || next.getBlock() instanceof SizedDecorBlock && next.getValue(SIZE) == Size.LARGE)) {
            if (next.getBlock() instanceof SizedDecorBlock) syncParts(world, pos, next);
            else if (state.getValue(SIZE) == Size.LARGE) clearParts(world, pos);
        }
        super.onRemove(state, world, pos, next, moved);
    }

    private static void syncParts(Level world, BlockPos anchor, BlockState state) {
        if (state.getValue(SIZE) != Size.LARGE) {
            clearParts(world, anchor);
            return;
        }
        if (!canChangeSize(world, anchor, state)) return;
        // Remove only cells owned by this anchor which the new footprint no longer needs.
        // Owner resolution checks the new footprint, so removing an old part cannot break the monument.
        for (BlockPos offset : ObeliskPartsGeometry.offsets()) {
            if (offset.equals(BlockPos.ZERO) || ObeliskPartsGeometry.contains(state, offset)) continue;
            restoreOwnedCell(world, anchor.offset(offset), anchor);
        }
        for (BlockPos offset : ObeliskPartsGeometry.offsets(state)) {
            if (offset.equals(BlockPos.ZERO)) continue;
            BlockPos pos = anchor.offset(offset);
            BlockState existing = world.getBlockState(pos);
            boolean allowsWater = ObeliskPartsGeometry.allowsWater(state, offset.getX(), offset.getY(), offset.getZ());
            if (ObeliskPartBlock.isOwnedBy(existing, pos, anchor)) {
                // Moving back out of an alcove can fill a previously partial
                // helper cell. Retain edge water, but never waterlog a full cell.
                if (existing.getValue(ObeliskPartBlock.WATERLOGGED) && !allowsWater) {
                    world.setBlock(pos, existing.setValue(ObeliskPartBlock.WATERLOGGED, false), Block.UPDATE_ALL);
                }
                continue;
            }
            boolean wet = allowsWater && existing.is(Blocks.WATER) && existing.getFluidState().isSource();
            if (!existing.isAir() && !wet && !ObeliskPartBlock.isOrphaned(world, pos, existing)) continue;
            world.setBlock(pos, ModBlocks.obeliskosPart().stateForOffset(offset)
                    .setValue(ObeliskPartBlock.WATERLOGGED, wet), Block.UPDATE_ALL);
        }
    }

    private static void clearParts(Level world, BlockPos anchor) {
        for (BlockPos offset : ObeliskPartsGeometry.offsets()) {
            if (offset.equals(BlockPos.ZERO)) continue;
            BlockPos pos = anchor.offset(offset);
            restoreOwnedCell(world, pos, anchor);
        }
    }

    private static void restoreOwnedCell(Level world, BlockPos pos, BlockPos anchor) {
        BlockState current = world.getBlockState(pos);
        if (ObeliskPartBlock.isOwnedBy(current, pos, anchor)) {
            world.setBlock(pos, current.getValue(ObeliskPartBlock.WATERLOGGED)
                    ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    public static VoxelShape fullShape(Size size) { return SHAPES[size.ordinal()]; }

    public static VoxelShape fullShape(BlockState state) {
        return state.getValue(OFFSET) ? OFFSET_SHAPES[state.getValue(SIZE).ordinal()]
                [DecorShapeTransforms.horizontalIndex(state.getValue(FACING))] : fullShape(state.getValue(SIZE));
    }

    private static VoxelShape[][] createOffsetShapes() {
        VoxelShape[][] result = new VoxelShape[Size.values().length][4];
        for (Size size : Size.values()) for (Direction facing : Direction.Plane.HORIZONTAL) {
            result[size.ordinal()][DecorShapeTransforms.horizontalIndex(facing)] = fullShape(size).move(
                    facing.getStepX() * (double) DecorShapeTransforms.OFFSET_DISTANCE,
                    DecorShapeTransforms.OFFSET_BASE_Y,
                    facing.getStepZ() * (double) DecorShapeTransforms.OFFSET_DISTANCE);
        }
        return result;
    }

    private static VoxelShape[] createShapes() {
        VoxelShape[] result = new VoxelShape[Size.values().length];
        for (Size size : Size.values()) {
            double scale = size == Size.LARGE ? 5.0 / 3.0 : size == Size.SMALL ? 2.0 / 3.0 : 1.0;
            result[size.ordinal()] = MeshVoxelShapes.pose("monument_obeliskos", 0,
                    scale, scale, scale, .5, 0, .5);
        }
        return result;
    }

    public enum Size implements StringRepresentable {
        SMALL("small", 2.0F / 3.0F),
        MEDIUM("medium", 1.0F),
        LARGE("large", 5.0F / 3.0F);
        private final String name;
        private final float scale;
        Size(String name, float scale) { this.name = name; this.scale = scale; }
        public float scale() { return scale; }
        @Override public String getSerializedName() { return name; }
        @Override public String toString() { return name; }
    }
}
