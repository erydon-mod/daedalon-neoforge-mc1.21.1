package com.oliver.daedalon.block;

import com.oliver.daedalon.registry.ModBlocks;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.util.StringRepresentable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;

/** A static hollow roof. Interaction cells are changed only on placement, resize or removal. */
public final class MonopterosBlock extends Block {
    public static final EnumProperty<Diameter> DIAMETER=EnumProperty.create("diameter",Diameter.class);
    public MonopterosBlock(Properties settings) {
        super(settings.pushReaction(PushReaction.BLOCK).noTerrainParticles());
        registerDefaultState(getStateDefinition().any().setValue(DIAMETER,Diameter.SIX));
        MonopterosGeometry.offsets(Diameter.SIX);
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) { builder.add(DIAMETER); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return canOccupy(context.getLevel(),context.getClickedPos(),defaultBlockState()) ? defaultBlockState() : null;
    }
    public static boolean canOccupy(LevelAccessor world,BlockPos pos,BlockState state) {
        for (BlockPos offset:MonopterosGeometry.offsets(state.getValue(DIAMETER))) {
            BlockPos part=pos.offset(offset);
            if (world.isOutsideBuildHeight(part) || !world.getWorldBorder().isWithinBounds(part)) return false;
        }
        return true;
    }
    @Override public void onPlace(BlockState state,Level world,BlockPos pos,BlockState oldState,boolean notify) {
        super.onPlace(state,world,pos,oldState,notify);
        if (!world.isClientSide && !oldState.is(this)) sync(world,pos,state);
    }
    @Override public void onRemove(BlockState state,Level world,BlockPos pos,BlockState next,boolean moved) {
        if (!world.isClientSide) {
            if (next.is(this)) sync(world,pos,next);
            else clear(world,pos);
        }
        super.onRemove(state,world,pos,next,moved);
    }
    private static void sync(Level world,BlockPos pos,BlockState state) {
        if (!canOccupy(world,pos,state)) return;
        Diameter size=state.getValue(DIAMETER);
        // Include legacy cells from the removed ornament. This bounded cleanup only
        // runs on edits, so existing roofs can refresh without ticking or load scans.
        for (BlockPos offset:BlockPos.betweenClosed(-4,0,-4,4,5,4)) {
            if (!MonopterosGeometry.part(size,offset.getX(),offset.getY(),offset.getZ()).isEmpty()) continue;
            BlockPos part=pos.offset(offset);
            if (MonopterosPartBlock.isOwnedBy(world.getBlockState(part),part,pos)) world.removeBlock(part,false);
        }
        for (BlockPos offset:MonopterosGeometry.offsets(size)) {
            BlockPos part = pos.offset(offset);
            BlockState existing = world.getBlockState(part);
            BlockState updated = ModBlocks.monopterosPart().stateForOffset(offset, size);
            if (existing == updated) continue;
            if (MonopterosPartBlock.isOwnedBy(existing, part, pos)) {
                world.setBlock(part, updated, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            } else if (existing.isAir() || MonopterosPartBlock.isOrphaned(world, part, existing)) {
                world.setBlock(part, updated, Block.UPDATE_ALL);
            }
        }
    }
    private static void clear(Level world,BlockPos pos) {
        for (BlockPos offset:BlockPos.betweenClosed(-4,0,-4,4,5,4)) {
            BlockPos part=pos.offset(offset);
            if (MonopterosPartBlock.isOwnedBy(world.getBlockState(part),part,pos)) world.removeBlock(part,false);
        }
    }
    @Override public VoxelShape getShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext context) {
        return MonopterosGeometry.part(state.getValue(DIAMETER),0,0,0);
    }
    @Override public VoxelShape getCollisionShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext context) {
        return getShape(state,world,pos,context);
    }
    @Override public VoxelShape getOcclusionShape(BlockState state,BlockGetter world,BlockPos pos) { return Shapes.empty(); }
    @Override public boolean useShapeForLightOcclusion(BlockState state) {
        return MonopterosLightOcclusion.canOcclude(state);
    }
    public enum Diameter implements StringRepresentable {
        FOUR(4,3),SIX(6,4),EIGHT(8,5);
        public final int metres;
        public final int height;
        Diameter(int metres,int height) { this.metres=metres; this.height=height; }
        @Override public String getSerializedName() { return Integer.toString(metres); }
        @Override public String toString() { return getSerializedName(); }
    }
}
