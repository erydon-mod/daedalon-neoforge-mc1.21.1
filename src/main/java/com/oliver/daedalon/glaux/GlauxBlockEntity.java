package com.oliver.daedalon.glaux;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

/** No server tick, transcript or player information is stored on the sculpture. */
public final class GlauxBlockEntity extends BlockEntity {
    // Covers the off-centre head throughout its turn, tilt and feather poses.
    public static final AABB HEAD_RENDER_BOUNDS = new AABB(-.40, 1.14, -.40, 1.40, 2.12, 1.40);

    private final AABB renderBounds;
    public GlauxBlockEntity(BlockPos pos, BlockState state) {
        super(GlauxRegistry.blockEntityType(), pos, state);
        renderBounds = HEAD_RENDER_BOUNDS.move(pos);
    }
    public AABB renderBounds(){return renderBounds;}
}
