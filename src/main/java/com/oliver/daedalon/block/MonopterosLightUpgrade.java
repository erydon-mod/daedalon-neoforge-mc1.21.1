package com.oliver.daedalon.block;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerWorldEvents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Fills in missing light profiles as old roof chunks become available. */
public final class MonopterosLightUpgrade {
    private static final Map<ServerLevel, Pending> WORLDS = new HashMap<>();

    private MonopterosLightUpgrade() { }

    public static void register() {
        ServerChunkEvents.CHUNK_LOAD.register(MonopterosLightUpgrade::collectLegacyParts);
        ServerTickEvents.END_WORLD_TICK.register(MonopterosLightUpgrade::upgradeReadyParts);
        ServerWorldEvents.UNLOAD.register((server, world) -> WORLDS.remove(world));
    }

    private static boolean isLegacy(BlockState state) {
        return state.getBlock() instanceof MonopterosPartBlock && state.getValue(MonopterosPartBlock.LIGHT_PROFILE) == 0;
    }

    private static void collectLegacyParts(ServerLevel world, LevelChunk chunk) {
        Pending pending = WORLDS.get(world);
        ChunkPos chunkPos = chunk.getPos();
        if (pending != null) {
            Set<BlockPos> waiting = pending.awaitingOwner.remove(chunkPos.toLong());
            if (waiting != null) pending.ready.addAll(waiting);
        }

        LevelChunkSection[] sections = chunk.getSections();
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection section = sections[i];
            if (section.hasOnlyAir() || !section.maybeHas(MonopterosLightUpgrade::isLegacy)) continue;
            if (pending == null) pending = WORLDS.computeIfAbsent(world, ignored -> new Pending());
            int sectionY = world.getMinBuildHeight() + i * 16;
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        if (isLegacy(section.getBlockState(x, y, z))) {
                            pending.ready.add(new BlockPos(chunkPos.getMinBlockX() + x, sectionY + y, chunkPos.getMinBlockZ() + z));
                        }
                    }
                }
            }
        }
    }

    private static void upgradeReadyParts(ServerLevel world) {
        Pending pending = WORLDS.get(world);
        if (pending == null || pending.ready.isEmpty()) return;
        Set<BlockPos> ready = Set.copyOf(pending.ready);
        pending.ready.clear();
        for (BlockPos pos : ready) {
            if (!world.hasChunkAt(pos)) continue;
            BlockState part = world.getBlockState(pos);
            if (!isLegacy(part)) continue;
            BlockPos anchor = MonopterosPartBlock.anchorPos(pos, part);
            if (!world.hasChunkAt(anchor)) {
                pending.awaitingOwner.computeIfAbsent(new ChunkPos(anchor).toLong(), ignored -> new HashSet<>()).add(pos);
                continue;
            }

            BlockState owner = world.getBlockState(anchor);
            if (!(owner.getBlock() instanceof MonopterosBlock)) continue;
            MonopterosBlock.Diameter diameter = owner.getValue(MonopterosBlock.DIAMETER);
            if (MonopterosGeometry.part(diameter, pos.getX() - anchor.getX(), pos.getY() - anchor.getY(),
                    pos.getZ() - anchor.getZ()).isEmpty()) continue;
            BlockState upgraded = MonopterosPartBlock.withLightProfile(part, diameter);
            world.setBlock(pos, upgraded, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
    }

    private static final class Pending {
        private final Set<BlockPos> ready = new HashSet<>();
        private final Map<Long, Set<BlockPos>> awaitingOwner = new HashMap<>();
    }
}
