package com.oliver.daedalon.mixin;

import com.oliver.daedalon.block.DecorOverhangs;
import com.oliver.daedalon.block.EntasisColumnBlock;
import com.oliver.daedalon.block.EntasisSectionUpdates;
import com.oliver.daedalon.block.FinialRaycast;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.network.FriendlyByteBuf;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunkSection.class)
abstract class DecorSectionMixin implements FinialRaycast.Section {
    @Unique private Level daedalon$world;
    @Unique private int daedalon$x, daedalon$y, daedalon$z;

    public void daedalon$locate(Level world,int x,int y,int z) {
        daedalon$world=world;
        daedalon$x=x; daedalon$y=y; daedalon$z=z;
    }

    @Inject(method="read",at=@At("RETURN"))
    private void daedalon$replace(FriendlyByteBuf data,CallbackInfo ci) {
        if (daedalon$world!=null)
            FinialRaycast.replaceSection(daedalon$world,daedalon$x,daedalon$y,daedalon$z,(LevelChunkSection)(Object)this);
    }

    // WorldChunk and Axiom both eventually write here. Unattached generation sections are scanned on chunk load.
    @Inject(method="setBlockState(IIILnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;",at=@At("RETURN"))
    private void daedalon$changed(int x,int y,int z,BlockState next,boolean lock,CallbackInfoReturnable<BlockState> ci) {
        if (daedalon$world==null) return;
        var prior=ci.getReturnValue();
        if (daedalon$world instanceof ServerLevel serverWorld
                && (next.getBlock() instanceof EntasisColumnBlock || prior.getBlock() instanceof EntasisColumnBlock)) {
            EntasisSectionUpdates.changed(serverWorld, daedalon$x + x, daedalon$y + y, daedalon$z + z);
        }
        if (prior!=next && (DecorOverhangs.candidate(prior) || DecorOverhangs.candidate(next)))
            FinialRaycast.update(daedalon$world,new BlockPos(daedalon$x+x,daedalon$y+y,daedalon$z+z),next);
    }
}
