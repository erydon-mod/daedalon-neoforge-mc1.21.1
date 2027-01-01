package com.oliver.daedalon.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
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
import org.jetbrains.annotations.Nullable;

public final class UrnBlock extends Block {
    public static final BooleanProperty OFFSET = BooleanProperty.create("offset");
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<UrnSize> SIZE =
            EnumProperty.create("size", UrnSize.class);

    private final UrnStyle style;

    public UrnBlock(Properties settings, UrnStyle style) {
        super(settings);
        this.style = style;
        registerDefaultState(getStateDefinition().any()
                .setValue(SIZE, UrnSize.MEDIUM)
                .setValue(OFFSET, false)
                .setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(SIZE, OFFSET, FACING);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(
                FACING,
                context.getHorizontalDirection()
        );
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    public VoxelShape getShape(
            BlockState state,
            BlockGetter world,
            BlockPos pos,
            CollisionContext context
    ) {
        return collisionShapeFor(style, state.getValue(SIZE), state.getValue(OFFSET), state.getValue(FACING));
    }

    @Override
    public VoxelShape getInteractionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return collisionShapeFor(style, state.getValue(SIZE), state.getValue(OFFSET), state.getValue(FACING));
    }

    @Override
    public VoxelShape getCollisionShape(
            BlockState state,
            BlockGetter world,
            BlockPos pos,
            CollisionContext context
    ) {
        return collisionShapeFor(style, state.getValue(SIZE), state.getValue(OFFSET), state.getValue(FACING));
    }

    @Override
    public VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return Shapes.empty();
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    static VoxelShape collisionShapeFor(UrnStyle style, UrnSize size, boolean offset, Direction facing) {
        return MeshVoxelShapes.pose(style.resourceStem(), DecorShapeTransforms.horizontalIndex(facing) * 2,
                size.scale(), size.scale(), size.scale(),
                .5 + (offset ? facing.getStepX() * DecorShapeTransforms.OFFSET_DISTANCE : 0),
                offset ? DecorShapeTransforms.OFFSET_BASE_Y : 0,
                .5 + (offset ? facing.getStepZ() * DecorShapeTransforms.OFFSET_DISTANCE : 0));
    }

    public enum UrnStyle {
        KONCHE("konche", "Konche"),
        DIOTA("diota", "Diota"),
        KYLIX("kylix", "Kylix"),
        KALYX("kalyx", "Kalyx"),
        AMPHORA("amphora", "Amphora"),
        LEKYTHOS("lekythos", "Lekythos"),
        PELIKE("pelike", "Pelike"),
        PITHOS("pithos", "Pithos"),
        RHABDOS("rhabdos", "Rhabdos"),
        SALPINX("salpinx", "Salpinx"),
        STAMNOS("stamnos", "Stamnos");

        private final String shapeId;
        private final String displayName;
        private final String resourceStem;

        UrnStyle(String shapeId, String displayName) {
            this.shapeId = shapeId;
            this.displayName = displayName;
            this.resourceStem = "urn_" + shapeId;
        }

        public String shapeId() {
            return shapeId;
        }

        public String displayName() {
            return displayName;
        }

        public String resourceStem() {
            return resourceStem;
        }

        public static UrnStyle fromId(String shapeId) {
            for (UrnStyle style : values()) {
                if (style.shapeId.equals(shapeId)
                        || style.resourceStem.equals(shapeId)) {
                    return style;
                }
            }
            throw new IllegalArgumentException("Unknown urn style: " + shapeId);
        }
    }

    public enum UrnSize implements StringRepresentable {
        SMALL("small", 0.6156F),
        MEDIUM("medium", 1.0F),
        LARGE("large", 1.3844F);

        private final String serializedName;
        private final float scale;

        UrnSize(String serializedName, float scale) {
            this.serializedName = serializedName;
            this.scale = scale;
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
