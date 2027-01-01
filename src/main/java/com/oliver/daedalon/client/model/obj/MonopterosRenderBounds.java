package com.oliver.daedalon.client.model.obj;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.SectionPos;

/** Expands only sections which emitted an overhanging decor mesh, never the global view distance.
 * Reads use an immutable primitive-key snapshot: no locks, allocations or world queries
 * during frustum checks. Stale bounds are conservatively retained until chunk unload.
 */
public final class MonopterosRenderBounds {
    private static volatile Long2ObjectMap<AABB> sections = Long2ObjectMaps.emptyMap();

    private MonopterosRenderBounds() {}

    public static void register() {
        ClientChunkEvents.CHUNK_UNLOAD.register((world, chunk) -> forgetChunk(chunk.getPos().x, chunk.getPos().z));
    }

    public static synchronized void mark(BlockPos pos) {
        int x=pos.getX()>>4, y=pos.getY()>>4, z=pos.getZ()>>4;
        long key=SectionPos.asLong(x,y,z);
        AABB roof=new AABB(x*16-4.125,y*16-1.125,z*16-4.125,
                x*16+20.125,y*16+23.125,z*16+20.125);
        AABB previous=sections.get(key);
        if(contains(previous,roof)) return;
        Long2ObjectMap<AABB> updated=new Long2ObjectOpenHashMap<>(sections);
        // Cover the largest 8m roof at every owner position in this section.
        updated.put(key,previous==null ? roof : previous.minmax(roof));
        sections=updated;
    }

    public static synchronized void mark(BlockPos pos,AABB localBounds) {
        int x=pos.getX()>>4,y=pos.getY()>>4,z=pos.getZ()>>4;
        long key=SectionPos.asLong(x,y,z);
        AABB actual=localBounds.move(pos),previous=sections.get(key);
        if(contains(previous,actual)) return;
        AABB section=previous==null ? new AABB(x*16,y*16,z*16,x*16+16,y*16+16,z*16+16) : previous;
        Long2ObjectMap<AABB> updated=new Long2ObjectOpenHashMap<>(sections);
        updated.put(key,section.minmax(actual));
        sections=updated;
    }

    private static boolean contains(AABB outer,AABB inner) {
        return outer!=null && outer.minX<=inner.minX && outer.minY<=inner.minY && outer.minZ<=inner.minZ
                && outer.maxX>=inner.maxX && outer.maxY>=inner.maxY && outer.maxZ>=inner.maxZ;
    }

    /** Sodium's viewport takes integer centres; expand either side after rounding down. */
    public static int frustumCentre(double min,double max) { return (int)Math.floor((min+max)*.5); }
    public static float frustumExtent(double min,double max,int centre) {
        double required=Math.max(max-centre,centre-min);
        float extent=(float)required;
        return extent<required ? Math.nextUp(extent) : extent;
    }

    public static AABB get(int sectionX,int sectionY,int sectionZ) {
        return sections.get(SectionPos.asLong(sectionX,sectionY,sectionZ));
    }

    public static synchronized void forgetChunk(int x,int z) {
        if (sections.isEmpty()) return;
        Long2ObjectMap<AABB> updated=new Long2ObjectOpenHashMap<>(sections);
        updated.keySet().removeIf((long key) -> SectionPos.x(key)==x && SectionPos.z(key)==z);
        sections=updated;
    }

    public static synchronized void clear() { sections=Long2ObjectMaps.emptyMap(); }
}
