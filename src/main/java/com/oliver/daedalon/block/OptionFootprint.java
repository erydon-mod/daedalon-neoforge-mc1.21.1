package com.oliver.daedalon.block;

import com.oliver.daedalon.block.entity.FountainBasinBlockEntity;
import com.oliver.daedalon.glaux.GlauxRegistry;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.BlockPos;

/** Validate both sides of a resize before the owner's existing callbacks touch any helper cells. */
public final class OptionFootprint {
    private OptionFootprint() {}

    private static boolean editable(ServerPlayer player, BlockPos pos) {
        var world = player.serverLevel();
        return !world.isOutsideBuildHeight(pos) && world.hasChunkAt(pos) && world.getWorldBorder().isWithinBounds(pos)
                && player.mayInteract(world, pos) && world.mayInteract(player, pos);
    }

    public static boolean permits(ServerPlayer player, BlockPos pos, BlockState old, BlockState next) {
        if (!editable(player, pos)) return false;
        var world = player.serverLevel();
        var block = old.getBlock();
        if (block instanceof CapitalBlock capital) {
            if (old.getValue(CapitalBlock.SIZE) == next.getValue(CapitalBlock.SIZE)) return true;
            if (!capital.canChangeSize(world, pos, next)) return false;
            for (BlockPos cell : BlockPos.betweenClosed(pos, pos.offset(1, 1, 1))) if (!editable(player, cell)) return false;
        } else if (block instanceof LanternBlock) {
            if (!LanternBlock.canOccupy(world, pos, next)) return false;
            for (var cell : LanternPlacement.assemblyCells(world, pos)) if (!editable(player, cell)) return false;
            if (LanternBlock.needsUpperPart(next) && !editable(player, pos.above())) return false;
            if (LanternBlock.needsLowerPart(next) && !editable(player, pos.below())) return false;
        } else if (block instanceof MonopterosBlock) {
            if (!MonopterosBlock.canOccupy(world, pos, next)) return false;
            for (BlockPos offset : MonopterosGeometry.offsets(next.getValue(MonopterosBlock.DIAMETER)))
                if (!editable(player, pos.offset(offset))) return false;
            // The owner also retires cells from the previous roof and legacy ornament.
            for (BlockPos cell : BlockPos.betweenClosed(pos.offset(-4, 0, -4), pos.offset(4, 5, 4))) {
                if (!world.hasChunkAt(cell)) return false;
                if (MonopterosPartBlock.isOwnedBy(world.getBlockState(cell), cell, pos) && !editable(player, cell))
                    return false;
            }
        } else if (block instanceof SizedDecorBlock) {
            if (!SizedDecorBlock.canChangeSize(world, pos, next)) return false;
            if (old.getValue(SizedDecorBlock.SIZE) == SizedDecorBlock.Size.LARGE
                    || next.getValue(SizedDecorBlock.SIZE) == SizedDecorBlock.Size.LARGE) {
                for (var offset : ObeliskPartsGeometry.offsets()) if (!editable(player, pos.offset(offset))) return false;
            }
        } else if (block instanceof FinialBlock finial) {
            return finial.canSurvive(next, world, pos);
        } else if (block instanceof LouterionBasinBlock basin) {
            if (!basin.canSurvive(next, world, pos)) return false;
            if (LouterionBasinBlock.isLarge(old) || LouterionBasinBlock.isLarge(next)) {
                for (var offset : LouterionBasinBlock.geometry(next).largeOffsets)
                    if (!editable(player, pos.offset(offset))) return false;
            }
        } else if (block instanceof FountainBasinBlock basin) {
            if (!(world.getBlockEntity(pos) instanceof FountainBasinBlockEntity assembly)) return false;
            var layout = assembly.layout(next);
            int radius = FountainBasinGeometry.PART_RADIUS;
            for (var offset : BlockPos.betweenClosed(-radius, 0, -radius, radius, FountainBasinGeometry.MAX_PART_Y, radius)) {
                BlockPos cell = pos.offset(offset);
                if (!world.hasChunkAt(cell)) return false;
                boolean owned = FountainBasinPartBlock.isOwnedBy(world.getBlockState(cell), cell, pos);
                if ((owned || !layout.outlinePartShape(offset.getX(), offset.getY(), offset.getZ()).isEmpty())
                        && !editable(player, cell)) return false;
            }
            return basin.canChangeSize(world, pos, next);
        } else if (GlauxRegistry.isGlaux(old)) {
            return editable(player, pos.above()) && GlauxRegistry.isGlaux(world.getBlockState(pos.above()));
        }
        return true;
    }
}
