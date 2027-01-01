package com.oliver.daedalon.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;

/** One static furniture block; width chooses a shared, pre-sized OBJ mesh. */
public class BenchBlock extends Block {
    public static final IntegerProperty WIDTH = IntegerProperty.create("width", 2, 4);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final int DEFAULT_WIDTH = 3;
    private final String[] meshByWidth;
    private final VoxelShape[][] suppliedShapes;

    protected int turns(BlockState state) {
        return rotationStepsFromSouth(state.getValue(FACING)) * 2;
    }

    protected VoxelShape shape(BlockState state) {
        if (suppliedShapes != null) return suppliedShapes[state.getValue(WIDTH)-2][DecorShapeTransforms.horizontalIndex(state.getValue(FACING))];
        return MeshVoxelShapes.pose(meshByWidth[state.getValue(WIDTH) - 2], turns(state), 1, 1, 1, .5, 0, .5);
    }

    protected BenchBlock(Properties settings, String mesh) {
        this(settings, new String[]{mesh + "_2m", mesh + "_3m", mesh + "_4m"}, null);
    }

    /** Retain the published constructor for furniture subclasses that supply their own geometry. */
    protected BenchBlock(Properties settings, VoxelShape[][] shapes) {
        this(settings, null, shapes);
    }

    private BenchBlock(Properties settings, String[] meshes, VoxelShape[][] shapes) {
        super(settings);
        meshByWidth = meshes;
        suppliedShapes = shapes;
        registerDefaultState(getStateDefinition().any()
                .setValue(WIDTH, DEFAULT_WIDTH).setValue(FACING, Direction.SOUTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(WIDTH, FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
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
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return shape(state);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return shape(state);
    }

    @Override
    public VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return Shapes.empty();
    }

    public static int rotationStepsFromSouth(Direction facing) {
        return Math.floorMod(DecorShapeTransforms.horizontalIndex(facing) - 2, 4);
    }

    protected static VoxelShape[][] createShapes(double[][][] boxesByWidth) {
        VoxelShape[][] shapes = new VoxelShape[3][4];
        for (int width = 2; width <= 4; width++) {
            VoxelShape south = Shapes.empty();
            for (double[] box : boxesByWidth[width - 2]) {
                south = Shapes.or(south, Shapes.box(
                        0.5 + box[0], box[1], 0.5 + box[2],
                        0.5 + box[3], box[4], 0.5 + box[5]));
            }
            south = south.optimize();
            for (Direction facing : new Direction[]{Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
                VoxelShape rotated = south;
                for (int step = 0; step < rotationStepsFromSouth(facing); step++) {
                    final VoxelShape[] next = {Shapes.empty()};
                    rotated.forAllBoxes((x0, y0, z0, x1, y1, z1) ->
                            next[0] = Shapes.or(next[0], Shapes.box(
                                    1.0 - z1, y0, x0, 1.0 - z0, y1, x1)));
                    rotated = next[0];
                }
                shapes[width - 2][DecorShapeTransforms.horizontalIndex(facing)] = rotated.optimize();
            }
        }
        return shapes;
    }
}
