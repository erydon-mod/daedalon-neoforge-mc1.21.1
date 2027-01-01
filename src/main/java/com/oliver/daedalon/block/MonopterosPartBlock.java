package com.oliver.daedalon.block;

import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;

/** Invisible static collision/selection cells: no block entities, renderer, fluids or ticks. */
public final class MonopterosPartBlock extends Block {
    public static final IntegerProperty X=IntegerProperty.create("offset_x",0,8);
    public static final IntegerProperty Y=IntegerProperty.create("offset_y",0,5);
    public static final IntegerProperty Z=IntegerProperty.create("offset_z",0,8);
    public static final IntegerProperty LIGHT_PROFILE = IntegerProperty.create("light_profile", 0, MonopterosBlock.Diameter.values().length);
    public MonopterosPartBlock(Properties settings) {
        // Invisible selection cells never emit breaking debris.
        super(settings.dynamicShape().noTerrainParticles());
        registerDefaultState(defaultBlockState().setValue(LIGHT_PROFILE, 0));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) { builder.add(X,Y,Z,LIGHT_PROFILE); }
    public BlockState stateForOffset(BlockPos offset) {
        return defaultBlockState().setValue(X,offset.getX()+4).setValue(Y,offset.getY()).setValue(Z,offset.getZ()+4);
    }
    BlockState stateForOffset(BlockPos offset, MonopterosBlock.Diameter diameter) {
        return withLightProfile(stateForOffset(offset), diameter);
    }
    static BlockState withLightProfile(BlockState state, MonopterosBlock.Diameter diameter) {
        return state.setValue(LIGHT_PROFILE, diameter.ordinal() + 1);
    }
    public static BlockPos anchorPos(BlockPos pos,BlockState state) { return pos.offset(4-state.getValue(X),-state.getValue(Y),4-state.getValue(Z)); }
    public static BlockPos resolveAnchorPos(BlockGetter world,BlockPos pos,BlockState state) {
        BlockPos anchor=anchorPos(pos,state);
        BlockState owner = world.getBlockState(anchor);
        return owner.getBlock() instanceof MonopterosBlock
                && !MonopterosGeometry.part(owner.getValue(MonopterosBlock.DIAMETER),
                state.getValue(X) - 4, state.getValue(Y), state.getValue(Z) - 4).isEmpty() ? anchor : null;
    }
    public static boolean isOwnedBy(BlockState state,BlockPos pos,BlockPos anchor) {
        return state.getBlock() instanceof MonopterosPartBlock && anchorPos(pos,state).equals(anchor);
    }
    public static boolean isOrphaned(BlockGetter world,BlockPos pos,BlockState state) {
        return state.getBlock() instanceof MonopterosPartBlock && resolveAnchorPos(world,pos,state)==null;
    }
    @Override public VoxelShape getShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext context) {
        BlockState anchor=world.getBlockState(anchorPos(pos,state));
        if (!(anchor.getBlock() instanceof MonopterosBlock)) return Shapes.empty();
        return MonopterosGeometry.part(anchor.getValue(MonopterosBlock.DIAMETER),state.getValue(X)-4,state.getValue(Y),state.getValue(Z)-4);
    }
    @Override public boolean canBeReplaced(BlockState state,BlockPlaceContext context) {
        // Saved ornament cells have no shape after the crown edit; allow a finial
        // to replace them directly, without requiring a world migration.
        return TallDecorPlacement.placingIntoHelper(context)
                || getShape(state,context.getLevel(),context.getClickedPos(),CollisionContext.empty()).isEmpty();
    }
    @Override public VoxelShape getCollisionShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext context) {
        return getShape(state,world,pos,context);
    }
    @Override public VoxelShape getOcclusionShape(BlockState state,BlockGetter world,BlockPos pos) { return Shapes.empty(); }
    @Override public int getLightBlock(BlockState state,BlockGetter world,BlockPos pos) { return 0; }
    @Override public boolean propagatesSkylightDown(BlockState state,BlockGetter world,BlockPos pos) { return true; }
    @Override public boolean useShapeForLightOcclusion(BlockState state) {
        // A mask change should trigger a light update without changing culling or requiring an owner lookup.
        return MonopterosLightOcclusion.canOcclude(state);
    }
    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }
    @Override public ItemStack getCloneItemStack(LevelReader world,BlockPos pos,BlockState state) {
        BlockPos anchor=resolveAnchorPos(world,pos,state);
        return anchor==null ? ItemStack.EMPTY : world.getBlockState(anchor).getBlock().asItem().getDefaultInstance();
    }
    @Override public BlockState playerWillDestroy(Level world,BlockPos pos,BlockState state,Player player) {
        if (!world.isClientSide) {
            BlockPos anchor=resolveAnchorPos(world,pos,state);
            if (anchor!=null) world.destroyBlock(anchor,!player.isCreative(),player);
        }
        return super.playerWillDestroy(world,pos,state,player);
    }
    @Override public BlockState rotate(BlockState state,Rotation rotation) {
        int x=state.getValue(X)-4,z=state.getValue(Z)-4;
        return state.setValue(X,FountainPartOffsetTransform.rotatedX(x,z,rotation)+4)
                .setValue(Z,FountainPartOffsetTransform.rotatedZ(x,z,rotation)+4);
    }
    @Override public BlockState mirror(BlockState state,Mirror mirror) {
        return state.setValue(X,FountainPartOffsetTransform.mirroredX(state.getValue(X)-4,mirror)+4)
                .setValue(Z,FountainPartOffsetTransform.mirroredZ(state.getValue(Z)-4,mirror)+4);
    }
}
