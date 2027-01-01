package com.oliver.daedalon.block;

import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.AABB;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReferenceArray;

/** Splits immutable shared model shapes into cell-local pieces on first use. */
final class DecorShapeCells {
    private static final ConcurrentHashMap<VoxelShape, DecorShapeCells> MODELS = new ConcurrentHashMap<>();
    private final VoxelShape shape;
    private final AABB bounds;
    private final int x0, y0, z0, width, height, depth;
    private final AtomicReferenceArray<VoxelShape> cells;

    private DecorShapeCells(VoxelShape shape) {
        this.shape = shape;
        bounds = shape.bounds();
        x0 = Mth.floor(bounds.minX);
        y0 = Mth.floor(bounds.minY);
        z0 = Mth.floor(bounds.minZ);
        width = Mth.ceil(bounds.maxX) - x0;
        height = Mth.ceil(bounds.maxY) - y0;
        depth = Mth.ceil(bounds.maxZ) - z0;
        cells = new AtomicReferenceArray<>(width * height * depth);
    }

    static VoxelShape part(VoxelShape shape, int x, int y, int z) {
        if (shape.isEmpty()) return Shapes.empty();
        return MODELS.computeIfAbsent(shape, DecorShapeCells::new).cell(x, y, z);
    }

    private VoxelShape cell(int x, int y, int z) {
        if (x < x0 || x >= x0 + width || y < y0 || y >= y0 + height || z < z0 || z >= z0 + depth) {
            return Shapes.empty();
        }
        int index = ((y - y0) * depth + z - z0) * width + x - x0;
        VoxelShape found = cells.get(index);
        if (found != null) return found;
        VoxelShape local = (x | y | z) == 0 ? shape : shape.move(-x, -y, -z);
        if (bounds.minX < x || bounds.minY < y || bounds.minZ < z ||
                bounds.maxX > x + 1 || bounds.maxY > y + 1 || bounds.maxZ > z + 1) {
            local = Shapes.joinUnoptimized(local, Shapes.block(), BooleanOp.AND);
        }
        cells.compareAndSet(index, null, local);
        return cells.get(index);
    }
}
