package com.oliver.daedalon.gametest;

import com.oliver.daedalon.options.OptionPolicy;
import com.oliver.daedalon.options.Options;

import com.oliver.daedalon.block.LanternBlock;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;

/** Exercise the same server transition checks as a submitted Creative draft. */
public final class LinkedEditGameTest {
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void lanternOwner(GameTestHelper test) {
        var world = test.getLevel();
        var base = test.absolutePos(new BlockPos(2, 2, 2));
        var part = base.above();
        var player = test.makeMockServerPlayerInLevel();
        player.setPos(base.getX() + 1.5, base.getY(), base.getZ() + 0.5);
        var lamp = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("daedalon:glacium_aged_gothic_lantern"));
        var bright = lamp.defaultBlockState();
        var low = LanternBlock.withLight(bright, LanternBlock.Light.LOW);
        world.setBlock(base, bright, Block.UPDATE_ALL);
        test.assertTrue(OptionPolicy.anchor(world, part).equals(base), "Missing lantern owner");
        int original = Block.getId(bright);
        int[] path = {Block.getId(low)};
        test.assertTrue(!Options.apply(player, world, part, part, original, path), "Incorrect owner was accepted");
        test.assertTrue(Options.apply(player, world, part, base, original, path), "Upper-cell edit was rejected");
        test.assertTrue(world.getBlockState(base) == low, "Owner did not retain the low setting");
        test.assertTrue(!Options.apply(player, world, part, base, original, path), "Stale edit was accepted");
        int[] restore = {original};
        test.assertTrue(Options.apply(player, world, part, base, Block.getId(low), restore), "Restore failed");
        test.assertTrue(world.getBlockState(base) == bright, "Saved lantern fields did not round-trip");
        test.succeed();
    }
}
