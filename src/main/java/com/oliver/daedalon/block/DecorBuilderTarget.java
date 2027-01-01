package com.oliver.daedalon.block;

import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;

/** Supplements Axiom's resident-only Builder Tools ray with the existing sparse decor index. */
public final class DecorBuilderTarget {
    private static final int MAX_STEPS = 3000;
    private final BlockGetter view;
    private final Vec3 start, direction;
    private final BlockHitResult original, limit;
    private final boolean checkBlockers;
    private int steps;

    private DecorBuilderTarget(BlockGetter view, Vec3 start, Vec3 direction, BlockHitResult original) {
        this.view = view;
        this.start = start;
        this.direction = direction;
        this.original = original;
        limit = original.getType() == HitResult.Type.BLOCK ? original : null;
        // Axiom can hit an extended owner outline before visiting the cell containing
        // that surface. Only in that case can it have skipped a closer resident.
        checkBlockers = limit != null && !DecorOverhangs.contains(limit.getBlockPos(), limit.getLocation())
                && DecorOverhangs.candidate(view.getBlockState(limit.getBlockPos()));
    }

    public static BlockHitResult resolve(BlockGetter view, Vec3 start, Vec3 direction, BlockHitResult original) {
        if (!FinialRaycast.active(view)) return original;
        direction = direction.normalize();
        // Match Axiom's entry from above or below build height. Its displayed
        // 64-block miss is a cursor position, not the end of a Builder Tools ray.
        if (start.y < view.getMinBuildHeight() || start.y >= view.getMaxBuildHeight()) {
            boolean below = start.y < view.getMinBuildHeight();
            if (below ? direction.y <= 0 : direction.y >= 0) return original;
            double entry = below ? view.getMinBuildHeight() + .01 : view.getMaxBuildHeight() - .01;
            start = start.add(direction.scale((entry - start.y) / direction.y));
        }
        var ray = new DecorBuilderTarget(view, start, direction, original);
        double length = ray.limit == null ? MAX_STEPS : start.distanceTo(original.getLocation()) + 1;
        return BlockGetter.traverseBlocks(start, start.add(direction.scale(length)), ray,
                DecorBuilderTarget::visit, r -> r.original);
    }

    private BlockHitResult visit(BlockPos cell) {
        if (steps++ > MAX_STEPS || view.isOutsideBuildHeight(cell)
                || view instanceof Level world && !world.hasChunkAt(cell)) return original;
        long[] owners = FinialRaycast.owners(view, cell.asLong());
        if (owners.length == 0 && !checkBlockers) return null;

        var state = view.getBlockState(cell);
        // VoxelShape uses 0.1% of the ray for its inside test. End just beyond
        // this cell so a long miss cannot move the eye past a nearby surface.
        Vec3 end = start.add(direction.scale(steps + 2));
        BlockHitResult best = limit;
        if (checkBlockers && steps > 1 && !state.isAir() && !cell.equals(limit.getBlockPos())) {
            var hit = state.getShape(view, cell).clip(start, end, cell);
            if (hit != null && DecorOverhangs.contains(cell, hit.getLocation())
                    && hit.getLocation().distanceToSqr(start) <= limit.getLocation().distanceToSqr(start))
                best = hit.withPosition(cell.immutable());
        }
        best = DecorOverhangs.closestOwner(view, start, end, cell, state, best, null, owners, ClipContext.Block.OUTLINE);
        return best == limit ? null : best;
    }
}
