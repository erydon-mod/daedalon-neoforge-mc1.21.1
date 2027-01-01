package com.oliver.daedalon.block;

import com.oliver.daedalon.glaux.GlauxBlock;
import com.oliver.daedalon.glaux.GlauxShape;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;

/** The same physical surface is available even when another block occupies a helper cell. */
public final class DecorAssemblyShapes {
    private static final AABB FOUNTAIN_EXTENT = new AABB(-2, 0, -2, 3, 7, 3);
    private static final AABB WALL_LANTERN_EXTENT = new AABB(-1, -1, -1, 2, 2, 2);

    private DecorAssemblyShapes() {}

    public static boolean isAssembly(BlockState state) {
        Block block = state.getBlock();
        return (block instanceof GlauxBlock && state.getValue(GlauxBlock.HALF) == DoubleBlockHalf.LOWER)
                || block instanceof CapitalBlock || block instanceof SizedDecorBlock || block instanceof LanternBlock
                || block instanceof MonopterosBlock || block instanceof FountainBasinBlock || block instanceof LouterionBasinBlock;
    }

    public static boolean isOwnedHelper(BlockState helper, BlockPos cell, BlockPos owner, BlockState ownerState) {
        Block block = ownerState.getBlock();
        if (block instanceof GlauxBlock) return cell.equals(owner.above()) && helper.is(block)
                && helper.getValue(GlauxBlock.HALF) == DoubleBlockHalf.UPPER
                && helper.getValue(GlauxBlock.FACING) == ownerState.getValue(GlauxBlock.FACING);
        if (block instanceof CapitalBlock) return ownerState.getValue(CapitalBlock.SIZE) == CapitalBlock.Size.DOUBLE
                && CapitalPartBlock.isOwnedBy(helper, cell, owner);
        if (block instanceof SizedDecorBlock) return ownerState.getValue(SizedDecorBlock.SIZE) == SizedDecorBlock.Size.LARGE
                && ObeliskPartBlock.isOwnedBy(helper, cell, owner);
        if (block instanceof MonopterosBlock) return MonopterosPartBlock.isOwnedBy(helper, cell, owner);
        if (block instanceof LanternBlock) return LanternPartBlock.isOwnedBy(helper, cell, owner)
                && LanternBlock.needsPart(ownerState, cell.getY() - owner.getY());
        if (!FountainBasinPartBlock.isOwnedBy(helper, cell, owner)) return false;
        return FountainBasinPartBlock.isLouterionPart(helper) ? LouterionBasinBlock.isLarge(ownerState)
                : block instanceof FountainBasinBlock;
    }

    public static AABB bounds(BlockGetter world, BlockPos owner, BlockState state) {
        Block block = state.getBlock();
        if (block instanceof GlauxBlock) return GlauxShape.bounds(state.getValue(GlauxBlock.FACING));
        if (block instanceof FountainBasinBlock) return FOUNTAIN_EXTENT;
        if (block instanceof MonopterosBlock) {
            var size = state.getValue(MonopterosBlock.DIAMETER);
            double radius = size.metres * .5;
            return new AABB(.5 - radius, 0, .5 - radius, .5 + radius, size.height, .5 + radius);
        }
        if (block instanceof CapitalBlock capital) return capital.renderedBounds(state);
        if (block instanceof SizedDecorBlock) return SizedDecorBlock.fullShape(state).bounds();
        if (block instanceof LouterionBasinBlock) return LouterionBasinBlock.fullCollisionShape(state).bounds();
        if (block instanceof LanternBlock lantern) {
            if (state.getValue(LanternBlock.MOUNT) == LanternBlock.Mount.WALL) return WALL_LANTERN_EXTENT;
            return LanternGeometry.fullShape(lantern.style(), state.getValue(LanternBlock.MOUNT), state.getValue(LanternBlock.SIZE),
                    state.getValue(LanternBlock.FACING), state.getValue(LanternBlock.CANOPY)).bounds();
        }
        throw new IllegalArgumentException("Expected a Daedalon assembly");
    }

    public static VoxelShape part(BlockGetter world, BlockPos owner, BlockState state, int x, int y, int z, boolean outline) {
        Block block = state.getBlock();
        if (block instanceof GlauxBlock) {
            if (y != 0 && y != 1) return Shapes.empty();
            return DecorShapeCells.part(GlauxShape.get(y == 1, state.getValue(GlauxBlock.FACING)), x, 0, z);
        }
        if (block instanceof FountainBasinBlock) {
            if (Math.abs(x) > FountainBasinGeometry.PART_RADIUS || Math.abs(z) > FountainBasinGeometry.PART_RADIUS
                    || y < 0 || y > FountainBasinGeometry.MAX_PART_Y) return Shapes.empty();
            return outline ? FountainBasinBlock.outlinePartShape(world, owner, state, x, y, z)
                    : FountainBasinBlock.collisionPartShape(world, owner, state, x, y, z);
        }
        if (block instanceof MonopterosBlock) {
            if (Math.abs(x) > MonopterosGeometry.RADIUS || Math.abs(z) > MonopterosGeometry.RADIUS
                    || y < 0 || y >= MonopterosGeometry.HEIGHT_CELLS) return Shapes.empty();
            return MonopterosGeometry.part(state.getValue(MonopterosBlock.DIAMETER), x, y, z);
        }
        if (block instanceof SizedDecorBlock) return DecorShapeCells.part(SizedDecorBlock.fullShape(state), x, y, z);
        if (block instanceof CapitalBlock capital) return capital.shapeForCell(state, x, y, z);
        if (block instanceof LanternBlock lantern) {
            return DecorShapeCells.part(LanternGeometry.placedWhole(lantern.style(), state,
                    LanternSupport.offset(world, owner, state)), x, y, z);
        }
        if (block instanceof LouterionBasinBlock basin) {
            boolean wet = outline && state.getValue(LouterionBasinBlock.WATERLOGGED);
            if (LouterionBasinBlock.isLarge(state)) return basin.geometry.part(wet, x, y, z);
            return DecorShapeCells.part(basin.geometry.outline(false, wet), x, y, z);
        }
        return Shapes.empty();
    }
}
