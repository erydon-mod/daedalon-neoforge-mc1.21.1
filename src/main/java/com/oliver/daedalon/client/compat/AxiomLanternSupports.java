package com.oliver.daedalon.client.compat;

import com.oliver.daedalon.block.LanternSupport;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Selected cuboids use region coordinates, independently of the live world. */
final class AxiomLanternSupports {
    private final Map<Long, AABB> boxes = new ConcurrentHashMap<>();

    boolean set(int x, int y, int z, AABB box) {
        long key = BlockPos.asLong(x, y, z);
        AABB old = box == null ? boxes.remove(key) : boxes.put(key, box);
        return !java.util.Objects.equals(old, box);
    }

    Vec3 offset(int x, int y, int z, Direction facing) {
        AABB support = boxes.get(BlockPos.asLong(x - facing.getStepX(), y, z - facing.getStepZ()));
        return support == null ? Vec3.ZERO : LanternSupport.offset(support, facing);
    }

    void clear() { boxes.clear(); }
}
