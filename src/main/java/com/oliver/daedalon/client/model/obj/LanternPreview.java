package com.oliver.daedalon.client.model.obj;

import com.oliver.daedalon.block.LanternBlock;
import com.oliver.daedalon.block.LanternPlacement;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** Material-independent Axiom assembly key; inventory icons still use the pier body. */
public record LanternPreview(LanternBlock.Mount mount, LanternBlock.Size size,
                             Direction facing, int chainCount, boolean canopy, boolean lit, Vec3 supportOffset) {
    public LanternPreview(LanternBlock.Mount mount, LanternBlock.Size size,
                          Direction facing, int chainCount, boolean canopy, boolean lit) {
        this(mount, size, facing, chainCount, canopy, lit, Vec3.ZERO);
    }
    public LanternPreview {
        supportOffset = supportOffset == null ? Vec3.ZERO : supportOffset;
        if (!facing.getAxis().isHorizontal()) throw new IllegalArgumentException("Horizontal lantern facing required");
        chainCount = mount == LanternBlock.Mount.HANGING
                ? Math.max(0, Math.min(LanternPlacement.MAX_CHAIN, chainCount)) : 0;
        if (mount != LanternBlock.Mount.HANGING) canopy = false;
    }

    public static LanternPreview of(BlockState state, int chainCount, boolean canopy) {
        return of(state, chainCount, canopy, Vec3.ZERO);
    }

    public static LanternPreview of(BlockState state, int chainCount, boolean canopy, Vec3 offset) {
        return state != null && state.getBlock() instanceof LanternBlock
                ? new LanternPreview(state.getValue(LanternBlock.MOUNT), state.getValue(LanternBlock.SIZE),
                state.getValue(LanternBlock.FACING), chainCount, canopy, state.getValue(LanternBlock.LIT), offset) : null;
    }
}
