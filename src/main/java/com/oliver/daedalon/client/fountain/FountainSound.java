package com.oliver.daedalon.client.fountain;

import com.oliver.daedalon.block.FountainBasinBlock;
import com.oliver.daedalon.block.entity.FountainBasinBlockEntity;
import com.oliver.daedalon.client.FountainParticleOption;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.resources.ResourceLocation;

/** An original water clip; staggered voices cover its authored fade-in and fade-out. */
final class FountainSound extends AbstractTickableSoundInstance {
    private static final SoundEvent WATER = SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath("daedalon", "fountain_steady"));
    final FountainBasinBlockEntity basin;
    private int age;
    int age() { return age; }
    FountainSound(FountainBasinBlockEntity basin) {
        super(WATER, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        this.basin = basin;
        x = basin.getBlockPos().getX() + .5;
        y = basin.getBlockPos().getY() + 1;
        z = basin.getBlockPos().getZ() + .5;
        looping = false;
        delay = 0;
        volume = .22F + .04F * basin.bowlCount();
        pitch = .85F;
    }
    static boolean active(FountainBasinBlockEntity basin, Minecraft client) {
        var state = basin.getBlockState();
        return FountainParticleOption.isSoundEnabled() && !basin.isRemoved() && basin.getLevel() == client.level
                && client.getCameraEntity() != null && basin.bowlCount() > 0
                && state.getBlock() instanceof FountainBasinBlock && state.getValue(FountainBasinBlock.WATERLOGGED)
                && client.getCameraEntity().distanceToSqr(basin.getBlockPos().getX()+.5, basin.getBlockPos().getY()+1, basin.getBlockPos().getZ()+.5) < 16*16;
    }
    @Override public void tick() {
        if (++age >= 60 || !active(basin, Minecraft.getInstance())) stop();
    }
}
