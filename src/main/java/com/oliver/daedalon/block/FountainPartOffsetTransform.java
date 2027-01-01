package com.oliver.daedalon.block;

import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;

/** Pure horizontal transforms for persisted fountain proxy offsets. */
final class FountainPartOffsetTransform {
    private FountainPartOffsetTransform() {
    }

    static int rotatedX(int offsetX, int offsetZ, Rotation rotation) {
        return switch (rotation) {
            case NONE -> offsetX;
            case CLOCKWISE_90 -> -offsetZ;
            case CLOCKWISE_180 -> -offsetX;
            case COUNTERCLOCKWISE_90 -> offsetZ;
        };
    }

    static int rotatedZ(int offsetX, int offsetZ, Rotation rotation) {
        return switch (rotation) {
            case NONE -> offsetZ;
            case CLOCKWISE_90 -> offsetX;
            case CLOCKWISE_180 -> -offsetZ;
            case COUNTERCLOCKWISE_90 -> -offsetX;
        };
    }

    static int mirroredX(int offsetX, Mirror mirror) {
        return mirror == Mirror.FRONT_BACK ? -offsetX : offsetX;
    }

    static int mirroredZ(int offsetZ, Mirror mirror) {
        return mirror == Mirror.LEFT_RIGHT ? -offsetZ : offsetZ;
    }
}
