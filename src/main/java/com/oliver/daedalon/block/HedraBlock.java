package com.oliver.daedalon.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;

/** Symmetrical bench with four debug-stick axes and shared, pre-sized meshes. */
public final class HedraBlock extends BenchBlock {
    public static final EnumProperty<HedraOrientation> ORIENTATION =
            EnumProperty.create("orientation", HedraOrientation.class);
    public static final double HEIGHT = 0.6;
    public static final double DEPTH = 0.517058;
    public HedraBlock(Properties settings) {
        super(settings, "hedra");
        registerDefaultState(defaultBlockState().setValue(ORIENTATION, HedraOrientation.STRAIGHT));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(ORIENTATION);
    }

    /** Retain saved cardinal facings, including structure rotations, without extra debug choices. */
    public static int eighthTurns(BlockState state) {
        return Math.floorMod(rotationStepsFromSouth(state.getValue(FACING)) * 2
                + state.getValue(ORIENTATION).eighthTurns, 4);
    }

    public static HedraOrientation orientation(BlockState state) {
        return HedraOrientation.fromEighthTurns(eighthTurns(state));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState placed = super.getStateForPlacement(context);
        return context.getPlayer() == null ? placed
                : withOrientation(placed, HedraOrientation.fromPlayerYaw(context.getPlayer().getYRot()));
    }

    /** A debug edit selects one absolute axis, independent of the legacy facing. */
    public static BlockState withOrientation(BlockState state, HedraOrientation orientation) {
        return state.setValue(FACING, Direction.SOUTH).setValue(ORIENTATION, orientation);
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        // Reflection reverses a diagonal half-turn. FACING retains that result
        // for copied builds; it is deliberately not another player control.
        Direction reflected = mirror.getRotation(state.getValue(FACING)).rotate(state.getValue(FACING));
        if ((state.getValue(ORIENTATION).eighthTurns & 1) != 0 && mirror != Mirror.NONE) {
            reflected = reflected.getCounterClockWise();
        }
        return state.setValue(FACING, reflected);
    }

    @Override
    protected int turns(BlockState state) {
        return eighthTurns(state);
    }
}
