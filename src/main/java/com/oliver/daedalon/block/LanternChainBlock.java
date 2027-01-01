package com.oliver.daedalon.block;

import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;

/** A static one-metre suspension extension shared by every lantern material. */
public final class LanternChainBlock extends Block {
    public LanternChainBlock(Properties settings) {
        super(settings.dynamicShape().noOcclusion().noTerrainParticles().pushReaction(PushReaction.BLOCK));
        registerDefaultState(getStateDefinition().any().setValue(LanternBlock.SIZE,LanternBlock.Size.LARGE).setValue(LanternBlock.CANOPY,false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) { builder.add(LanternBlock.SIZE,LanternBlock.CANOPY); }
    @Override public VoxelShape getShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext context) { return LanternGeometry.chain(state.getValue(LanternBlock.SIZE),state.getValue(LanternBlock.CANOPY)); }
    @Override public VoxelShape getCollisionShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext context) { return getShape(state,world,pos,context); }
    @Override public VoxelShape getOcclusionShape(BlockState state,BlockGetter world,BlockPos pos) { return Shapes.empty(); }
    @Override public int getLightBlock(BlockState state,BlockGetter world,BlockPos pos) { return 0; }
    @Override public boolean propagatesSkylightDown(BlockState state,BlockGetter world,BlockPos pos) { return true; }
    @Override public ItemStack getCloneItemStack(LevelReader world,BlockPos pos,BlockState state) {
        BlockPos owner=LanternPlacement.resolveOwner(world,pos);
        return owner==null?ItemStack.EMPTY:world.getBlockState(owner).getBlock().getCloneItemStack(world,owner,world.getBlockState(owner));
    }
    @Override public BlockState playerWillDestroy(Level world,BlockPos pos,BlockState state,Player player) {
        BlockPos owner=LanternPlacement.resolveOwner(world,pos);
        if (!world.isClientSide && owner!=null) world.destroyBlock(owner,!player.isCreative(),player);
        return super.playerWillDestroy(world,pos,state,player);
    }
    @Override public void onRemove(BlockState state,Level world,BlockPos pos,BlockState next,boolean moved) {
        if (!world.isClientSide && !(next.getBlock() instanceof LanternChainBlock)) {
            BlockPos owner=LanternPlacement.resolveOwner(world,pos.below());
            if (owner!=null && world.getBlockState(owner).getValue(LanternBlock.MOUNT)==LanternBlock.Mount.HANGING) world.destroyBlock(owner,true);
            LanternPlacement.clearChainAbove(world,pos);
        }
        super.onRemove(state,world,pos,next,moved);
    }
}
