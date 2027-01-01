package com.oliver.daedalon.gametest;

import com.oliver.daedalon.block.*;
import com.oliver.daedalon.glaux.GlauxBlock;
import com.oliver.daedalon.glaux.GlauxRegistry;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.entity.Entity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;

import java.util.concurrent.atomic.AtomicInteger;

/** Exercises the real world iterator and DDA, including direct editor writes and occupied proxy cells. */
public final class DecorOverhangGameTests {
    private static final int FLAGS=Block.UPDATE_CLIENTS|Block.UPDATE_KNOWN_SHAPE;
    private static final ThreadLocal<AtomicInteger> COLLISION_READS = new ThreadLocal<>();

    /** Simulates a global collision hook which reads the owner block from the supplied world. */
    public static void onCollisionShape(BlockGetter view, BlockPos pos) {
        AtomicInteger reads = COLLISION_READS.get();
        if (reads != null && view instanceof Level world) {
            reads.incrementAndGet();
            world.getBlockState(pos);
        }
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void chunkLoadIndexesBenchWithoutReenteringTheWorld(GameTestHelper context) {
        var world = context.getLevel();
        var base = context.absolutePos(new BlockPos(4, 26, 4));
        var owner = new BlockPos((base.getX() & ~15) + 15, base.getY(), base.getZ());
        var bench = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon", "aganite_hedra")).defaultBlockState()
                .setValue(BenchBlock.FACING, Direction.SOUTH).setValue(BenchBlock.WIDTH, 4);
        var chunk = world.getChunkAt(owner);
        world.setBlock(owner, bench, FLAGS);
        try {
            var cell = owner.east();
            var above = Vec3.atCenterOf(cell).add(0, 2, 0);
            var below = above.add(0, -4, 0);
            var air = Blocks.AIR.defaultBlockState();
            FinialRaycast.forgetChunk(world, chunk.getPos().x, chunk.getPos().z);
            context.assertTrue(FinialRaycast.closest(world, above, below, cell, air, null) == null,
                    "The owner must be absent from the index before reloading the chunk");
            var reads = new AtomicInteger();
            COLLISION_READS.set(reads);
            try {
                bench.getCollisionShape(world, owner, CollisionContext.empty());
                context.assertTrue(reads.getAndSet(0) > 0, "The test collision hook must see an ordinary live-world query");
                // This already-published chunk lets a buggy callback return instead of hanging the test server.
                FinialRaycast.loadChunk(world, chunk);
                context.assertTrue(reads.get() == 0, "Chunk indexing let a collision hook request a chunk still being loaded");
            } finally {
                COLLISION_READS.remove();
            }
            var expected = bench.getShape(world, owner).clip(above, below, owner);
            var hit = FinialRaycast.closest(world, above, below, cell, air, null);
            context.assertTrue(expected != null && hit != null && hit.getBlockPos().equals(owner)
                            && hit.getLocation().distanceToSqr(expected.getLocation()) < 1e-10,
                    "Chunk load must rebuild the selectable bench surface in the neighbouring chunk");
        } finally {
            world.removeBlock(owner, false);
        }
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE,timeoutTicks=400)
    public void overlappingBenchesOccludeAndTieBySurface(GameTestHelper context) {
        var world=context.getLevel();
        var player=context.makeMockServerPlayerInLevel();
        BlockPos centre=context.absolutePos(new BlockPos(3,14,3));
        var bench=BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon","aganite_hedra")).defaultBlockState()
                .setValue(BenchBlock.FACING,Direction.SOUTH).setValue(BenchBlock.WIDTH,4);
        var west=centre.west();
        var east=centre.east();
        Vec3 below=Vec3.atCenterOf(centre).add(0,-1,0), above=below.add(0,3,0);
        for (boolean reverse:new boolean[]{false,true}) {
            world.setBlock(reverse?west:east,bench,FLAGS);
            world.setBlock(reverse?east:west,bench,FLAGS);
            var first=bench.getShape(world,west).clip(above,below,west);
            var second=bench.getShape(world,east).clip(above,below,east);
            context.assertTrue(first!=null && second!=null && first.getLocation().distanceToSqr(second.getLocation())<1e-10,
                    "Both decorative seats must have a real coincident surface in their shared empty cell");
            var expected=west.asLong()<east.asLong()?west:east;
            context.assertTrue(ray(world,above,below,player).getBlockPos().equals(expected),"Equal decorative surfaces depended on placement order");
            world.setBlock(centre,Blocks.SNOW.defaultBlockState(),FLAGS);
            context.assertTrue(ray(world,above,below,player).getBlockPos().equals(expected),"A lower vanilla surface obscured the seat");
            world.setBlock(centre,Blocks.STONE.defaultBlockState(),FLAGS);
            context.assertTrue(ray(world,above,below,player).getBlockPos().equals(centre),"Nearer solid block must win");
            world.removeBlock(centre,false);
            world.removeBlock(east,false);
            world.removeBlock(west,false);
        }
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE,timeoutTicks=400)
    public void directSectionEditsReindexFarStatueTipsAcrossChunks(GameTestHelper context) {
        var world=context.getLevel();
        var player=context.makeMockServerPlayerInLevel();
        var start=context.absolutePos(new BlockPos(3,18,3));
        BlockPos pos=new BlockPos(((start.getX()>>4)<<4)+15,start.getY(),start.getZ());
        var base=BuiltInRegistries.BLOCK.stream().filter(b -> b instanceof StatueBlock).findFirst().orElseThrow().defaultBlockState();
        var section=world.getChunkAt(pos).getSection(world.getSectionIndex(pos.getY()));
        int travelled=0;
        for(var facing:Direction.Plane.HORIZONTAL) for(boolean offset:new boolean[]{false,true})
            for(var size:StatueBlock.StatueSize.values()) {
                var state=base.setValue(StatueBlock.SIZE,size).setValue(StatueBlock.FACING,facing).setValue(StatueBlock.OFFSET,offset);
                section.setBlockState(pos.getX()&15,pos.getY()&15,pos.getZ()&15,state);
                var shape=state.getCollisionShape(world,pos);
                Vec3 sample=shape.toAabbs().stream().map(AABB::getCenter)
                        .max(java.util.Comparator.comparingDouble(p -> p.y)).orElseThrow();
                if (sample.y<2) continue;
                var inside=Vec3.atLowerCornerOf(pos).add(sample);
                var query=AABB.ofSize(inside,.002,.002,.002);
                context.assertFalse(world.noCollision(null,query),"Remote statue tip did not stop motion "+state);
                var stand=new net.minecraft.world.entity.decoration.ArmorStand(world,inside.x,
                        pos.getY()+shape.max(Direction.Axis.Y)+.3,inside.z);
                double drop=-1.5;
                double expectedDrop=shape.move(pos.getX(),pos.getY(),pos.getZ()).collide(
                        Direction.Axis.Y,stand.getBoundingBox(),drop);
                double before=stand.getY();
                stand.move(net.minecraft.world.entity.MoverType.SELF,new Vec3(0,drop,0));
                context.assertTrue(expectedDrop>drop+.01 && Math.abs(stand.getY()-before-expectedDrop)<1e-6,
                        "Entity movement did not stop at the distant statue geometry "+state);
                stand.discard();
                var a=inside.add(3,0,0);
                var b=inside.add(-3,0,0);
                var expected=state.getShape(world,pos).clip(a,b,pos);
                var chosen=ray(world,a,b,player);
                context.assertTrue(expected!=null && chosen.getBlockPos().equals(pos)
                        && chosen.getLocation().distanceToSqr(expected.getLocation())<1e-9,"Ray missed remote statue surface "+state);
                section.setBlockState(pos.getX()&15,pos.getY()&15,pos.getZ()&15,Blocks.AIR.defaultBlockState());
                context.assertTrue(world.noCollision(null,query),"Editor removal left a phantom collision");
                context.assertTrue(ray(world,a,b,player).getType()==HitResult.Type.MISS,"Editor removal left a phantom target");
                travelled++;
            }
        section.setBlockState(pos.getX()&15,pos.getY()&15,pos.getZ()&15,Blocks.AIR.defaultBlockState());
        context.assertTrue(travelled>=8,"The direct-write fixture did not exercise every facing and offset");
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void occupiedBasinRimKeepsVisibleSurfaceAndHighlight(GameTestHelper context) {
        var world=context.getLevel();
        var player=context.makeMockServerPlayerInLevel();
        var base=context.absolutePos(new BlockPos(4,16,4));
        var owner=new BlockPos(((base.getX()>>4)<<4)+15,base.getY(),base.getZ());
        var state=BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon","aganite_louterion_basin")).defaultBlockState()
                .setValue(LouterionBasinBlock.SIZE,TwoSizeDecorBlock.Size.LARGE);
        var cell=owner.east().above();
        world.setBlock(cell,Blocks.OAK_SLAB.defaultBlockState(),FLAGS);
        world.setBlock(owner,state,FLAGS);
        var local=DecorAssemblyShapes.part(world,owner,state,1,1,0,true);
        var largest=local.toAabbs().stream().max(java.util.Comparator.comparingDouble(
                box -> (box.maxX-box.minX)*(box.maxY-box.minY)*(box.maxZ-box.minZ))).orElseThrow();
        Vec3 inner=Vec3.atLowerCornerOf(cell).add(largest.getCenter());
        var top=inner.add(0,2,0);
        var bottom=inner.add(0,-.05,0);
        var physical=local.clip(top,bottom,cell);
        var selected=ray(world,top,bottom,player);
        context.assertTrue(physical!=null && selected instanceof DecorOverhangs.PartHit && selected.getBlockPos().equals(owner)
                && physical.getLocation().distanceToSqr(selected.getLocation())<1e-9,"Foreign cell broke the visible rim");
        var outline=((DecorOverhangs.PartHit)selected).outline(world).clip(top,bottom,owner);
        context.assertTrue(outline!=null && outline.getLocation().distanceToSqr(physical.getLocation())<1e-9,"Highlight stayed at the clipped controller");
        context.assertFalse(world.noCollision(null,AABB.ofSize(inner,.001,.001,.001)),"Rim lost collision over the foreign cell");
        // A player can reach the visible rim even when the registered centre is outside vanilla's distance.
        double reach=player.blockInteractionRange()+1.0;
        var eyes=selected.getLocation().add(0,reach-.2,0);
        world.getServer().getPlayerList().getOps().add(new net.minecraft.server.players.ServerOpListEntry(player.getGameProfile(),4,false));
        player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        player.connection.handleAcceptTeleportPacket(new net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket(1));
        player.moveTo(eyes.x,eyes.y-player.getEyeHeight(),eyes.z,0,90);
        context.assertTrue(player.getEyePosition().distanceToSqr(eyes)<1e-6,"Mock player's eye must be over the tested rim");
        context.assertFalse(player.canInteractWithBlock(owner,1.0),"Must exercise extended server reach beyond the vanilla block box");
        var missing=owner.west().above();
        var section=world.getChunkAt(missing).getSection(world.getSectionIndex(missing.getY()));
        section.setBlockState(missing.getX()&15,missing.getY()&15,missing.getZ()&15,Blocks.AIR.defaultBlockState());
        // Empty-hand use now cycles the basin size. A bucket leaves that control alone,
        // so this packet exercises the large basin's own helper repair on the visible rim.
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,net.minecraft.world.item.Items.BUCKET.getDefaultInstance());
        player.connection.handleUseItemOn(new net.minecraft.network.protocol.game.ServerboundUseItemOnPacket(
                net.minecraft.world.InteractionHand.MAIN_HAND,selected,1));
        context.assertTrue(world.getBlockState(missing).getBlock() instanceof FountainBasinPartBlock,
                "Server rejected the remote rim click before the basin could restore its missing helper");
        // Buckets send the ordinary item-use action and perform a shorter fresh ray from the player's eye.
        var near=selected.getLocation().add(0,3.5,0);
        player.moveTo(near.x,near.y-player.getEyeHeight(),near.z,0,90);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,net.minecraft.world.item.Items.WATER_BUCKET.getDefaultInstance());
        net.minecraft.world.item.Items.WATER_BUCKET.use(world,player,net.minecraft.world.InteractionHand.MAIN_HAND);
        context.assertTrue(world.getBlockState(owner).getValue(LouterionBasinBlock.WATERLOGGED),"A real bucket use on the visible rim failed");
        player.moveTo(eyes.x,eyes.y-player.getEyeHeight(),eyes.z,0,90);
        world.setBlock(cell,Blocks.STONE.defaultBlockState(),FLAGS);
        context.assertTrue(ray(world,top,bottom,player).getBlockPos().equals(cell),"Nearer opaque block lost to the hidden bowl");
        world.setBlock(cell,Blocks.OAK_SLAB.defaultBlockState(),FLAGS);
        player.gameMode.handleBlockBreakAction(owner,
                net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK,Direction.UP,world.getMaxBuildHeight(),2);
        context.assertTrue(world.getBlockState(owner).isAir(),"A real mining action at the remote rim was rejected");
        context.assertTrue(world.getBlockState(cell).is(Blocks.OAK_SLAB),"Removing the basin removed the foreign block");
        world.removeBlock(cell,false);
        context.succeed();
    }

