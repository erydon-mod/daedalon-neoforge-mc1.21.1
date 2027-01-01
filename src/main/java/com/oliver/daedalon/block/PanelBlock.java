package com.oliver.daedalon.block;

import net.minecraft.world.level.block.Block;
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

/** One complete carved panel, anchored to a wall or the underside of a ceiling. */
public final class PanelBlock extends Block {
    public static final EnumProperty<Size> SIZE=EnumProperty.create("size",Size.class);
    public static final DirectionProperty FACING=BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty CEILING=BooleanProperty.create("ceiling");
    /** Original Gothic envelope, retained for callers using the published profile. */
    public static final double DEPTH=0.091;
    private static final Transform[][][] TRANSFORMS=new Transform[2][3][4];
    static {
        for (int ceiling=0;ceiling<2;ceiling++) for (Size size:Size.values()) for (Direction facing:Direction.Plane.HORIZONTAL) {
            int index=DecorShapeTransforms.horizontalIndex(facing);
            Transform transform=new Transform(size.metres,ceiling==1,BenchBlock.rotationStepsFromSouth(facing));
            TRANSFORMS[ceiling][size.ordinal()][index]=transform;
        }
    }
    private final Style style;

    public PanelBlock(Properties settings) {
        this(settings,Style.GOTHIC);
    }
    public PanelBlock(Properties settings,Style style) {
        super(settings);
        this.style=java.util.Objects.requireNonNull(style);
        registerDefaultState(getStateDefinition().any().setValue(SIZE,Size.SMALL).setValue(FACING,Direction.SOUTH).setValue(CEILING,false));
    }
    public Style style() { return style; }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) { builder.add(SIZE,FACING,CEILING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction facing=context.getClickedFace().getAxis().isHorizontal()
                ? context.getClickedFace() : context.getHorizontalDirection().getOpposite();
        return defaultBlockState().setValue(FACING,facing).setValue(CEILING,context.getClickedFace()==Direction.DOWN);
    }
    @Override public BlockState rotate(BlockState state,Rotation rotation) { return state.setValue(FACING,rotation.rotate(state.getValue(FACING))); }
    @Override public BlockState mirror(BlockState state,Mirror mirror) { return rotate(state,mirror.getRotation(state.getValue(FACING))); }
    public Transform transform(BlockState state) { return TRANSFORMS[state.getValue(CEILING)?1:0][state.getValue(SIZE).ordinal()][DecorShapeTransforms.horizontalIndex(state.getValue(FACING))]; }
    @Override public VoxelShape getShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext context) {
        Transform t = transform(state);
        return MeshVoxelShapes.pose(style.meshName(), t.steps() * 2, t.ceiling(), t.size(), t.size(), t.size(),
                t.x(.5F, 0, .5F), t.y(.5F, 0, .5F), t.z(.5F, 0, .5F));
    }
    @Override public VoxelShape getCollisionShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext context) { return getShape(state,world,pos,context); }
    @Override public VoxelShape getOcclusionShape(BlockState state,BlockGetter world,BlockPos pos) { return Shapes.empty(); }

    /** One measured collision profile per shared OBJ, independent of material. */
    public enum Style {
        GOTHIC("gothic_wall_panel","gothic_panel",DEPTH),
        CORINTHIAN("corinthian_wall_panel","corinthian_panel",0.088),
        BYZANTINE("byzantine_wall_panel","byzantine_panel",0.075),
        GEORGIAN("georgian_wall_panel","georgian_panel",0.055),
        RENAISSANCE("renaissance_wall_panel","renaissance_panel",0.089);

        private final String id,meshName;
        private final double depth;
        Style(String id,String meshName,double depth) {
            this.id=id;this.meshName=meshName;this.depth=depth;
        }
        public String id() { return id; }
        public String meshName() { return meshName; }
        public double depth() { return depth; }
    }

    public enum Size implements StringRepresentable {
        SMALL("small",1),MEDIUM("medium",2),LARGE("large",3);
        private final String id;
        public final int metres;
        Size(String id,int metres) { this.id=id;this.metres=metres; }
        @Override public String getSerializedName() { return id; }
    }

    /** Same mapping for cached selection/collision and the shared rendered mesh.
     * The surface centre stays fixed while the backing remains flush with its support. */
    public record Transform(int size,boolean ceiling,int steps) {
        public float x(float x,float y,float z) {
            float u=.5F+(x-.5F)*size,w=ceiling?.5F+(y-.5F)*size:z*size;
            return switch (steps) { case 0 -> u;case 1 -> 1-w;case 2 -> 1-u;default -> w; };
        }
        public float y(float x,float y,float z) { return ceiling?1-z*size:.5F+(y-.5F)*size; }
        public float z(float x,float y,float z) {
            float u=.5F+(x-.5F)*size,w=ceiling?.5F+(y-.5F)*size:z*size;
            return switch (steps) { case 0 -> w;case 1 -> u;case 2 -> 1-w;default -> 1-u; };
        }
        public float normalX(float x,float y,float z) {
            float w=ceiling?y:z;
            return switch (steps) { case 0 -> x;case 1 -> -w;case 2 -> -x;default -> w; };
        }
        public float normalY(float x,float y,float z) { return ceiling?-z:y; }
        public float normalZ(float x,float y,float z) {
            float w=ceiling?y:z;
            return switch (steps) { case 0 -> w;case 1 -> x;case 2 -> -w;default -> -x; };
        }
        public Direction direction(Direction face) {
            return Direction.fromDelta((int)normalX(face.getStepX(),face.getStepY(),face.getStepZ()),
                    (int)normalY(face.getStepX(),face.getStepY(),face.getStepZ()),
                    (int)normalZ(face.getStepX(),face.getStepY(),face.getStepZ()));
        }
    }
}
