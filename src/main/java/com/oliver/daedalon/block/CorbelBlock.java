package com.oliver.daedalon.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.StateDefinition;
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

/** A wall-facing architectural corbel whose top remains fixed at Y=16. */
public final class CorbelBlock extends Block {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<CorbelSize> SIZE =
            EnumProperty.create("size", CorbelSize.class);
    public static final float SOURCE_TOP_Y = 3.0F;
    public static final float TOP_ANCHOR_Y = 1.0F;
    public static final float LARGE_WIDTH_IN_BLOCKS = 1.0F;

    private static final Direction[] HORIZONTAL_DIRECTIONS = {
            Direction.NORTH,
            Direction.EAST,
            Direction.SOUTH,
            Direction.WEST
    };

    private final Style style;

    public CorbelBlock(Properties settings, Style style) {
        super(settings);
        this.style = style;
        registerDefaultState(getStateDefinition().any()
                .setValue(SIZE, CorbelSize.MEDIUM)
                .setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SIZE, FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(
                FACING,
                context.getHorizontalDirection().getOpposite()
        );
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public VoxelShape getShape(
            BlockState state,
            BlockGetter world,
            BlockPos pos,
            CollisionContext context
    ) {
        CorbelSize size = state.getValue(SIZE);
        int turns = rotationStepsFromSouth(state.getValue(FACING)) * 2;
        float scale = style.modelScale(size), shift = style.wallAnchorShift(size);
        return MeshVoxelShapes.pose(style.resourceStem(), turns, scale, scale, scale,
                .5 + DecorOrientation.rotateX(0, shift, turns), TOP_ANCHOR_Y - SOURCE_TOP_Y * scale,
                .5 + DecorOrientation.rotateZ(0, shift, turns));
    }

    @Override
    public VoxelShape getCollisionShape(
            BlockState state,
            BlockGetter world,
            BlockPos pos,
            CollisionContext context
    ) {
        return getShape(state, world, pos, context);
    }

    @Override
    public VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return Shapes.empty();
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    public Style style() {
        return style;
    }

    public static int rotationStepsFromSouth(Direction facing) {
        return Math.floorMod(horizontalIndex(facing) - horizontalIndex(Direction.SOUTH), 4);
    }

    private static int horizontalIndex(Direction direction) {
        return switch (direction) {
            case NORTH -> 0;
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> throw new IllegalArgumentException(
                    "Corbel facing must be horizontal: " + direction
            );
        };
    }

    public enum Style {
        BAROQUE("baroque", "Baroque", 1.902824958, 1.308359563),
        CORINTHIAN("corinthian", "Corinthian", 1.746882920, 1.685652571),
        GEORGIAN("georgian", "Georgian", 1.321256838, 0.876921578),
        IONIC("ionic", "Ionic", 1.979330101, 0.646160985),
        RENAISSANCE("renaissance", "Renaissance", 2.273921200, 1.110684798);

        private final String styleId;
        private final String displayName;
        private final String resourceStem;
        private final double fullWidth;
        private final double fullDepth;

        Style(String styleId, String displayName, double fullWidth, double fullDepth) {
            this.styleId = styleId;
            this.displayName = displayName;
            this.resourceStem = "corbel_" + styleId;
            this.fullWidth = fullWidth;
            this.fullDepth = fullDepth;
        }

        public String styleId() {
            return styleId;
        }

        public String displayName() {
            return displayName;
        }

        public String resourceStem() {
            return resourceStem;
        }

        /**
         * Preserves the approved small and medium sizes while fitting every
         * large corbel uniformly to exactly one block of placed width.
         */
        public float modelScale(CorbelSize size) {
            return size == CorbelSize.LARGE
                    ? (float) (LARGE_WIDTH_IN_BLOCKS / fullWidth)
                    : size.scale();
        }

        /** The placed width after applying the selected corbel size. */
        public float scaledWidth(CorbelSize size) {
            return (float) (fullWidth * modelScale(size));
        }

        /** The placed height; the top remains anchored while this grows downward. */
        public float scaledHeight(CorbelSize size) {
            return SOURCE_TOP_Y * modelScale(size);
        }

        /** The placed depth after applying the selected corbel size. */
        public float scaledDepth(CorbelSize size) {
            return (float) (fullDepth * modelScale(size));
        }

        /**
         * Moves the model's centred source depth so its rear plane lands on
         * the supporting wall boundary before the facing rotation is applied.
         */
        public float wallAnchorShift(CorbelSize size) {
            return -0.5F + scaledDepth(size) * 0.5F;
        }

    }

    public enum CorbelSize implements StringRepresentable {
        SMALL("small", 1, 2.0F / 9.0F),
        MEDIUM("medium", 2, 1.0F / 3.0F),
        LARGE("large", 3, 2.0F / 3.0F);

        private final int heightInBlocks;
        private final float scale;
        private final String serializedName;

        CorbelSize(String serializedName, int heightInBlocks, float scale) {
            this.heightInBlocks = heightInBlocks;
            this.scale = scale;
            this.serializedName = serializedName;
        }

        public int heightInBlocks() {
            return heightInBlocks;
        }

        public float scale() {
            return scale;
        }

        @Override
        public String getSerializedName() {
            return serializedName;
        }

        @Override
        public String toString() {
            return serializedName;
        }
    }
}
