package com.oliver.daedalon.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;

/** Curved bench with proportional width/depth and a fixed one-metre height. */
public final class ExedraBlock extends BenchBlock {
    public static final EnumProperty<DecorOrientation> ORIENTATION = DecorOrientation.PROPERTY;
    public static final double HEIGHT = 1.0;
    public static final double DEPTH_PER_WIDTH = 1.013337 / 1.89977;
    public ExedraBlock(Properties settings) {
        super(settings, "exedra");
        registerDefaultState(defaultBlockState().setValue(ORIENTATION, DecorOrientation.STRAIGHT));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(ORIENTATION);
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, state.getValue(ORIENTATION).mirrorFacing(state.getValue(FACING), mirror));
    }

    @Override
    protected int turns(BlockState state) {
        return super.turns(state) + state.getValue(ORIENTATION).ordinal();
    }
}
