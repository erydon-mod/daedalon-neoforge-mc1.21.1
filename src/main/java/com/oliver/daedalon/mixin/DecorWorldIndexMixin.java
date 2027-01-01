package com.oliver.daedalon.mixin;

import com.oliver.daedalon.block.FinialRaycast;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Empty worlds only read a null reference when Minecraft queries rays or entity motion. */
@Mixin(Level.class)
abstract class DecorWorldIndexMixin implements FinialRaycast.IndexedWorld {
    @Unique private volatile FinialRaycast.Index daedalon$overhangs;

    public FinialRaycast.Index daedalon$index(boolean create) {
        var index=daedalon$overhangs;
        if (index==null && create) synchronized (this) {
            index=daedalon$overhangs;
            if (index==null) daedalon$overhangs=index=new FinialRaycast.Index();
        }
        return index;
    }

    public void daedalon$clearIndex() { daedalon$overhangs=null; }
}
