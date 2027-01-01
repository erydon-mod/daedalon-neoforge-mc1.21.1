package com.oliver.daedalon.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;

/**
 * Geometry helpers for decorative blocks whose visible model can move beyond
 * the cell that owns the block state.
 */
public final class DecorShapeTransforms {
    public static final float OIL_BURNER_OFFSET_SCALE = 0.6156F;
    public static final float OFFSET_DISTANCE = 0.8003375F;
    public static final float OFFSET_BASE_Y = 0.0F;

    /*
     * Offset decor still needs an in-cell target for Minecraft's initial
     * outline hit test. The narrow post avoids stealing most neighbouring hits.
     */
    static final VoxelShape TARGET_POST =
            Block.box(6.0, 0.0, 6.0, 10.0, 16.0, 10.0);

    /*
     * A wider owner-cell target is exposed only while holding the debug stick.
     * It makes every offset block state editable from a cardinal direction
     * without changing the normal outline or collision.
     */
    static final VoxelShape DEBUG_EDIT_TARGET = Shapes.or(
            Block.box(0.0, 0.0, 6.0, 16.0, 16.0, 10.0),
            Block.box(6.0, 0.0, 0.0, 10.0, 16.0, 16.0)
    ).optimize();

    private DecorShapeTransforms() {
    }

    static VoxelShape transformFromNorth(
            VoxelShape shape,
            double scale,
            double northOffset,
            double baseY,
            Direction facing
    ) {
        final VoxelShape[] transformed = {Shapes.empty()};
        shape.forAllBoxes((minX, minY, minZ, maxX, maxY, maxZ) ->
                transformed[0] = Shapes.or(
                        transformed[0],
                        Shapes.box(
                                0.5 + (minX - 0.5) * scale,
                                minY * scale + baseY,
                                0.5 + (minZ - 0.5) * scale - northOffset,
                                0.5 + (maxX - 0.5) * scale,
                                maxY * scale + baseY,
                                0.5 + (maxZ - 0.5) * scale - northOffset
                        )
                )
        );

        VoxelShape rotated = transformed[0];
        int turns = horizontalIndex(facing);
        for (int turn = 0; turn < turns; turn++) {
            rotated = rotateClockwise(rotated);
        }
        return rotated.optimize();
    }

    static VoxelShape octagonalLayer(
            double minX,
            double minY,
            double minZ,
            double maxX,
            double maxY,
            double maxZ
    ) {
        double cut = Math.min(maxX - minX, maxZ - minZ) / 8.0;
        return Shapes.or(
                Block.box(minX + cut, minY, minZ, maxX - cut, maxY, maxZ),
                Block.box(minX, minY, minZ + cut, maxX, maxY, maxZ - cut)
        );
    }

    static VoxelShape radialLayer(double radius, double minY, double maxY) {
        double min = 8.0 - radius;
        double max = 8.0 + radius;
        return Shapes.or(
                Block.box(
                        min,
                        minY,
                        8.0 - radius * 0.35,
                        max,
                        maxY,
                        8.0 + radius * 0.35
                ),
                Block.box(
                        8.0 - radius * 0.85,
                        minY,
                        8.0 - radius * 0.72,
                        8.0 + radius * 0.85,
                        maxY,
                        8.0 + radius * 0.72
                ),
                Block.box(
                        8.0 - radius * 0.72,
                        minY,
                        min,
                        8.0 + radius * 0.72,
                        maxY,
                        max
                )
        );
    }

    static int horizontalIndex(Direction direction) {
        return switch (direction) {
            case NORTH -> 0;
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> throw new IllegalArgumentException(
                    "Decor facing must be horizontal: " + direction
            );
        };
    }

    /** Rotate each authored collision box about the owner-cell centre.
     * The boxes remain conservative, just like the original statue profiles.
     */
    static VoxelShape diagonal(VoxelShape shape) {
        final VoxelShape[] rotated = {Shapes.empty()};
        double d = Math.sqrt(0.5);
        shape.forAllBoxes((minX, minY, minZ, maxX, maxY, maxZ) -> {
            double x0 = minX - 0.5, x1 = maxX - 0.5;
            double z0 = minZ - 0.5, z1 = maxZ - 0.5;
            rotated[0] = Shapes.or(rotated[0], Shapes.box(
                    0.5 + d * (x0 - z1), minY, 0.5 + d * (x0 + z0),
                    0.5 + d * (x1 - z0), maxY, 0.5 + d * (x1 + z1)));
        });
        return rotated[0].optimize();
    }

    static VoxelShape rotateClockwise(VoxelShape shape) {
        final VoxelShape[] rotated = {Shapes.empty()};
        shape.forAllBoxes((minX, minY, minZ, maxX, maxY, maxZ) ->
                rotated[0] = Shapes.or(
                        rotated[0],
                        Shapes.box(
                                1.0 - maxZ,
                                minY,
                                minX,
                                1.0 - minZ,
                                maxY,
                                maxX
                        )
                )
        );
        return rotated[0];
    }
}
