package com.oliver.daedalon.gametest;

import net.fabricmc.api.ModInitializer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;

/** Saved public coping state and collision contract, without requiring ERYDON on the test server. */
public final class FinialCopingFixture implements ModInitializer {
    public enum Surface implements StringRepresentable {
        FLAT,SLOPE,SHALLOW_LOWER,SHALLOW_UPPER,STEEP_LOWER,STEEP_UPPER,DIAGONAL,
        SHALLOW_BROAD_RIGHT,SHALLOW_BROAD_LEFT,SHALLOW_BROAD_WIDE_RIGHT,SHALLOW_BROAD_WIDE_LEFT,
        SHALLOW_NARROW_RIGHT,SHALLOW_NARROW_LEFT,SHALLOW_NARROW_THIN_RIGHT,SHALLOW_NARROW_THIN_LEFT,FLAT_HALF;
        @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }
    public static final EnumProperty<Surface> SURFACE=EnumProperty.create("surface",Surface.class);
    public static final BooleanProperty OFFSET=BooleanProperty.create("offset");
    public static final BooleanProperty POST=BooleanProperty.create("post");
    private enum Shape implements StringRepresentable {
        STRAIGHT,CORNER;
        @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }
    private static final EnumProperty<Shape> SHAPE=EnumProperty.create("shape",Shape.class);
    public static final java.util.Map<com.oliver.daedalon.block.FinialSupport.Profile,Block> SLOPES=new java.util.EnumMap<>(com.oliver.daedalon.block.FinialSupport.Profile.class);
    public static Block BLOCK;
    public static Block GRAND;
    public static Block LAYER;
    public static Block MULTIFACE_LAYER;
    public static final net.minecraft.world.level.block.state.properties.IntegerProperty LAYERS=net.minecraft.world.level.block.state.properties.IntegerProperty.create("layers",1,8);
    public static final BooleanProperty TOP=BooleanProperty.create("top");
    public static BlockState corner(Block block) {
        return block.defaultBlockState().setValue(SHAPE,Shape.CORNER).setValue(BlockStateProperties.HALF,net.minecraft.world.level.block.state.properties.Half.BOTTOM);
    }
    @Override public void onInitialize() {
        BLOCK=registerCoping("test_coping_georgian");
        GRAND=registerCoping("test_coping_georgian_grand");
        LAYER=Registry.register(BuiltInRegistries.BLOCK,ResourceLocation.fromNamespaceAndPath("erydon","test_layer"),new Block(Block.Properties.of().noOcclusion()) {
            { registerDefaultState(defaultBlockState().setValue(LAYERS,4).setValue(TOP,false)); }
            @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) { builder.add(LAYERS,TOP); }
            @Override public VoxelShape getShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext context) {
                return getCollisionShape(state,world,pos,context);
            }
            @Override public VoxelShape getCollisionShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext context) {
                double height=state.getValue(LAYERS)/8.0;
                return Shapes.box(0,state.getValue(TOP) ? 1-height : 0,0,1,state.getValue(TOP) ? 1 : height,1);
            }
        });
        MULTIFACE_LAYER=Registry.register(BuiltInRegistries.BLOCK,ResourceLocation.fromNamespaceAndPath("erydon","test_layer_multiface"),new Block(Block.Properties.of().noOcclusion()) {
            { registerDefaultState(defaultBlockState().setValue(LAYERS,4).setValue(BlockStateProperties.DOWN,true).setValue(BlockStateProperties.UP,false)
                    .setValue(BlockStateProperties.NORTH,false).setValue(BlockStateProperties.SOUTH,false).setValue(BlockStateProperties.EAST,false).setValue(BlockStateProperties.WEST,false)); }
            @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
                builder.add(LAYERS,BlockStateProperties.DOWN,BlockStateProperties.UP,BlockStateProperties.NORTH,BlockStateProperties.SOUTH,BlockStateProperties.EAST,BlockStateProperties.WEST);
            }
            @Override public VoxelShape getCollisionShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext context) {
                return Shapes.box(0,0,0,1,state.getValue(LAYERS)/8.0,1);
            }
            @Override public VoxelShape getShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext context) {
                return Shapes.or(getCollisionShape(state,world,pos,context),Block.box(6,0,6,10,16,10));
            }
            @Override public VoxelShape getInteractionShape(BlockState state,BlockGetter world,BlockPos pos) {
                return getShape(state,world,pos,CollisionContext.empty());
            }
        });
        for(var profile:new com.oliver.daedalon.block.FinialSupport.Profile[]{com.oliver.daedalon.block.FinialSupport.Profile.SLOPE,
                com.oliver.daedalon.block.FinialSupport.Profile.SHALLOW_LOWER,com.oliver.daedalon.block.FinialSupport.Profile.SHALLOW_UPPER,
                com.oliver.daedalon.block.FinialSupport.Profile.STEEP_LOWER,com.oliver.daedalon.block.FinialSupport.Profile.STEEP_UPPER}) {
            String suffix=profile==com.oliver.daedalon.block.FinialSupport.Profile.SLOPE ? "slope" : "slope_"+profile.getSerializedName();
            SLOPES.put(profile,Registry.register(BuiltInRegistries.BLOCK,ResourceLocation.fromNamespaceAndPath("erydon","test_"+suffix),new Block(Block.Properties.of().noOcclusion()) {
                @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
                    builder.add(BlockStateProperties.HALF,SHAPE,BlockStateProperties.HORIZONTAL_FACING);
                }
                @Override public VoxelShape getCollisionShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext context) {
                    return Shapes.empty();
                }
            }));
        }
    }
    private static Block registerCoping(String path) {
        boolean grand=path.endsWith("_grand");
        return Registry.register(BuiltInRegistries.BLOCK,ResourceLocation.fromNamespaceAndPath("erydon",path),
                new Block(Block.Properties.of().noOcclusion().dynamicShape()) {
                    private final java.util.Map<BlockState,VoxelShape> shapes=new java.util.HashMap<>();
                    { registerDefaultState(defaultBlockState().setValue(POST,false).setValue(OFFSET,false).setValue(SURFACE,Surface.FLAT)
                            .setValue(BlockStateProperties.HORIZONTAL_FACING,net.minecraft.core.Direction.EAST)); }
                    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
                        builder.add(SURFACE,OFFSET,POST,BlockStateProperties.HORIZONTAL_FACING);
                    }
                    @Override public VoxelShape getCollisionShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext context) {
                        var shape=shapes.computeIfAbsent(state,key -> copingShape(key,grand));
                        return state.getValue(POST) ? Shapes.or(shape,Shapes.box(0,.3,0,1,1,1)) : shape;
                    }
                    @Override public VoxelShape getShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext context) {
                        return getCollisionShape(state,world,pos,context);
                    }
                });
    }

    /** Matches ERYDON CopingBlock's conservative 1/32 collision sampling, including its normal extrusion. */
    private static VoxelShape copingShape(BlockState state,boolean grand) {
        var profile=com.oliver.daedalon.block.FinialSupport.Profile.find(state.getValue(SURFACE).getSerializedName(),true,grand);
        var facing=state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        double thickness=grand ? .5 : 3.6/16,overhang=grand ? 2.7/16 : .125;
        VoxelShape shape=Shapes.empty();
        if(profile.alignment!=com.oliver.daedalon.block.FinialSupport.Alignment.AXIS) {
            var alignment=profile.alignment;
            double x=.5+alignment.offsetX,z=.5+alignment.offsetZ;
            int turns=switch(facing) { case SOUTH -> 1; case WEST -> 2; case NORTH -> 3; default -> 0; };
            for(int turn=0;turn<turns;turn++) { double next=1-z; z=x; x=next; }
            double angle=alignment.yaw+turns*Math.PI/2,cos=Math.cos(angle),sin=Math.sin(angle);
            double runLength=switch(alignment) {
                case DIAGONAL -> Math.sqrt(2);
                case SHALLOW_BROAD_RIGHT,SHALLOW_BROAD_LEFT,SHALLOW_BROAD_WIDE_RIGHT,SHALLOW_BROAD_WIDE_LEFT -> 3/Math.sqrt(5);
                default -> 2.5/Math.sqrt(5);
            };
            double width=switch(alignment) {
                case DIAGONAL -> Math.sqrt(.5);
                case SHALLOW_BROAD_WIDE_RIGHT,SHALLOW_BROAD_WIDE_LEFT -> 3/Math.sqrt(5);
                case SHALLOW_NARROW_THIN_RIGHT,SHALLOW_NARROW_THIN_LEFT -> 1/Math.sqrt(5);
                default -> 2/Math.sqrt(5);
            };
            double run=runLength/2+overhang,cross=width/2+overhang;
            double radius=Math.abs(sin)*run+Math.abs(cos)*cross,step=1/32.0;
            for(int row=(int)Math.floor((z-radius)/step);row<(int)Math.ceil((z+radius)/step);row++) {
                double localZ=(row+.5)*step-z;
                double a=(-run-sin*localZ)/cos,b=(run-sin*localZ)/cos;
                double c=(-cross-cos*localZ)/-sin,d=(cross-cos*localZ)/-sin;
                double low=Math.max(Math.min(a,b),Math.min(c,d)),high=Math.min(Math.max(a,b),Math.max(c,d));
                if(low>=high) continue;
                double margin=step/2*Math.max(Math.abs(sin/cos),Math.abs(cos/sin));
                shape=Shapes.or(shape,Shapes.box(x+low-margin,0,row*step,x+high+margin,thickness,(row+1)*step));
            }
        } else {
            double gradient=profile.gradient(),length=Math.sqrt(1+gradient*gradient);
            double normalX=gradient/length,normalY=1/length;
            int padding=grand ? (int)Math.ceil(overhang*32/(profile.end-profile.start)) : 4;
            for(int step=0;step<32+2*padding;step++) {
                double a=profile.start+(profile.end-profile.start)*(step-padding)/32;
                double b=profile.start+(profile.end-profile.start)*(step-padding+1)/32;
                double x1=a,x2=b+normalX*thickness,y1=profile.height(b),y2=profile.height(a)+normalY*thickness;
                double z1=-overhang,z2=1+overhang;
                var box=switch(facing) {
                    case SOUTH -> Shapes.box(1-z2,y1,x1,1-z1,y2,x2);
                    case WEST -> Shapes.box(1-x2,y1,1-z2,1-x1,y2,1-z1);
                    case NORTH -> Shapes.box(z1,y1,1-x2,z2,y2,1-x1);
                    default -> Shapes.box(x1,y1,z1,x2,y2,z2);
                };
                shape=Shapes.or(shape,box);
            }
            if(state.getValue(OFFSET)) shape=shape.move(-facing.getStepX(),0,-facing.getStepZ());
        }
        return shape.optimize();
    }
}
