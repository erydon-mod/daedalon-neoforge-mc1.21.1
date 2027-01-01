package com.oliver.daedalon.block;

import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class FountainBasinPartBlockTest {
    private static final int OFFSET_Y = 3;

    @Test
    void rotationsTransformEveryHorizontalOffset() {
        for (int offsetX = -2; offsetX <= 2; offsetX++) {
            for (int offsetZ = -2; offsetZ <= 2; offsetZ++) {
                assertRotatedOffset(
                        offsetX,
                        offsetZ,
                        Rotation.NONE,
                        offsetX,
                        offsetZ
                );
                assertRotatedOffset(
                        offsetX,
                        offsetZ,
                        Rotation.CLOCKWISE_90,
                        -offsetZ,
                        offsetX
                );
                assertRotatedOffset(
                        offsetX,
                        offsetZ,
                        Rotation.CLOCKWISE_180,
                        -offsetX,
                        -offsetZ
                );
                assertRotatedOffset(
                        offsetX,
                        offsetZ,
                        Rotation.COUNTERCLOCKWISE_90,
                        offsetZ,
                        -offsetX
                );
            }
        }
    }

    @Test
    void mirrorsTransformEveryHorizontalOffset() {
        for (int offsetX = -2; offsetX <= 2; offsetX++) {
            for (int offsetZ = -2; offsetZ <= 2; offsetZ++) {
                assertMirroredOffset(
                        offsetX,
                        offsetZ,
                        Mirror.NONE,
                        offsetX,
                        offsetZ
                );
                assertMirroredOffset(
                        offsetX,
                        offsetZ,
                        Mirror.LEFT_RIGHT,
                        offsetX,
                        -offsetZ
                );
                assertMirroredOffset(
                        offsetX,
                        offsetZ,
                        Mirror.FRONT_BACK,
                        -offsetX,
                        offsetZ
                );
            }
        }
    }

    @Test
    void structureTransformsKeepEveryPartOwnedByItsTransformedAnchor() {
        BlockPos anchor = new BlockPos(10, 64, 20);
        BlockPos pivot = new BlockPos(3, 0, -5);
        for (Mirror mirror : Mirror.values()) {
            for (Rotation rotation : Rotation.values()) {
                BlockPos transformedAnchor = StructureTemplate.transform(
                        anchor,
                        mirror,
                        rotation,
                        pivot
                );
                for (int offsetX = -2; offsetX <= 2; offsetX++) {
                    for (int offsetZ = -2; offsetZ <= 2; offsetZ++) {
                        BlockPos transformedPart = StructureTemplate.transform(
                                anchor.offset(offsetX, OFFSET_Y, offsetZ),
                                mirror,
                                rotation,
                                pivot
                        );
                        int mirroredX = FountainPartOffsetTransform.mirroredX(offsetX, mirror);
                        int mirroredZ = FountainPartOffsetTransform.mirroredZ(offsetZ, mirror);
                        int transformedX = FountainPartOffsetTransform.rotatedX(
                                mirroredX,
                                mirroredZ,
                                rotation
                        );
                        int transformedZ = FountainPartOffsetTransform.rotatedZ(
                                mirroredX,
                                mirroredZ,
                                rotation
                        );
                        BlockPos resolvedAnchor = transformedPart.offset(
                                -transformedX,
                                -OFFSET_Y,
                                -transformedZ
                        );
                        assertEquals(transformedAnchor, resolvedAnchor);
                    }
                }
            }
        }
    }

    private static void assertRotatedOffset(int sourceX,
                                            int sourceZ,
                                            Rotation rotation,
                                            int expectedX,
                                            int expectedZ) {
        assertEquals(
                expectedX,
                FountainPartOffsetTransform.rotatedX(sourceX, sourceZ, rotation)
        );
        assertEquals(
                expectedZ,
                FountainPartOffsetTransform.rotatedZ(sourceX, sourceZ, rotation)
        );
    }

    private static void assertMirroredOffset(int sourceX,
                                             int sourceZ,
                                             Mirror mirror,
                                             int expectedX,
                                             int expectedZ) {
        assertEquals(
                expectedX,
                FountainPartOffsetTransform.mirroredX(sourceX, mirror)
        );
        assertEquals(
                expectedZ,
                FountainPartOffsetTransform.mirroredZ(sourceZ, mirror)
        );
    }
}
