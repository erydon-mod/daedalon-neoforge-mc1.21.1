package com.oliver.daedalon.block;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.item.Items;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.EmptyBlockGetter;

/** Representative selection bounds, without querying a live world or helper cells. */
public final class DecorPreviewBounds {
    private DecorPreviewBounds() {}

    public static boolean supports(BlockState state) {
        return state != null && state.getBlock().asItem() != Items.AIR
                && BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals("daedalon");
    }

    public static AABB bounds(BlockState state) {
        if (state.getBlock() instanceof CapitalBlock capital) {
            return capital.renderedBounds(state);
        }
        if (state.getBlock() instanceof LanternBlock lantern) {
            return LanternGeometry.fullShape(lantern.style(),state.getValue(LanternBlock.MOUNT),state.getValue(LanternBlock.SIZE),state.getValue(LanternBlock.FACING),state.getValue(LanternBlock.CANOPY)).bounds();
        }
        if (state.getBlock() instanceof MonopterosBlock) {
            var size = state.getValue(MonopterosBlock.DIAMETER);
            double radius = size.metres * .5;
            return new AABB(.5 - radius, 0, .5 - radius, .5 + radius, size.height, .5 + radius);
        }
        if (state.getBlock() instanceof SizedDecorBlock) {
            // XL collision is split among helper cells; the preview represents the complete monument.
            return SizedDecorBlock.fullShape(state).bounds();
        }
        if (state.getBlock() instanceof LouterionBasinBlock) {
            return LouterionBasinBlock.fullCollisionShape(state).bounds();
        }
        // A copied region already supplies the persisted join; no neighbour refresh is needed.
        if (state.getBlock() instanceof FriezeBlock
                && state.getValue(FriezeBlock.MANUAL_CORNER) == FriezeBlock.CornerMode.AUTOMATIC) {
            state = state.setValue(FriezeBlock.MANUAL_CORNER, FriezeBlock.CornerMode.CORNER);
        }
        var shape = state.getBlock() instanceof FountainBasinBlock basin
                ? FountainBasinBlock.collisionShape(basin.style(), state.getValue(FountainBasinBlock.SIZE))
                : ((com.oliver.daedalon.mixin.AuthoredCollisionAccessor) state.getBlock()).daedalon$authoredCollision(state, EmptyBlockGetter.INSTANCE,
                        BlockPos.ZERO, CollisionContext.empty());
        return shape.isEmpty() ? new AABB(0, 0, 0, 1, 1, 1) : shape.bounds();
    }
}
