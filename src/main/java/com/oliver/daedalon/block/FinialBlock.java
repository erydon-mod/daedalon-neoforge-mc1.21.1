package com.oliver.daedalon.block;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.LevelAccessor;

/** A two-height finial retaining its exact supplied style profile. */
public final class FinialBlock extends TwoSizeDecorBlock {
    public static final EnumProperty<FinialSupport.Profile> SUPPORT=EnumProperty.create("finial_support",FinialSupport.Profile.class);
    public static final DirectionProperty FACING=BlockStateProperties.HORIZONTAL_FACING;
    private final FixedDecorBlock.Style style;
    private final java.util.Map<BlockState,VoxelShape> shapes=new java.util.concurrent.ConcurrentHashMap<>();

    public FinialBlock(Properties settings, FixedDecorBlock.Style style) {
        super(settings.dynamicShape(), style.twoSizeProfile());
        if (!style.isFinial()) {
            throw new IllegalArgumentException(style.idSuffix() + " is not a finial style");
        }
        this.style = style;
        registerDefaultState(defaultBlockState().setValue(SUPPORT,FinialSupport.Profile.NONE)
                .setValue(FACING,Direction.EAST));
    }

    public FixedDecorBlock.Style style() {
        return style;
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        super.createBlockStateDefinition(builder); builder.add(SUPPORT,FACING);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos support=context instanceof FinialSupportPlacement.Placement placement ? placement.supportPos : context.getClickedPos().below();
        BlockState state=FinialSupportPlacement.fitted(defaultBlockState(),context.getLevel(),support);
        if(context instanceof FinialSupportPlacement.Placement placement && placement.offset)
            state=state.setValue(SUPPORT,FinialSupport.Profile.STEEP_UPPER_OFFSET);
        var supplied=context.getItemInHand().get(DataComponents.BLOCK_STATE);
        if(supplied!=null) {
            var size=supplied.get(SIZE);
            if(size!=null) state=state.setValue(SIZE,size);
        }
        return state;
    }
    @Override public boolean canSurvive(BlockState state,LevelReader world,BlockPos pos) {
        return FinialSupportPlacement.isClear(state,world,pos);
    }
    @Override public BlockState updateShape(BlockState state,Direction direction,BlockState neighbour,
            LevelAccessor world,BlockPos pos,BlockPos neighbourPos) {
        return direction==Direction.DOWN || state.getValue(SUPPORT)==FinialSupport.Profile.STEEP_UPPER_OFFSET
                ? FinialSupportPlacement.fitted(state,world,FinialSupportPlacement.supportPos(state,pos)) : state;
    }
    @Override public VoxelShape getShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext context) {
        return shapes.computeIfAbsent(state,key -> FinialSupport.shape(key,style));
    }
    @Override public VoxelShape getCollisionShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext context) {
        return getShape(state,world,pos,context);
    }
    /** Keep fitted-base slices out of the outline used by the shared break-particle budget. */
    public VoxelShape getBreakParticleShape(BlockState state) {
        VoxelShape outline=getShape(state,EmptyBlockGetter.INSTANCE,BlockPos.ZERO,CollisionContext.empty());
        FinialSupport.Profile profile=state.getValue(SUPPORT);
        return profile==FinialSupport.Profile.NONE || profile==FinialSupport.Profile.HALF_HEIGHT
                ? outline : Shapes.create(outline.bounds());
    }
    @Override public BlockState rotate(BlockState state,Rotation rotation) {
        return state.setValue(FACING,rotation.rotate(state.getValue(FACING)));
    }
    @Override public BlockState mirror(BlockState state,Mirror mirror) {
        if(mirror==Mirror.NONE) return state;
        if(state.getValue(SUPPORT).alignment==FinialSupport.Alignment.DIAGONAL) {
            int quarter=Math.floorMod((int)Math.round(FinialSupport.quarterAngle(state.getValue(FACING))/(Math.PI/2)),4);
            int reflected=Math.floorMod((mirror==Mirror.LEFT_RIGHT ? -1 : 1)-quarter,4);
            Direction facing=new Direction[]{Direction.EAST,Direction.SOUTH,Direction.WEST,Direction.NORTH}[reflected];
            return state.setValue(FACING,facing);
        }
        return rotate(state.setValue(SUPPORT,state.getValue(SUPPORT).reflected()),mirror.getRotation(state.getValue(FACING)));
    }
}
