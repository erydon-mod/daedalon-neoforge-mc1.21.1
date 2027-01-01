package com.oliver.daedalon.block;

import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class PlinthCollisionShapeTest {
    private static final double EPSILON = 1.0E-7;
    private static final int MAX_BOXES = 50;

    @Test
    void placedPlinthShapesStayWithinBudgetAndKeepTheirBearingSurfaces() {
        for (PlinthBlock.Style style : PlinthBlock.Style.values()) {
            for (PlinthBlock.Size size : PlinthBlock.Size.values()) {
                for (Direction facing : Direction.Plane.HORIZONTAL) {
                    checkPlacedShape(style, size, facing, false);
                    checkPlacedShape(style, size, facing, true);
                }
            }
        }
    }

    @Test
    void fountainPartsRetainThePlinthShapeAtTheBasinFloor() {
        for (PlinthBlock.Style style : PlinthBlock.Style.values()) {
            for (PlinthBlock.Size size : PlinthBlock.Size.values()) {
                VoxelShape standalone = placedShape(style, size, Direction.NORTH, .5, 0, .5);
                double floor = FountainBasinBlock.Style.GREEK.basinFloorY(FountainBasinBlock.Size.LARGE);
                checkFountainParts(standalone, floor, style, size);
                checkFountainParts(standalone, 1 + floor, style, size);
            }
        }
    }

    private static void checkPlacedShape(PlinthBlock.Style style, PlinthBlock.Size size,
                                         Direction facing, boolean offset) {
        String pose = style + " " + size + " " + facing + " offset=" + offset;
        double distance = offset ? DecorShapeTransforms.OFFSET_DISTANCE : 0;
        double x = .5 + facing.getStepX() * distance;
        double y = offset ? DecorShapeTransforms.OFFSET_BASE_Y : 0;
        double z = .5 + facing.getStepZ() * distance;
        double height = size.height();
        VoxelShape shape = placedShape(style, size, facing, x, y, z);
        int boxes = shape.toAabbs().size();
        assertTrue(boxes > 0 && boxes <= MAX_BOXES, () -> pose + " uses " + boxes + " boxes");

        Vec3 middle = new Vec3(x, y + height / 2, z);
        Vec3 bottom = hit(shape, new Vec3(x, y - .1, z), middle);
        Vec3 top = hit(shape, new Vec3(x, y + height + .1, z), middle);
        assertEquals(y, bottom.y, EPSILON, pose);
        assertEquals(y + height, top.y, EPSILON, pose);

        Vec3 base = new Vec3(x, y + height * .05, z);
        double baseSide = hit(shape, base.add(2, 0, 0), base).x;
        double shaftSide = hit(shape, middle.add(2, 0, 0), middle).x;
        assertTrue(baseSide - shaftSide > size.renderScale() / 16, () -> pose + " lost its inset shaft");
    }

    private static VoxelShape placedShape(PlinthBlock.Style style, PlinthBlock.Size size, Direction facing,
                                          double x, double y, double z) {
        double scale = size.renderScale();
        int turns = Math.floorMod(facing.get2DDataValue() - Direction.NORTH.get2DDataValue(), 4) * 2;
        return MeshVoxelShapes.pose(style.resourceStem(), turns, scale, scale, scale, x, y, z);
    }

    private static Vec3 hit(VoxelShape shape, Vec3 start, Vec3 end) {
        var hit = shape.clip(start, end, BlockPos.ZERO);
        assertNotNull(hit, () -> "Plinth missed a bearing or shaft ray from " + start + " to " + end);
        return hit.getLocation();
    }

    private static void checkFountainParts(VoxelShape standalone, double baseY,
                                           PlinthBlock.Style style, PlinthBlock.Size size) {
        VoxelShape attached = standalone.move(0, baseY, 0);
        VoxelShape[] parts = new VoxelShape[FountainBasinGeometry.PART_SHAPE_COUNT];
        Arrays.fill(parts, Shapes.empty());
        FountainAssemblyLayout.mergeIntoParts(parts, attached);
        VoxelShape combined = Shapes.empty();
        int radius = FountainBasinGeometry.PART_RADIUS;
        for (int y = 0; y <= FountainBasinGeometry.MAX_PART_Y; y++) {
            for (int x = -radius; x <= radius; x++) {
                for (int z = -radius; z <= radius; z++) {
                    VoxelShape part = parts[FountainBasinGeometry.partIndex(x, y, z)];
                    if (!part.isEmpty()) {
                        combined = Shapes.joinUnoptimized(combined, part.move(x, y, z), BooleanOp.OR);
                    }
                }
            }
        }
        assertFalse(Shapes.joinIsNotEmpty(attached, combined, BooleanOp.NOT_SAME),
                () -> style + " " + size + " changed after attaching at Y=" + baseY);
    }
}
