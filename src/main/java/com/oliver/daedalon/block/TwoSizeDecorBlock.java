package com.oliver.daedalon.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.Items;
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

/** Ground-anchored decor available at one and two blocks high. */
public class TwoSizeDecorBlock extends Block {
    public static final EnumProperty<Size> SIZE = EnumProperty.create("size", Size.class);
    public static final BooleanProperty OFFSET = BooleanProperty.create("offset");
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    private final Profile profile;
    private final boolean movable;

    protected TwoSizeDecorBlock(Properties settings, Profile profile) {
        this(settings, profile, false);
    }

    protected TwoSizeDecorBlock(Properties settings, Profile profile, boolean movable) {
        super(settings);
        this.profile = profile;
        this.movable = movable;
        BlockState defaultState = getStateDefinition().any().setValue(SIZE, Size.SMALL);
        if (movable) {
            defaultState = defaultState.setValue(OFFSET, false).setValue(FACING, Direction.NORTH);
        }
        registerDefaultState(defaultState);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SIZE);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        if (!movable) {
            return super.getStateForPlacement(context);
        }
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection());
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return movable ? state.setValue(FACING, rotation.rotate(state.getValue(FACING))) : state;
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return movable ? rotate(state, mirror.getRotation(state.getValue(FACING))) : state;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        if (!movable) {
            return profile.shapes[state.getValue(SIZE).ordinal()][0][0];
        }
        int offsetIndex = state.getValue(OFFSET) ? 1 : 0;
        VoxelShape outline = profile.shapes[state.getValue(SIZE).ordinal()][offsetIndex]
                [DecorShapeTransforms.horizontalIndex(state.getValue(FACING))];
        if (!state.getValue(OFFSET)) {
            return outline;
        }
        VoxelShape target = context.isHoldingItem(Items.DEBUG_STICK)
                ? DecorShapeTransforms.DEBUG_EDIT_TARGET
                : DecorShapeTransforms.TARGET_POST;
        return Shapes.or(outline, target).optimize();
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        if (!movable) {
            return profile.shapes[state.getValue(SIZE).ordinal()][0][0];
        }
        return profile.shapes[state.getValue(SIZE).ordinal()][state.getValue(OFFSET) ? 1 : 0]
                [DecorShapeTransforms.horizontalIndex(state.getValue(FACING))];
    }

    @Override
    public VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return Shapes.empty();
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    public static Profile createProfile(double width, double height, double depth) {
        return new Profile(width, height, depth);
    }

    public final boolean supportsOffsetAndFacing() {
        return movable;
    }

    public enum Size implements StringRepresentable {
        // Geometry is baked at the largest supported size. Keeping runtime
        // factors at or below one also keeps projected UVs inside their atlas
        // sprite, so the two-block state cannot sample a neighbouring texture.
        SMALL("small", 0.5F), LARGE("large", 1.0F);

        private final String name;
        private final float scale;

        Size(String name, float scale) {
            this.name = name;
            this.scale = scale;
        }

        public float scale() {
            return scale;
        }

        @Override
        public String getSerializedName() {
            return name;
        }

        @Override
        public String toString() {
            return name;
        }
    }

    public static final class Profile {
        private final VoxelShape[][][] shapes;

        private Profile(double width, double height, double depth) {
            if (!(width > 0.0) || !(height > 0.0) || !(depth > 0.0)) {
                throw new IllegalArgumentException("Two-size decor dimensions must be positive");
            }
            double sourceScale = 1.0 / Size.SMALL.scale();
            this.shapes = new VoxelShape[Size.values().length][2][4];
            for (Size size : Size.values()) {
                double scale = sourceScale * size.scale();
                VoxelShape centred = Shapes.box(
                        0.5 - width * scale * 0.5,
                        0.0,
                        0.5 - depth * scale * 0.5,
                        0.5 + width * scale * 0.5,
                        height * scale,
                        0.5 + depth * scale * 0.5
                );
                for (Direction facing : new Direction[]{Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
                    int facingIndex = DecorShapeTransforms.horizontalIndex(facing);
                    for (int offsetIndex = 0; offsetIndex < 2; offsetIndex++) {
                        boolean offset = offsetIndex == 1;
                        shapes[size.ordinal()][offsetIndex][facingIndex] =
                                DecorShapeTransforms.transformFromNorth(
                                        centred,
                                        1.0,
                                        offset ? DecorShapeTransforms.OFFSET_DISTANCE : 0.0,
                                        offset ? DecorShapeTransforms.OFFSET_BASE_Y : 0.0,
                                        facing
                                );
                    }
                }
            }
        }
    }
}
