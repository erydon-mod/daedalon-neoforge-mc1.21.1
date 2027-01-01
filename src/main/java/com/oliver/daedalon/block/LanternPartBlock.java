package com.oliver.daedalon.block;

import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/** Vertical continuation of a lantern body; no item, entity or tick. */
public final class LanternPartBlock extends Block {
    /** Minecraft integer properties are unsigned: zero is the legacy lower part. */
    public static final IntegerProperty OFFSET_Y=IntegerProperty.create("offset_y",0,1);
    public LanternPartBlock(Properties settings) {
        super(settings.dynamicShape().noOcclusion().noTerrainParticles().pushReaction(PushReaction.BLOCK));
        registerDefaultState(getStateDefinition().any().setValue(OFFSET_Y,0));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) { builder.add(OFFSET_Y); }
    public static int cellYOffset(BlockState state) { return state.getValue(OFFSET_Y)==0?-1:1; }
    public static BlockState withCellYOffset(BlockState state,int offset) {
        if(offset!=-1 && offset!=1) throw new IllegalArgumentException("Lantern parts must continue one cell above or below their owner");
        return state.setValue(OFFSET_Y,offset<0?0:1);
    }
    public static BlockPos resolveAnchorPos(BlockGetter world,BlockPos pos,BlockState state) {
        if (!(state.getBlock() instanceof LanternPartBlock)) return null;
        int offset=cellYOffset(state);
        BlockPos anchor=pos.above(-offset);BlockState owner=LanternSupport.loadedState(world,anchor);
        return owner.getBlock() instanceof LanternBlock && LanternBlock.needsPart(owner,offset)?anchor:null;
    }
    public static boolean isOwnedBy(BlockState state,BlockPos pos,BlockPos anchor) { return state.getBlock() instanceof LanternPartBlock && pos.above(-cellYOffset(state)).equals(anchor); }
    public static boolean isOrphaned(BlockGetter world,BlockPos pos,BlockState state) { return state.getBlock() instanceof LanternPartBlock && resolveAnchorPos(world,pos,state)==null; }
    @Override public boolean canBeReplaced(BlockState state, BlockPlaceContext context) {
        return TallDecorPlacement.placingIntoHelper(context) || isOrphaned(context.getLevel(), context.getClickedPos(), state);
    }
    @Override public VoxelShape getShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext context) {
        BlockPos anchor=resolveAnchorPos(world,pos,state);
        if (anchor==null) return Shapes.empty();
        BlockState owner=LanternSupport.loadedState(world,anchor);
        return LanternGeometry.placedShape(((LanternBlock)owner.getBlock()).style(),owner,LanternSupport.offset(world,anchor,owner),cellYOffset(state));
    }
    @Override public VoxelShape getCollisionShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext context) { return getShape(state,world,pos,context); }
    @Override public VoxelShape getOcclusionShape(BlockState state,BlockGetter world,BlockPos pos) { return Shapes.empty(); }
    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.INVISIBLE; }
    @Override public int getLightBlock(BlockState state,BlockGetter world,BlockPos pos) { return 0; }
    @Override public boolean propagatesSkylightDown(BlockState state,BlockGetter world,BlockPos pos) { return true; }
    @Override public ItemStack getCloneItemStack(LevelReader world,BlockPos pos,BlockState state) {
        BlockPos anchor=resolveAnchorPos(world,pos,state);
        return anchor==null?ItemStack.EMPTY:world.getBlockState(anchor).getBlock().getCloneItemStack(world,anchor,world.getBlockState(anchor));
    }
    @Override public BlockState playerWillDestroy(Level world,BlockPos pos,BlockState state,Player player) {
        BlockPos anchor=resolveAnchorPos(world,pos,state);
        if (!world.isClientSide && anchor!=null) world.destroyBlock(anchor,!player.isCreative(),player);
        return super.playerWillDestroy(world,pos,state,player);
    }
}
