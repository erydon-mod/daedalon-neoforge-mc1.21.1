package com.oliver.daedalon.block;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Upgrades old Large placements and removes orphaned parts when their chunks become available. */
public final class LouterionChunkRepair {
    private static final Map<ServerLevel, RepairQueue> QUEUES = new HashMap<>();

    private LouterionChunkRepair() { }

    public static void register() {
        ServerChunkEvents.CHUNK_LOAD.register(LouterionChunkRepair::queueLoadedChunk);
        ServerTickEvents.END_WORLD_TICK.register(LouterionChunkRepair::repairAvailable);
        ServerWorldEvents.UNLOAD.register((server, world) -> QUEUES.remove(world));
    }

    private static void queueLoadedChunk(ServerLevel world, LevelChunk chunk) {
        RepairQueue queue = QUEUES.get(world);
        if (queue != null) {
            Set<BlockPos> waiting = queue.waiting.remove(chunk.getPos().toLong());
            if (waiting != null) queue.ready.addAll(waiting);
        }
        LevelChunkSection[] sections = chunk.getSections();
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection section = sections[i];
            if (section == null || !section.maybeHas(LouterionChunkRepair::mayNeedRepair)) continue;
            if (queue == null) queue = QUEUES.computeIfAbsent(world, ignored -> new RepairQueue());
            int sectionY = world.getMinBuildHeight() + i * 16;
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        if (mayNeedRepair(section.getBlockState(x, y, z))) {
                            queue.ready.add(new BlockPos(chunk.getPos().getMinBlockX() + x, sectionY + y,
                                    chunk.getPos().getMinBlockZ() + z));
                        }
                    }
                }
            }
        }
    }

    private static boolean mayNeedRepair(BlockState state) {
        return LouterionBasinBlock.isLarge(state) || FountainBasinPartBlock.isLouterionPart(state);
    }

    private static void repairAvailable(ServerLevel world) {
        RepairQueue queue = QUEUES.get(world);
        if (queue == null || queue.ready.isEmpty()) return;
        Set<BlockPos> ready = Set.copyOf(queue.ready);
        queue.ready.clear();
        for (BlockPos pos : ready) {
            if (!world.hasChunkAt(pos)) continue;
            BlockState state = world.getBlockState(pos);
            if (LouterionBasinBlock.isLarge(state)) {
                var basin = (LouterionBasinBlock) state.getBlock();
                basin.occupyParts(world, pos);
                for (BlockPos offset : basin.geometry.largeOffsets) {
                    BlockPos target = pos.offset(offset);
                    if (!world.hasChunkAt(target)) queue.waitFor(target, pos);
                }
            } else if (FountainBasinPartBlock.isLouterionPart(state)) {
                BlockPos owner = FountainBasinPartBlock.anchorPos(pos, state);
                if (!world.hasChunkAt(owner)) {
                    queue.waitFor(owner, pos);
                } else if (FountainBasinPartBlock.resolveAnchorPos(world, pos, state) == null) {
                    BlockState released = state.getValue(FountainBasinPartBlock.WATERLOGGED)
                            ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
                    world.setBlock(pos, released, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
                }
            }
        }
    }

    private static final class RepairQueue {
        private final Set<BlockPos> ready = new HashSet<>();
        private final Map<Long, Set<BlockPos>> waiting = new HashMap<>();

        private void waitFor(BlockPos unloaded, BlockPos repair) {
            waiting.computeIfAbsent(ChunkPos.asLong(unloaded), ignored -> new HashSet<>()).add(repair);
        }
    }
}
