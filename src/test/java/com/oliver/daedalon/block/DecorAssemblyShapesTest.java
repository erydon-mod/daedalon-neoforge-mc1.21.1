package com.oliver.daedalon.block;

import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class DecorAssemblyShapesTest {
    @Test void theStoneFloorAndTheSelectableWaterSurfaceStayDistinctAtEverySize() {
        for (var style : FountainBasinBlock.Style.values()) for (var size : FountainBasinBlock.Size.values()) {
            checkWater(FountainBasinGeometry.collisionShape(style, size),
                    FountainBasinGeometry.outlineShape(style, size, true),
                    style.waterSurfaceY(size), .12 * size.modelScale());
        }
        for (var style : FountainBowlModel.Style.values()) for (var size : FountainBowlModel.Size.values()) {
            checkWater(FountainBowlModel.collisionShape(style, size), FountainBowlModel.outlineShape(style, size, true),
                    style.waterSurfaceY(size), .23 * size.diameter());
        }
        for (boolean large : new boolean[]{false, true}) {
            double scale = large ? 2 : 1;
            checkWater(LouterionBasinGeometry.LOUTERION.collision(large), LouterionBasinGeometry.LOUTERION.outline(large, true),
                    FountainWaterShape.LOUTERION.surfaceY() * scale, .2 * scale);
            var pege = LouterionBasinGeometry.PEGE;
            checkWater(pege.collision(large), pege.outline(large, true),
                    FountainWaterShape.PEGE_LOWER.surfaceY() * scale, .36 * scale);
            checkWater(pege.collision(large), pege.outline(large, true),
                    FountainWaterShape.PEGE_UPPER.surfaceY() * scale, .15 * scale);
        }
    }

    private static void checkWater(VoxelShape stone, VoxelShape wet, double level, double radius) {
        for (int turn = 0; turn < 4; turn++) {
            double angle = turn * Math.PI / 2;
            double x = .5 + radius * Math.cos(angle), z = .5 + radius * Math.sin(angle);
            Vec3 above = new Vec3(x, stone.max(Direction.Axis.Y) + 1, z);
            Vec3 below = new Vec3(x, -.1, z);
            BlockHitResult stoneHit = stone.clip(above, below, BlockPos.ZERO);
            BlockHitResult waterHit = wet.clip(above, below, BlockPos.ZERO);
            assertNotNull(stoneHit, "A ray into the open vessel must reach the stone floor");
            assertNotNull(waterHit);
            assertEquals(level, waterHit.getLocation().y, 1e-6, "The wet waterline is selectable");
            assertTrue(stoneHit.getLocation().y < level, "A player can enter the water above the stone floor");
        }
    }

    @Test void everyDomeHasAnOpenDoorwayHeightUnderItsCrown() {
        for (var size : MonopterosBlock.Diameter.values()) {
            assertTrue(MonopterosGeometry.part(size, 0, 0, 0).isEmpty());
            assertFalse(MonopterosGeometry.part(size, 0, size.height - 1, 0).isEmpty());
            assertTrue(MonopterosGeometry.part(size, 0, size.height, 0).isEmpty());
        }
    }

    @Test void theFiveMetreObeliskTapersAboveItsBase() {
        VoxelShape model = MeshVoxelShapes.pose("monument_obeliskos", 0, 5.0/3, 5.0/3, 5.0/3, .5, 0, .5);
        Vec3 start = new Vec3(1.05, .1, -1);
        Vec3 end = new Vec3(1.05, .1, 2);
        assertNotNull(model.clip(start, end, BlockPos.ZERO));
        assertNull(model.clip(start.add(0, 4.6, 0), end.add(0, 4.6, 0), BlockPos.ZERO));
    }
}
