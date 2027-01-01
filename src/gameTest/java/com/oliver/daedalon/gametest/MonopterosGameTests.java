package com.oliver.daedalon.gametest;

import com.oliver.daedalon.block.MonopterosBlock;
import com.oliver.daedalon.block.MonopterosPartBlock;
import com.oliver.daedalon.block.LanternBlock;
import com.oliver.daedalon.item.DaedalonDebugProperties;
import com.oliver.daedalon.registry.DecorMaterial;
import com.oliver.daedalon.registry.ModBlocks;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.Items;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.ClipContext;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

public final class MonopterosGameTests {
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "monopteros_lighting", timeoutTicks = 160)
    public void roofBlocksLanternLightAndTheOpenUndersideStaysLit(GameTestHelper context) {
        var world = context.getLevel();
        var dome = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon", "aganite_monopteros_dome"));
        var lantern = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon", "aganite_georgian_lantern"))
                .defaultBlockState().setValue(LanternBlock.SIZE, LanternBlock.Size.SMALL);
        var fixtures = new ArrayList<DomeLightFixture>();
        BlockPos start = context.absolutePos(new BlockPos(104, 40, 104));
        for (var size : MonopterosBlock.Diameter.values()) {
            var fixture = new DomeLightFixture(start.east(32 * size.ordinal()), size);
            fixtures.add(fixture);
            world.removeBlock(fixture.anchor(), false);
            world.removeBlock(fixture.outsideLamp(), false);
            world.setBlock(fixture.insideLamp(), lantern, Block.UPDATE_ALL);
        }

        context.runAtTickTime(20, () -> {
            for (var fixture : fixtures) {
                checkLight(context, fixture.insideLamp(), 15, "Interior lantern lights the fixture", fixture);
                checkLight(context, fixture.crown(), fixture.openCrownLight(), "Uncovered crown gets direct block light", fixture);
                checkLight(context, fixture.opening(), 13, "Open underside receives the lantern", fixture);
                world.setBlock(fixture.anchor(),
                        dome.defaultBlockState().setValue(MonopterosBlock.DIAMETER, fixture.size()), Block.UPDATE_ALL);
            }
        });
        context.runAtTickTime(45, () -> {
            for (var fixture : fixtures) {
                int crown = world.getBrightness(LightLayer.BLOCK, fixture.crown());
                context.assertTrue(crown <= fixture.openCrownLight() - 5,
                        fixture.size() + "m roof should stop direct light through the stone, crown light was " + crown);
                checkLight(context, fixture.opening(), 13, "Light still reaches the underside through the opening", fixture);
                checkLight(context, fixture.insideLamp().above(), 14, "The lantern lights the cavity", fixture);
                System.out.printf("Monopteros %sm block light at crown: %d uncovered, %d with roof; opening: 13%n",
                        fixture.size(), fixture.openCrownLight(), crown);
                world.removeBlock(fixture.insideLamp(), false);
                world.setBlock(fixture.outsideLamp(), Blocks.GLOWSTONE.defaultBlockState(), Block.UPDATE_ALL);
            }
        });
        context.runAtTickTime(70, () -> {
            for (var fixture : fixtures) {
                checkLight(context, fixture.crown(), 13, "An exterior lamp can still light the crown", fixture);
                world.removeBlock(fixture.outsideLamp(), false);
                world.removeBlock(fixture.anchor(), false);
                world.setBlock(fixture.insideLamp(), lantern, Block.UPDATE_ALL);
            }
        });
        context.runAtTickTime(95, () -> {
            for (var fixture : fixtures) {
                checkLight(context, fixture.crown(), fixture.openCrownLight(), "Removing the dome clears the old light barrier", fixture);
                world.removeBlock(fixture.insideLamp(), false);
            }
            context.succeed();
        });
    }

    private static void checkLight(GameTestHelper context, BlockPos pos, int expected, String stage, DomeLightFixture fixture) {
        int actual = context.getLevel().getBrightness(LightLayer.BLOCK, pos);
        context.assertTrue(actual == expected, fixture.size() + "m: " + stage + " (expected " + expected + ", got " + actual + ")");
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, batch = "monopteros_lighting", timeoutTicks = 160)
    public void savedRoofPartsUpgradeAndResizeWithoutLeavingOldLight(GameTestHelper context) {
        var world = context.getLevel();
        var dome = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon", "aganite_monopteros_dome"));
        BlockPos nearby = context.absolutePos(new BlockPos(176, 40, 220));
        BlockPos anchor = new BlockPos(nearby.getX() | 15, nearby.getY(), nearby.getZ());
        var fixture = new DomeLightFixture(anchor, MonopterosBlock.Diameter.SIX);
        world.removeBlock(anchor, false);
        world.setBlock(anchor, dome.defaultBlockState(), Block.UPDATE_ALL);
        var chunks = new HashSet<ChunkPos>();
        for (BlockPos part : parts(world, anchor)) {
            chunks.add(new ChunkPos(part));
            world.setBlock(part, world.getBlockState(part).setValue(MonopterosPartBlock.LIGHT_PROFILE, 0),
                    Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }
        context.assertTrue(chunks.size() >= 2, "The legacy roof must span a chunk edge");
        world.setBlock(fixture.insideLamp(), Blocks.GLOWSTONE.defaultBlockState(), Block.UPDATE_ALL);
        context.runAtTickTime(20, () -> {
            checkLight(context, fixture.crown(), fixture.openCrownLight(), "Legacy parts initially pass direct light", fixture);
            for (ChunkPos chunk : chunks) {
                var pos = new BlockPos(chunk.getMinBlockX(), anchor.getY(), chunk.getMinBlockZ());
                ServerChunkEvents.CHUNK_LOAD.invoker().onChunkLoad(world, world.getChunkAt(pos));
            }
        });
        context.runAtTickTime(45, () -> {
            context.assertTrue(parts(world, anchor).stream().allMatch(
                    pos -> world.getBlockState(pos).getValue(MonopterosPartBlock.LIGHT_PROFILE) == 2),
                    "Saved helpers on both sides of the chunk edge should adopt the owner's 6m profile");
            context.assertTrue(world.getBrightness(LightLayer.BLOCK, fixture.crown()) <= 7,
                    "Upgrading an already lit roof should remove old light above the crown");
            world.setBlock(anchor, dome.defaultBlockState()
                    .setValue(MonopterosBlock.DIAMETER, MonopterosBlock.Diameter.EIGHT), Block.UPDATE_ALL);
        });
        context.runAtTickTime(70, () -> {
            context.assertTrue(parts(world, anchor).stream().allMatch(
                    pos -> world.getBlockState(pos).getValue(MonopterosPartBlock.LIGHT_PROFILE) == 3),
                    "Resizing should refresh existing helpers as well as create new ones");
            context.assertTrue(world.getBrightness(LightLayer.BLOCK, anchor.above(5)) <= 6,
                    "The enlarged roof should block direct light through its new crown");
            checkLight(context, fixture.opening(), 13, "The larger roof keeps the opening lit", fixture);
            world.removeBlock(fixture.insideLamp(), false);
            world.removeBlock(anchor, false);
            context.succeed();
        });
    }

    private record DomeLightFixture(BlockPos anchor, MonopterosBlock.Diameter size) {
        BlockPos insideLamp() { return anchor.above(); }
        BlockPos opening() { return anchor.below(); }
        BlockPos crown() { return anchor.above(size.height); }
        BlockPos outsideLamp() { return crown().above(2); }
        int openCrownLight() { return 16 - size.height; }
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void domesDoNotEmitBreakParticles(GameTestHelper context) {
        for (BlockState part : ModBlocks.monopterosPart().getStateDefinition().getPossibleStates()) {
            context.assertTrue(!part.shouldSpawnTerrainParticles(), "Invisible cells must not emit Aganite fallback particles");
        }
        int owners = 0;
        for (Block block : BuiltInRegistries.BLOCK) {
            if (!(block instanceof MonopterosBlock)) continue;
            owners++;
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                context.assertTrue(!state.shouldSpawnTerrainParticles(), "Every dome material and diameter must suppress breaking debris");
            }
        }
        context.assertTrue(owners == 55, "Check all stone, aged stone and bronze domes");
        context.succeed();
    }
    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE,timeoutTicks=400)
    public void ownerlessPartDoesNotBlockNewDomeShell(GameTestHelper context) {
        var world=context.getLevel();
        BlockPos anchor=context.absolutePos(new BlockPos(140,10,140));
        BlockPos staleCell=anchor.offset(0,1,3);
        Block dome=BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon","glacium_aged_monopteros_dome"));
        BlockState domeState=dome.defaultBlockState().setValue(MonopterosBlock.DIAMETER,MonopterosBlock.Diameter.SIX);

        // The distant fixture is outside the structure reset. A previous failed run can leave the owner here.
        world.removeBlock(anchor, false);
        // This saved part points to a missing older owner one block lower and south.
        world.setBlock(staleCell,ModBlocks.monopterosPart().stateForOffset(new BlockPos(0,2,2)),Block.UPDATE_ALL);
        context.assertTrue(MonopterosPartBlock.resolveAnchorPos(world,staleCell,world.getBlockState(staleCell))==null,
                "Fixture must be an ownerless saved interaction cell");
        context.assertTrue(MonopterosBlock.canOccupy(world,anchor,domeState),
                "An ownerless interaction cell must not block a replacement dome");

        context.assertTrue(world.setBlock(anchor,domeState,Block.UPDATE_ALL),
                "The new dome must actually be placed to repair an ownerless interaction cell");
        BlockState repaired=world.getBlockState(staleCell);
        context.assertTrue(anchor.equals(MonopterosPartBlock.resolveAnchorPos(world,staleCell,repaired)),
                "Placement must replace the stale cell with the new dome's interaction shell");
        var actual = new java.util.HashSet<>(parts(world, anchor));
        var required = new java.util.HashSet<BlockPos>();
        for (var offset : BlockPos.betweenClosed(-4, 0, -4, 4, 5, 4)) {
            if (!offset.equals(BlockPos.ZERO) && !com.oliver.daedalon.block.DecorAssemblyShapes.part(
                    world, anchor, domeState, offset.getX(), offset.getY(), offset.getZ(), true).isEmpty()) {
                required.add(anchor.offset(offset));
            }
        }
        context.assertTrue(actual.equals(required), "The 6m dome must create each occupied interaction cell");
        world.removeBlock(anchor,false);
        context.assertTrue(parts(world,anchor).isEmpty(),"Removal must clear the repaired interaction shell");
        context.succeed();
    }
    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE,timeoutTicks=400)
    public void flushCrownsAcceptBlocksAndEveryBronzeFinial(GameTestHelper context) {
        var world=context.getLevel();
        BlockPos anchor=context.absolutePos(new BlockPos(110,10,110));
        var player=context.makeMockServerPlayerInLevel();
        player.setPos(Vec3.atCenterOf(anchor.offset(12,8,12)));
        Block dome=BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon","bronze_monopteros_dome"));
        String[] crowns={"minecraft:stone","daedalon:bronze_balanos_finial","daedalon:bronze_kynara_finial",
                "daedalon:bronze_phlox_finial","daedalon:bronze_sphaira_finial","daedalon:bronze_strobilos_finial"};
        for (var size:MonopterosBlock.Diameter.values()) {
            world.setBlock(anchor,dome.defaultBlockState().setValue(MonopterosBlock.DIAMETER,size),Block.UPDATE_ALL);
            BlockPos target=anchor.above(size.height);
            Vec3 crown=Vec3.atLowerCornerOf(target).add(.5,0,.5);
            for (String id:crowns) for (String finialSize:new String[]{"small","large"}) {
                // Emulate an existing save's now-empty built-in ornament cell.
                world.setBlock(target,ModBlocks.monopterosPart().stateForOffset(new BlockPos(0,size.height,0)),Block.UPDATE_ALL);
                BlockHitResult hit=world.clip(new ClipContext(crown.add(0,3,0),crown.add(0,-1,0),
                        ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,player));
                context.assertTrue(hit.getDirection()==Direction.UP && hit.getBlockPos().equals(target.below()),"Crown ray must hit the highest occupied block's top: "+size);
                context.assertTrue(Math.abs(hit.getLocation().y-crown.y)<1e-6,"Crown shape must end exactly at the integer mesh height");
                Block block=BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
                context.assertTrue(block!=Blocks.AIR,"Missing crown block: "+id);
                ItemStack stack=block.asItem().getDefaultInstance();
                TestComponents.state(stack, "size",finialSize);
                player.setItemInHand(InteractionHand.MAIN_HAND,stack);
                var result=stack.useOn(new UseOnContext(player,InteractionHand.MAIN_HAND,hit));
                context.assertTrue(result.consumesAction() && world.getBlockState(target).is(block),"Normal placement must replace the old ornament cell with "+id);
                context.assertTrue(world.getBlockState(anchor).is(dome),"Placing a crown must preserve its roof");
                world.removeBlock(target,false);
            }
            // The old tallest 8m ornament occupied Y=5; edits/removal clean it too.
            BlockPos legacy=anchor.above(5);
            world.setBlock(legacy,ModBlocks.monopterosPart().stateForOffset(new BlockPos(0,5,0)),Block.UPDATE_ALL);
            world.removeBlock(anchor,false);
            context.assertTrue(parts(world,anchor).isEmpty(),"Removal must clear legacy ornament cells");
        }
        context.succeed();
    }
    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE,timeoutTicks=400)
    public void diametersHollowInteriorRemoteRimAndDebugStick(GameTestHelper context) {
        var world=context.getLevel();
        BlockPos anchor=context.absolutePos(new BlockPos(80,10,80));
        var player=context.makeMockServerPlayerInLevel();
        world.getServer().getPlayerList().getOps().add(new ServerOpListEntry(player.getGameProfile(),4,false));
        player.setGameMode(GameType.CREATIVE);
        ItemStack stick=Items.DEBUG_STICK.getDefaultInstance();
        player.setItemInHand(InteractionHand.MAIN_HAND,stick);
        for (DecorMaterial material:DecorMaterial.values()) for (boolean aged:new boolean[]{false,true}) {
            Block b=BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon",material.id()+(aged?"_aged":"")+"_monopteros_dome"));
            context.assertTrue(b instanceof MonopterosBlock,"Missing stone dome");
            context.assertTrue(b.getStateDefinition().getPossibleStates().size()==3,"Only three diameter states are needed");
        }
        Block block=BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon","bronze_monopteros_dome"));
        context.assertTrue(block instanceof MonopterosBlock,"Missing bronze dome");
        context.assertTrue(block.defaultBlockState().getValue(MonopterosBlock.DIAMETER)==MonopterosBlock.Diameter.SIX,"Default diameter must be 6m");
        for (var size:MonopterosBlock.Diameter.values()) {
            world.setBlock(anchor,block.defaultBlockState().setValue(MonopterosBlock.DIAMETER,size),Block.UPDATE_ALL);
            List<BlockPos> parts=parts(world,anchor);
            context.assertTrue(!parts.isEmpty(),"The remote rim needs interaction cells");
            context.assertTrue(world.getBlockEntity(anchor)==null,"No dome block entity");
            for (BlockPos pos:parts) context.assertTrue(world.getBlockEntity(pos)==null,"No part block entity");
            context.assertTrue(world.getBlockState(anchor.above()).isAir(),"The inside must stay hollow");
            Vec3 start=Vec3.atLowerCornerOf(anchor).add(.5,.125,size.metres/2.0+2);
            Vec3 end=Vec3.atLowerCornerOf(anchor).add(.5,.125,.5);
            BlockHitResult hit=world.clip(new ClipContext(start,end,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,player));
            context.assertTrue(world.getBlockState(hit.getBlockPos()).getBlock() instanceof MonopterosPartBlock,"Vanilla ray must select the outer rim");
            context.assertTrue(MonopterosPartBlock.resolveAnchorPos(world,hit.getBlockPos(),world.getBlockState(hit.getBlockPos())).equals(anchor),"Remote rim must resolve the dome");
            var collision=world.getBlockState(hit.getBlockPos()).getCollisionShape(world,hit.getBlockPos());
            context.assertTrue(!collision.isEmpty(),"Outer rim collision must be present");
            BlockState selected=world.getBlockState(hit.getBlockPos());
            context.assertTrue(selected.getBlock().getCloneItemStack(world,hit.getBlockPos(),selected).is(block.asItem()),"Pick block must return the bronze dome");
            world.removeBlock(anchor,false);
            context.assertTrue(parts(world,anchor).isEmpty(),"Removal must clear every owned cell");
        }
        world.setBlock(anchor,block.defaultBlockState(),Block.UPDATE_ALL);
        for (int i=0;i<9;i++) {
            BlockPos part=parts(world,anchor).get(0);
            BlockHitResult hit=new BlockHitResult(Vec3.atCenterOf(part),Direction.UP,part,false);
            stick.useOn(new UseOnContext(player,InteractionHand.MAIN_HAND,hit));
            var expected=new MonopterosBlock.Diameter[]{MonopterosBlock.Diameter.EIGHT,MonopterosBlock.Diameter.FOUR,MonopterosBlock.Diameter.SIX}[i%3];
            context.assertTrue(world.getBlockState(anchor).getValue(MonopterosBlock.DIAMETER)==expected,"Debug stick must cycle 4/6/8 from the remote rim");
        }
        // The 8m rim may intersect a neighbouring build.
        BlockPos obstacle=anchor.offset(4,1,0);
        world.setBlock(obstacle,Blocks.STONE.defaultBlockState(),Block.UPDATE_ALL);
        context.assertTrue(MonopterosBlock.canOccupy(world,anchor,block.defaultBlockState().setValue(MonopterosBlock.DIAMETER,MonopterosBlock.Diameter.EIGHT)),"Expansion must not overwrite a neighbouring build");
        BlockPos part=parts(world,anchor).get(0);
        stick.useOn(new UseOnContext(player,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(part),Direction.UP,part,false)));
        context.assertTrue(world.getBlockState(anchor).getValue(MonopterosBlock.DIAMETER)==MonopterosBlock.Diameter.EIGHT,"The diameter edit must grow around the occupied rim");
        context.assertTrue(world.getBlockState(obstacle).is(Blocks.STONE),"Obstacle must remain intact");
        world.removeBlock(obstacle,false);
        part=parts(world,anchor).get(0);
        var partState=world.getBlockState(part);
        partState.getBlock().playerWillDestroy(world,part,partState,player);
        world.removeBlock(part,false);
        context.assertTrue(world.getBlockState(anchor).isAir() && parts(world,anchor).isEmpty(),"Breaking any rim cell must remove one complete dome");
        context.succeed();
    }
    private static List<BlockPos> parts(net.minecraft.world.level.Level world,BlockPos anchor) {
        List<BlockPos> parts=new ArrayList<>();
        for (int y=0;y<6;y++) for (int x=-4;x<=4;x++) for (int z=-4;z<=4;z++) {
            BlockPos pos=anchor.offset(x,y,z);
            if (MonopterosPartBlock.isOwnedBy(world.getBlockState(pos),pos,anchor)) parts.add(pos);
        }
        return parts;
    }
}