    private static BlockHitResult ray(ServerLevel world,Vec3 from,Vec3 to,Entity player) {
        return world.clip(new ClipContext(from,to,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,player));
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void glauxHeadRemainsVisibleAboveForeignSlabAndKeepsItsNormalUpperTarget(GameTestHelper context) {
        var world=context.getLevel();
        var player=context.makeMockServerPlayerInLevel();
        var owner=context.absolutePos(new BlockPos(3,19,3));
        var head=owner.above();
        world.setBlock(owner.below(),Blocks.STONE.defaultBlockState(),FLAGS);
        for (var facing:Direction.Plane.HORIZONTAL) {
            var lower=GlauxRegistry.BLOCK.defaultBlockState().setValue(GlauxBlock.FACING,facing);
            var upper=lower.setValue(GlauxBlock.HALF,net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER);
            world.setBlock(head,Blocks.OAK_SLAB.defaultBlockState(),FLAGS);
            world.setBlock(owner,lower,FLAGS);
            context.assertTrue(world.getBlockState(head).is(Blocks.OAK_SLAB),"Glaux placement replaced the foreign slab");
            var model=upper.getShape(world,head);
            var box=model.toAabbs().stream().max(java.util.Comparator.comparingDouble(p->p.maxY)).orElseThrow();
            var feather=Vec3.atLowerCornerOf(head).add(box.getCenter().x,(box.maxY+Math.max(box.minY,.5))*.5,box.getCenter().z);
            var above=feather.add(0,2,0);
            var actual=model.clip(above,feather,head);
            var hit=ray(world,above,feather,player);
            context.assertTrue(actual!=null && hit instanceof DecorOverhangs.PartHit && hit.getBlockPos().equals(owner)
                    && hit.getLocation().distanceToSqr(actual.getLocation())<1e-10,"A visible Glaux head over a slab must select the lower owner: "+facing);
            var highlight=((DecorOverhangs.PartHit)hit).outline(world).clip(above,feather,owner);
            context.assertTrue(highlight!=null && highlight.getLocation().distanceToSqr(actual.getLocation())<1e-10,
                    "Glaux outline did not follow the visible upper mesh");
            context.assertFalse(world.noCollision(null,AABB.ofSize(feather,.0001,.0001,.0001)),"Motion passed through the virtual head");
            world.setBlock(head,upper,FLAGS);
            var nativeHit=ray(world,above,feather,player);
            context.assertTrue(nativeHit.getBlockPos().equals(head) && !(nativeHit instanceof DecorOverhangs.PartHit)
                    && nativeHit.getLocation().distanceToSqr(actual.getLocation())<1e-10,"An ordinary Glaux upper half must retain its own target");
            world.removeBlock(owner,false);
            world.removeBlock(head,false);
        }
        context.succeed();
    }
}
