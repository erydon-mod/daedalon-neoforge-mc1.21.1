package com.oliver.daedalon.glaux;

import com.oliver.daedalon.block.MeshVoxelShapes;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;

/** Shared server collision uses the authored neutral head. Its client-only pose is different for each viewer. */
public final class GlauxShape {
    private static final VoxelShape[][] SHAPES = create();
    private static final AABB[] BOUNDS = new AABB[4];

    static {
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            BOUNDS[facing.get2DDataValue()] = get(false, facing).bounds()
                    .minmax(get(true, facing).bounds().move(0, 1, 0));
        }
    }

    public static AABB bounds(Direction facing) {
        return BOUNDS[facing.get2DDataValue()];
    }

    private GlauxShape() {}

    public static VoxelShape get(boolean upper, Direction facing) {
        return SHAPES[upper ? 1 : 0][facing.get2DDataValue()];
    }

    private static VoxelShape[][] create() {
        VoxelShape[][] shapes = new VoxelShape[2][4];
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            int turns = facing.get2DDataValue() * 2;
            shapes[0][facing.get2DDataValue()] = posed("glaux_body_lower", turns);
            shapes[1][facing.get2DDataValue()] = Shapes.joinUnoptimized(posed("glaux_body_upper", turns),
                    posed("glaux_head_near", turns), BooleanOp.OR);
        }
        return shapes;
    }

    private static VoxelShape posed(String mesh, int turns) {
        return MeshVoxelShapes.pose(mesh, turns, 1, 1, 1, .5, 0, .5);
    }
}
