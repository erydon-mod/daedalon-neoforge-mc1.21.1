package com.oliver.daedalon.gametest;

import com.oliver.daedalon.block.*;
import com.oliver.daedalon.client.compat.AxiomDecorBillboards;
import com.oliver.daedalon.item.DaedalonDebugProperties;
import com.oliver.daedalon.registry.DecorMaterial;
import com.oliver.daedalon.registry.ModBlocks;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.InteractionHand;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.CollisionGetter;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.border.WorldBorder;

public final class LanternGameTests {
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void axiomCopyCanTrackVerticalLayersWithoutAWorld(GameTestHelper context) {
        var billboards = new AxiomDecorBillboards();
        for (Block layer : LanternLayerFixture.blocks()) {
            BlockState state = layer.defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH)
                    .setValue(BlockStateProperties.LAYERS, 1);
            // Axiom's copy buffer supplies local coordinates and a state, without a world.
            billboards.update(2, 3, 4, state);
        }
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void lightingQueriesNeverReadLanternSupports(GameTestHelper context) {
        net.minecraft.world.level.BlockGetter noReads=new net.minecraft.world.level.BlockGetter() {
            @Override public BlockState getBlockState(BlockPos pos) { throw new AssertionError("Lighting queried an adjacent chunk"); }
            @Override public net.minecraft.world.level.block.entity.BlockEntity getBlockEntity(BlockPos pos) { throw new AssertionError("Lighting queried a block entity"); }
            @Override public net.minecraft.world.level.material.FluidState getFluidState(BlockPos pos) { throw new AssertionError("Lighting queried a fluid"); }
            @Override public int getHeight() { return 384; }
            @Override public int getMinBuildHeight() { return -64; }
        };
        int checked=0;
        for(var style:LanternBlock.Style.values()) for(BlockState state:lantern(style).getStateDefinition().getPossibleStates()) {
            context.assertTrue(state.getLightBlock(noReads,BlockPos.ZERO)==0,"Lantern opacity must be independent of its interaction shape");
            context.assertTrue(state.propagatesSkylightDown(noReads,BlockPos.ZERO),"Lantern transparency must not inspect neighbouring chunks");
            context.assertTrue(state.getOcclusionShape(noReads,BlockPos.ZERO).isEmpty(),"Lanterns must not cull neighbouring faces");
            checked++;
        }
        context.assertTrue(checked==576,"Every style, mount, size and light state needs a safe lighting path");
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void backgroundShapeQueriesNeverWaitForServerChunkWork(GameTestHelper context) {
        var world=context.getLevel();
        BlockPos support=context.absolutePos(new BlockPos(2,3,2)),owner=support.south();
        BlockState layer=LanternLayerFixture.SOLID.defaultBlockState()
                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING,Direction.NORTH)
                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LAYERS,1);
        world.setBlock(support,layer,Block.UPDATE_ALL);
        BlockState lamp=lantern(LanternBlock.Style.GOTHIC).defaultBlockState()
                .setValue(LanternBlock.MOUNT,LanternBlock.Mount.WALL).setValue(LanternBlock.FACING,Direction.SOUTH);
        var expected=LanternSupport.offset(world,owner,lamp);
        context.assertTrue(Math.abs(expected.z+.875)<1e-7,"Server-thread geometry lost the loaded eighth-layer support");
        BlockPos unavailableSupport=support.offset(1_000_000,0,1_000_000);
        int chunkX=unavailableSupport.getX()>>4,chunkZ=unavailableSupport.getZ()>>4;
        context.assertTrue(world.getChunkSource().getChunkNow(chunkX,chunkZ)==null,"Unavailable-chunk fixture was unexpectedly loaded");
        context.assertTrue(LanternSupport.offset(world,unavailableSupport.south(),lamp).equals(Vec3.ZERO),"Unavailable support must use the ordinary wall offset");
        context.assertTrue(world.getChunkSource().getChunkNow(chunkX,chunkZ)==null,"A support-shape query loaded an unavailable chunk");
        var executor=java.util.concurrent.Executors.newSingleThreadExecutor(task->{
            Thread thread=new Thread(task,"Daedalon lighting-shape regression");thread.setDaemon(true);return thread;
        });
        try {
            var result=java.util.concurrent.CompletableFuture.supplyAsync(()->{
                if(!LanternSupport.offset(world,owner,lamp).equals(Vec3.ZERO)) return false;
                if(lamp.getShape(world,owner).isEmpty()) return false;
                if(lamp.getCollisionShape(world,owner).isEmpty()) return false;
                var part=LanternPartBlock.withCellYOffset(ModBlocks.lanternPart().defaultBlockState(),1);
                return LanternPartBlock.resolveAnchorPos(world,owner.above(),part)==null
                        && part.getShape(world,owner.above()).isEmpty();
            },executor);
            // The server deliberately waits here: a worker must use the get-now
            // fallback rather than schedule chunk work back onto this thread.
            context.assertTrue(result.get(3,java.util.concurrent.TimeUnit.SECONDS),"Background shape query did not use the safe cached fallback");
        } catch(Exception exception) {
            throw new AssertionError("Background lantern shapes waited for server chunk work",exception);
        } finally { executor.shutdownNow(); }
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void allStonesAndAgedFinishesShareTheirStyleAndOnlyPublicControls(GameTestHelper context) {
        int count=0;
        for (var style:LanternBlock.Style.values()) for (var material:DecorMaterial.values()) for (boolean aged:new boolean[]{false,true}) {
            Block block=BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon",material.id()+(aged?"_aged":"")+"_"+style.id()+"_lantern"));
            context.assertTrue(block instanceof LanternBlock,"Missing lantern finish");
            context.assertTrue(((LanternBlock)block).style()==style,"Style profile must be shared by all stone variants");
            context.assertTrue(block.defaultBlockState().getValue(LanternBlock.SIZE)==LanternBlock.Size.LARGE,"Default body must be one metre high");
            context.assertTrue(block.defaultBlockState().getValue(LanternBlock.LIT),"New lanterns must be on by default");
            context.assertTrue(block.defaultBlockState().getValue(LanternBlock.BRIGHTNESS)==LanternBlock.Brightness.FULL,"New lanterns must default to full brightness");
            context.assertTrue(block.getStateDefinition().getPossibleStates().size()==192,"On/off and two brightness settings must not introduce chain-length states");
            context.assertTrue(DaedalonDebugProperties.ordered(block.defaultBlockState()).stream().map(p->p.getName()).toList().equals(java.util.List.of("size","mount","facing","light")),"Mount is editable while canopy stays automatic; one light control cycles Low/Bright/Off");
            for (BlockState state:block.getStateDefinition().getPossibleStates()) context.assertTrue(state.getLightEmission()==(state.getValue(LanternBlock.LIT)?state.getValue(LanternBlock.BRIGHTNESS).lightLevel:0),"Every stone, size and mount must emit level15/10 only while on");
            count++;
        }
        context.assertTrue(count==162,"Three designs must cover 27 stone and 27 aged finishes each");
        context.assertTrue(ModBlocks.lanternPart().asItem()==net.minecraft.world.item.Items.AIR && ModBlocks.lanternChain().asItem()==net.minecraft.world.item.Items.AIR,"Helper cells must not create additional items");
        for (Block helper:new Block[]{ModBlocks.lanternPart(),ModBlocks.lanternChain()}) for (BlockState state:helper.getStateDefinition().getPossibleStates()) context.assertTrue(!state.hasProperty(LanternBlock.LIT) && !state.hasProperty(LanternBlock.BRIGHTNESS) && state.getLightEmission()==0,"Suspension and interaction cells must never become extra light sources");
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void supportFaceWinsOverPlayerYawPitchAndHitPosition(GameTestHelper context) {
        var world=context.getLevel();var player=context.makeMockServerPlayerInLevel();
        BlockPos support=context.absolutePos(new BlockPos(5,8,5));
        world.setBlock(support,Blocks.STONE.defaultBlockState(),Block.UPDATE_ALL);
        for (var style:LanternBlock.Style.values()) {
            LanternBlock block=lantern(style);
            for (var size:LanternBlock.Size.values()) for (Direction side:Direction.values()) for (float yaw:new float[]{0,90,180,270}) for (float pitch:new float[]{-89,89}) {
                ItemStack stack=block.asItem().getDefaultInstance();TestComponents.state(stack, "size",size.getSerializedName());
                player.setItemInHand(InteractionHand.MAIN_HAND,stack);player.setYRot(yaw);player.setXRot(pitch);
                var hit=new BlockHitResult(Vec3.atCenterOf(support).add(Vec3.atLowerCornerOf(side.getNormal()).scale(.5)),side,support,false);
                var state=block.getStateForPlacement(new BlockPlaceContext(new UseOnContext(player,InteractionHand.MAIN_HAND,hit)));
                context.assertTrue(state!=null,"Placement unexpectedly failed");
                context.assertTrue(state.getValue(LanternBlock.MOUNT)==LanternBlock.mountForSide(side),"Player look changed clicked-face mounting");
                context.assertTrue(state.getValue(LanternBlock.FACING)==LanternBlock.facingForSide(side),"Player look changed deterministic orientation");
                context.assertTrue(state.getValue(LanternBlock.SIZE)==size,"Explicit size was lost");
            }
            BlockState sample=block.defaultBlockState().setValue(LanternBlock.SIZE,LanternBlock.Size.SMALL).setValue(LanternBlock.MOUNT,LanternBlock.Mount.WALL).setValue(LanternBlock.FACING,Direction.EAST).setValue(LanternBlock.LIT,false).setValue(LanternBlock.BRIGHTNESS,LanternBlock.Brightness.LOW);
            ItemStack picked=block.getCloneItemStack(world,support,sample);var pickedTag=TestComponents.state(picked);
            context.assertTrue(pickedTag!=null && "small".equals(pickedTag.get("size")) && "false".equals(pickedTag.get("lit")) && "low".equals(pickedTag.get("brightness")) && !pickedTag.containsKey("mount") && !pickedTag.containsKey("facing"),"Pick block should preserve size and lighting, while each new clicked face chooses mounting afresh");
            player.setItemInHand(InteractionHand.MAIN_HAND,picked);
            var replaced=block.getStateForPlacement(new BlockPlaceContext(use(player,support,Direction.UP)));
            context.assertTrue(replaced!=null && replaced.getValue(LanternBlock.SIZE)==LanternBlock.Size.SMALL && replaced.getValue(LanternBlock.MOUNT)==LanternBlock.Mount.PIER,"Picked wall lantern did not become a pier lantern on a top face");
            context.assertTrue(!replaced.getValue(LanternBlock.LIT),"Picked off lantern unexpectedly switched itself on");
            context.assertTrue(replaced.getValue(LanternBlock.BRIGHTNESS)==LanternBlock.Brightness.LOW,"Picked lantern lost its low brightness setting");
        }
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void largeHangingBodyHasRealLowerSelectionAndOneOwner(GameTestHelper context) {
        var world=context.getLevel();var player=context.makeMockServerPlayerInLevel();
        BlockPos anchor=context.absolutePos(new BlockPos(12,12,12));
        LanternBlock block=lantern(LanternBlock.Style.GOTHIC);
        BlockState state=block.defaultBlockState().setValue(LanternBlock.MOUNT,LanternBlock.Mount.HANGING);
        world.setBlock(anchor,state,Block.UPDATE_ALL);
        BlockPos part=anchor.below();BlockState lower=world.getBlockState(part);
        context.assertTrue(lower.getBlock() instanceof LanternPartBlock,"Large hanging body requires its lower interaction cell");
        context.assertTrue(lower.getValue(LanternPartBlock.OFFSET_Y)==0 && LanternPartBlock.cellYOffset(lower)==-1,"Default encoded zero must preserve legacy lower-part saves");
        context.assertTrue(LanternPartBlock.resolveAnchorPos(world,part,lower).equals(anchor),"Lower half must resolve the original owner");
        context.assertTrue(world.getBlockEntity(anchor)==null && world.getBlockEntity(part)==null,"Lanterns and parts need no ticking block entity");
        Vec3 start=Vec3.atLowerCornerOf(anchor).add(.5,-2,.5),end=Vec3.atLowerCornerOf(anchor).add(.5,1,.5);
        var hit=world.clip(new ClipContext(start,end,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,player));
        context.assertTrue(hit.getBlockPos().equals(part),"Raycast must hit the exposed lower body, not miss below its anchor");
        context.assertTrue(lower.getBlock().getCloneItemStack(world,part,lower).is(block.asItem()),"Picking the lower body must return its material lantern");
        context.assertTrue(LanternPlacement.assemblyCells(world,part).size()==2,"Hanging helper must belong to exactly one owner");
        context.assertTrue(DecorAssemblySelection.cells(world,part).isEmpty(),"Lanterns must retain ordinary mixed-block Axiom box selection");
        lower.getBlock().playerWillDestroy(world,part,lower,player);world.removeBlock(part,false);
        context.assertTrue(world.getBlockState(anchor).isAir() && world.getBlockState(part).isAir(),"Breaking the lower half must remove the complete lantern");
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void repeatedBottomClicksExtendChainWithoutDuplicatingLanternsOrSpendingItems(GameTestHelper context) {
        var world=context.getLevel();var player=context.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);
        BlockPos top=context.absolutePos(new BlockPos(22,18,22));
        LanternBlock block=lantern(LanternBlock.Style.BYZANTINE);
        for (var size:LanternBlock.Size.values()) {
            BlockState state=block.defaultBlockState().setValue(LanternBlock.MOUNT,LanternBlock.Mount.HANGING).setValue(LanternBlock.SIZE,size).setValue(LanternBlock.LIT,false).setValue(LanternBlock.BRIGHTNESS,LanternBlock.Brightness.LOW);
            world.setBlock(top,state,Block.UPDATE_ALL);
            ItemStack stack=new ItemStack(lantern(LanternBlock.Style.GEORGIAN).asItem(),4);player.setItemInHand(InteractionHand.MAIN_HAND,stack);
            BlockPos owner=top;
            for (int i=1;i<=3;i++) {
                BlockPos hit=owner.below();
                var result=stack.useOn(use(player,hit,Direction.DOWN));
                context.assertTrue(result.consumesAction(),"Bottom click did not extend chain");
                owner=owner.below();BlockState lowered=world.getBlockState(owner);
                context.assertTrue(lowered.is(block) && lowered.getValue(LanternBlock.SIZE)==size,"Extension changed or duplicated the original lantern style/size");
                context.assertTrue(!lowered.getValue(LanternBlock.CANOPY),"Moved body must leave its ceiling rosette at the original ceiling");
                context.assertTrue(!lowered.getValue(LanternBlock.LIT) && lowered.getLightEmission()==0,"Chain extension must retain the lantern's off state");
                context.assertTrue(lowered.getValue(LanternBlock.BRIGHTNESS)==LanternBlock.Brightness.LOW,"Chain extension must retain the lantern's brightness setting");
                context.assertTrue(stack.getCount()==4,"A chain-length adjustment must not consume a second lantern");
                context.assertTrue(world.getBlockState(top).getValue(LanternBlock.CANOPY),"Original ceiling rosette moved down with the body");
                for (int j=1;j<=i;j++) context.assertTrue(world.getBlockState(owner.above(j)).getBlock() instanceof LanternChainBlock,"Chain extension left a gap");
                context.assertTrue(LanternPlacement.assemblyCells(world,top).size()==2+i,"Chain edit traversal omitted a hanging assembly cell");
            }
            world.removeBlock(owner,false);
            for (int i=0;i<=4;i++) context.assertTrue(world.getBlockState(top.below(i)).isAir(),"Removal left a chain or helper behind");
        }
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void sneakBottomClickAddsASeparateLanternAndConsumesOneItem(GameTestHelper context) {
        var world=context.getLevel();var player=context.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.SURVIVAL);player.setShiftKeyDown(true);
        BlockPos anchor=context.absolutePos(new BlockPos(32,18,32));
        LanternBlock block=lantern(LanternBlock.Style.GEORGIAN);
        for (var size:LanternBlock.Size.values()) {
            BlockState state=block.defaultBlockState().setValue(LanternBlock.MOUNT,LanternBlock.Mount.HANGING).setValue(LanternBlock.SIZE,size);
            world.setBlock(anchor,state,Block.UPDATE_ALL);
            ItemStack stack=new ItemStack(block.asItem(),3);TestComponents.state(stack, "size",size.getSerializedName());
            player.setItemInHand(InteractionHand.MAIN_HAND,stack);
            BlockPos hit=anchor.below();
            var result=stack.useOn(use(player,hit,Direction.DOWN));
            BlockPos added=anchor.below(2);
            context.assertTrue(result.consumesAction() && world.getBlockState(anchor)==state,"Sneaking must retain the upper lantern");
            context.assertTrue(world.getBlockState(added).is(block),"Sneaking did not add the requested second lantern");
            context.assertTrue(world.getBlockState(added).getValue(LanternBlock.MOUNT)==LanternBlock.Mount.HANGING,"Second lantern must hang below its support");
            context.assertTrue(!world.getBlockState(added).getValue(LanternBlock.CANOPY),"A secondary lantern must not add a ceiling rosette in midair");
            context.assertTrue(stack.getCount()==2,"Only the actual additional lantern should consume an item");
            world.removeBlock(added,false);world.removeBlock(anchor,false);
        }
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void extensionsPreserveForeignBodiesAndRequireAFreeOwnerCell(GameTestHelper context) {
        var world=context.getLevel();var player=context.makeMockServerPlayerInLevel();
        BlockPos anchor=context.absolutePos(new BlockPos(42,18,42));
        LanternBlock block=lantern(LanternBlock.Style.GOTHIC);
        BlockState state=block.defaultBlockState().setValue(LanternBlock.MOUNT,LanternBlock.Mount.HANGING);
        world.setBlock(anchor.below(),Blocks.STONE.defaultBlockState(),Block.UPDATE_ALL);
        context.assertTrue(LanternBlock.canOccupy(world,anchor,state),"Large placement must allow an occupied lower body cell");
        world.removeBlock(anchor.below(),false);world.setBlock(anchor,state,Block.UPDATE_ALL);
        world.setBlock(anchor.below(2),Blocks.STONE.defaultBlockState(),Block.UPDATE_ALL);
        ItemStack stack=block.asItem().getDefaultInstance();player.setItemInHand(InteractionHand.MAIN_HAND,stack);
        var result=stack.useOn(use(player,anchor.below(),Direction.DOWN));
        context.assertTrue(result.consumesAction() && world.getBlockState(anchor).getBlock() instanceof LanternChainBlock
                && world.getBlockState(anchor.below()).getBlock() == block, "Chain extension can lower its owner beside masonry");
        context.assertTrue(world.getBlockState(anchor.below(2)).is(Blocks.STONE), "Extension overwrote a neighbouring build");
        result=stack.useOn(use(player,anchor.below(),Direction.DOWN));
        context.assertTrue(!result.consumesAction() && world.getBlockState(anchor.below()).getBlock() == block
                && world.getBlockState(anchor.below(2)).is(Blocks.STONE), "A new lantern owner must never overwrite a foreign block");
        world.removeBlock(anchor.below(),false);
        world.removeBlock(anchor,false);world.removeBlock(anchor.below(2),false);
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void debugStickTargetsOwnerFromChainAndPreservesNeighbours(GameTestHelper context) {
        var world=context.getLevel();var player=context.makeMockServerPlayerInLevel();
        world.getServer().getPlayerList().getOps().add(new ServerOpListEntry(player.getGameProfile(),4,false));
        BlockPos top=context.absolutePos(new BlockPos(52,18,52));
        LanternBlock block=lantern(LanternBlock.Style.BYZANTINE);
        world.setBlock(top,block.defaultBlockState().setValue(LanternBlock.MOUNT,LanternBlock.Mount.HANGING).setValue(LanternBlock.SIZE,LanternBlock.Size.SMALL).setValue(LanternBlock.LIT,false).setValue(LanternBlock.BRIGHTNESS,LanternBlock.Brightness.LOW),Block.UPDATE_ALL);
        ItemStack lantern=block.asItem().getDefaultInstance();player.setItemInHand(InteractionHand.MAIN_HAND,lantern);
        lantern.useOn(use(player,top,Direction.DOWN));
        BlockPos owner=top.below(),obstacle=owner.below();
        world.setBlock(obstacle,Blocks.STONE.defaultBlockState(),Block.UPDATE_ALL);
        ItemStack stick=net.minecraft.world.item.Items.DEBUG_STICK.getDefaultInstance();player.setItemInHand(InteractionHand.MAIN_HAND,stick);
        stick.useOn(use(player,top,Direction.DOWN));
        context.assertTrue(world.getBlockState(owner).getValue(LanternBlock.SIZE)==LanternBlock.Size.LARGE,"The lower neighbour must allow resizing the chain owner");
        context.assertTrue(world.getBlockState(obstacle).is(Blocks.STONE),"Debug resize overwrote the lower neighbour");
        world.removeBlock(obstacle,false);
        stick.useOn(use(player,top,Direction.DOWN));
        stick.useOn(use(player,top,Direction.DOWN));
        context.assertTrue(world.getBlockState(owner).getValue(LanternBlock.SIZE)==LanternBlock.Size.LARGE,"Chain click must resize its actual lantern owner");
        context.assertTrue(world.getBlockState(obstacle).getBlock() instanceof LanternPartBlock,"Large resize must add its lower interaction cell");
        context.assertTrue(world.getBlockState(top).getValue(LanternBlock.SIZE)==LanternBlock.Size.LARGE,"Extension stock must follow the resized lantern");
        stick.useOn(use(player,top,Direction.DOWN));
        context.assertTrue(world.getBlockState(owner).getValue(LanternBlock.SIZE)==LanternBlock.Size.SMALL && world.getBlockState(obstacle).getBlock() instanceof LanternPartBlock,"The enlarged Small body still needs its lower interaction cell");
        context.assertTrue(world.getBlockState(top).getValue(LanternBlock.SIZE)==LanternBlock.Size.SMALL,"Shrinking must update the suspended chain stock");
        context.assertTrue(!world.getBlockState(owner).getValue(LanternBlock.LIT) && world.getBlockState(owner).getValue(LanternBlock.BRIGHTNESS)==LanternBlock.Brightness.LOW,"Debug size changes must retain both lighting settings");
        world.removeBlock(owner,false);
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void paletteReplacementPreservesSuspensionAcrossStoneAndDesignChanges(GameTestHelper context) {
        var world=context.getLevel();var player=context.makeMockServerPlayerInLevel();
        BlockPos top=context.absolutePos(new BlockPos(62,18,62));
        LanternBlock first=lantern(LanternBlock.Style.BYZANTINE);
        world.setBlock(top,first.defaultBlockState().setValue(LanternBlock.MOUNT,LanternBlock.Mount.HANGING).setValue(LanternBlock.LIT,false).setValue(LanternBlock.BRIGHTNESS,LanternBlock.Brightness.LOW),Block.UPDATE_ALL);
        ItemStack held=first.asItem().getDefaultInstance();player.setItemInHand(InteractionHand.MAIN_HAND,held);
        held.useOn(use(player,top.below(),Direction.DOWN));
        held.useOn(use(player,top.below(2),Direction.DOWN));
        BlockPos owner=top.below(2);
        var second=(LanternBlock)BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon","glacium_aged_gothic_lantern"));
        BlockState next=second.defaultBlockState().setValue(LanternBlock.MOUNT,LanternBlock.Mount.HANGING).setValue(LanternBlock.CANOPY,false).setValue(LanternBlock.FACING,Direction.WEST).setValue(LanternBlock.LIT,false).setValue(LanternBlock.BRIGHTNESS,LanternBlock.Brightness.LOW);
        world.setBlock(owner,next,Block.UPDATE_ALL);
        context.assertTrue(world.getBlockState(owner)==next,"Palette replacement lost the requested design/material state");
        context.assertTrue(!world.getBlockState(owner).getValue(LanternBlock.LIT) && world.getBlockState(owner).getValue(LanternBlock.BRIGHTNESS)==LanternBlock.Brightness.LOW,"Palette replacement lost the copied lighting settings");
        context.assertTrue(world.getBlockState(owner.below()).getBlock() instanceof LanternPartBlock,"Palette replacement removed the retained lower body cell");
        context.assertTrue(LanternPartBlock.resolveAnchorPos(world,owner.below(),world.getBlockState(owner.below())).equals(owner),"Replacement lower cell lost its owner");
        context.assertTrue(world.getBlockState(top).getBlock() instanceof LanternChainBlock && world.getBlockState(top.below()).getBlock() instanceof LanternChainBlock,"Palette replacement deleted a retained chain extension");
        context.assertTrue(world.getBlockState(top).getValue(LanternBlock.CANOPY) && !world.getBlockState(top.below()).getValue(LanternBlock.CANOPY),"Palette replacement moved the ceiling rosette");
        var third=lantern(LanternBlock.Style.GEORGIAN);
        BlockState small=third.defaultBlockState().setValue(LanternBlock.MOUNT,LanternBlock.Mount.HANGING).setValue(LanternBlock.SIZE,LanternBlock.Size.SMALL).setValue(LanternBlock.CANOPY,false).setValue(LanternBlock.LIT,false).setValue(LanternBlock.BRIGHTNESS,LanternBlock.Brightness.LOW);
        world.setBlock(owner,small,Block.UPDATE_ALL);
        context.assertTrue(world.getBlockState(owner.below()).getBlock() instanceof LanternPartBlock,"The enlarged Small hanging lantern must retain a lower helper");
        context.assertTrue(world.getBlockState(top).getValue(LanternBlock.SIZE)==LanternBlock.Size.SMALL && world.getBlockState(top.below()).getValue(LanternBlock.SIZE)==LanternBlock.Size.SMALL,"Palette replacement failed to update chain stock size");
        world.setBlock(owner,third.defaultBlockState(),Block.UPDATE_ALL);
        context.assertTrue(world.getBlockState(top).isAir(),"Changing to a pier mount must release the old upper chain");
        context.assertTrue(world.getBlockState(owner.above()).getBlock() instanceof LanternPartBlock
                && LanternPartBlock.resolveAnchorPos(world,owner.above(),world.getBlockState(owner.above())).equals(owner),"Large pier must replace the old lower chain with its own upper body continuation");
        context.assertTrue(world.getBlockState(owner.below()).isAir(),"Changing to a pier mount must release its old lower hanging continuation");
        context.assertTrue(world.getBlockState(owner).is(third) && world.getBlockState(owner).getValue(LanternBlock.MOUNT)==LanternBlock.Mount.PIER,"Removing obsolete chain cells must preserve the replacement pier lantern");
        world.removeBlock(owner,false);
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void singleLightControlCyclesBrightOffLowAndUpdatesRealBlockLight(GameTestHelper context) {
        var world=context.getLevel();var player=context.makeMockServerPlayerInLevel();
        world.getServer().getPlayerList().getOps().add(new ServerOpListEntry(player.getGameProfile(),4,false));
        BlockPos pos=context.absolutePos(new BlockPos(120,40,120));
        LanternBlock block=lantern(LanternBlock.Style.GEORGIAN);
        world.setBlock(pos,block.defaultBlockState(),Block.UPDATE_ALL);
        ItemStack stick=net.minecraft.world.item.Items.DEBUG_STICK.getDefaultInstance();player.setItemInHand(InteractionHand.MAIN_HAND,stick);
        context.runAtTickTime(5,()->{
            context.assertTrue(world.getBrightness(LightLayer.BLOCK,pos)==15 && world.getBrightness(LightLayer.BLOCK,pos.above())==14,"Default full lantern must illuminate its surroundings through the vanilla block-light engine");
            TestComponents.put(stick, DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT,"light");
            stick.useOn(use(player,pos,Direction.UP));
            context.assertTrue(LanternBlock.light(world.getBlockState(pos))==LanternBlock.Light.OFF,"Bright must cycle to Off");
        });
        context.runAtTickTime(10,()->{
            context.assertTrue(world.getBrightness(LightLayer.BLOCK,pos)==0 && world.getBrightness(LightLayer.BLOCK,pos.above())==0,"Off must remove real block light");
            stick.useOn(use(player,pos,Direction.UP));
            context.assertTrue(LanternBlock.light(world.getBlockState(pos))==LanternBlock.Light.LOW,"Off must cycle to Low");
        });
        context.runAtTickTime(15,()->{
            context.assertTrue(world.getBrightness(LightLayer.BLOCK,pos)==10 && world.getBrightness(LightLayer.BLOCK,pos.above())==9,"Low must emit real level10 block light");
            stick.useOn(use(player,pos,Direction.UP));
            context.assertTrue(LanternBlock.light(world.getBlockState(pos))==LanternBlock.Light.BRIGHT,"Low must cycle to Bright");
        });
        context.runAtTickTime(20,()->{
            context.assertTrue(world.getBlockState(pos).getValue(LanternBlock.LIT) && world.getBrightness(LightLayer.BLOCK,pos)==15,"Switching on must restore the selected full brightness");
            world.removeBlock(pos,false);
            context.succeed();
        });
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void structuresPreserveMountSizeAndCanopyThroughRotationsAndMirrors(GameTestHelper context) {
        for (var style:LanternBlock.Style.values()) for (BlockState original:lantern(style).getStateDefinition().getPossibleStates()) {
            BlockState rotated=original;
            for (int i=0;i<4;i++) rotated=rotated.rotate(Rotation.CLOCKWISE_90);
            context.assertTrue(rotated==original,"Full rotation changed lantern state");
            for (var mirror:new Mirror[]{Mirror.FRONT_BACK,Mirror.LEFT_RIGHT}) context.assertTrue(original.mirror(mirror).mirror(mirror)==original,"Double mirror changed lantern mount/size/canopy");
        }
        context.succeed();
    }
    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void actualBlockItemUsePreservesEveryOriginalSupportFaceAndHit(GameTestHelper context) {
        var world=context.getLevel();var player=context.makeMockServerPlayerInLevel();
        player.setPos(context.absolutePos(new BlockPos(1,1,1)).getCenter());
        int index=0;
        for(var style:LanternBlock.Style.values()) for(var size:LanternBlock.Size.values()) for(Direction side:Direction.values()) {
            BlockPos support=context.absolutePos(new BlockPos(140+index++*4,16,140));
            world.setBlock(support,Blocks.STONE.defaultBlockState(),Block.UPDATE_ALL);
            LanternBlock block=lantern(style);ItemStack stack=block.asItem().getDefaultInstance();
            TestComponents.state(stack, "size",size.getSerializedName());
            TestComponents.state(stack, "mount","pier");
            TestComponents.state(stack, "facing","north");
            player.setItemInHand(InteractionHand.MAIN_HAND,stack);player.setYRot(127);player.setXRot(-83);
            Vec3 point=Vec3.atCenterOf(support).add(Vec3.atLowerCornerOf(side.getNormal()).scale(.5));
            var result=stack.useOn(new UseOnContext(player,InteractionHand.MAIN_HAND,new BlockHitResult(point,side,support,false)));
            BlockPos owner=support.relative(side);BlockState placed=world.getBlockState(owner);
            context.assertTrue(result.consumesAction() && placed.is(block),"BlockItem placement refused a clear plain support face: "+side+" "+size);
            context.assertTrue(placed.getValue(LanternBlock.MOUNT)==LanternBlock.mountForSide(side) && placed.getValue(LanternBlock.FACING)==LanternBlock.facingForSide(side),"Original clicked support face was lost by the item placement path");
            context.assertTrue(world.getBlockState(support).is(Blocks.STONE),"Placement replaced its support");
            for(int dy:new int[]{-1,1}) context.assertTrue((world.getBlockState(owner.above(dy)).getBlock() instanceof LanternPartBlock)==LanternBlock.needsPart(placed,dy),"Enlarged body helper does not match its actual vertical extent");
            world.removeBlock(owner,false);world.removeBlock(support,false);
        }
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void upperPierAndWallHelpersPickAndBreakExactlyOneOwner(GameTestHelper context) {
        var world=context.getLevel();var player=context.makeMockServerPlayerInLevel();
        BlockPos owner=context.absolutePos(new BlockPos(145,30,145));
        LanternBlock block=lantern(LanternBlock.Style.GEORGIAN);
        for(var mount:new LanternBlock.Mount[]{LanternBlock.Mount.PIER,LanternBlock.Mount.WALL}) {
            BlockState state=block.defaultBlockState().setValue(LanternBlock.MOUNT,mount);
            world.setBlock(owner,state,Block.UPDATE_ALL);
            BlockPos upper=owner.above();BlockState part=world.getBlockState(upper);
            context.assertTrue(part.getBlock() instanceof LanternPartBlock && part.getValue(LanternPartBlock.OFFSET_Y)==1 && LanternPartBlock.cellYOffset(part)==1,"Large pier/wall needs an upper continuation");
            context.assertTrue(LanternPartBlock.resolveAnchorPos(world,upper,part).equals(owner),"Upper continuation resolved the wrong owner");
            context.assertTrue(part.getBlock().getCloneItemStack(world,upper,part).is(block.asItem()),"Upper continuation pick lost the lantern item");
            context.assertTrue(LanternPlacement.assemblyCells(world,upper).size()==(mount==LanternBlock.Mount.WALL?3:2),"Physical assembly traversal missed an enlarged continuation");
            context.assertTrue(DecorAssemblySelection.cells(world,upper).isEmpty(),"Upper parts must retain ordinary mixed-block Axiom box selection");
            part.getBlock().playerWillDestroy(world,upper,part,player);world.removeBlock(upper,false);
            context.assertTrue(world.getBlockState(owner).isAir() && world.getBlockState(owner.below()).isAir() && world.getBlockState(owner.above()).isAir(),"Breaking an upper continuation left an owner or helper behind");
        }
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void everyThinLayerBroadAndEdgeFaceKeepsFlushCentredGeometryAndRayTargets(GameTestHelper context) {
        // Server-only fixtures represent optional ERYDON collision contracts;
        // their states are used by this bounded view, not a player's world.
        var player=context.makeMockServerPlayerInLevel();
        for(Block fixture:LanternLayerFixture.blocks())
            for(Direction anchored:Direction.Plane.HORIZONTAL) for(int count=1;count<=8;count++) for(Direction face:Direction.Plane.HORIZONTAL) {
                BlockState support=fixture.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING,anchored)
                        .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LAYERS,count);
                BlockPos owner=BlockPos.ZERO.relative(face);
                BlockState lamp=lantern(LanternBlock.Style.GOTHIC).defaultBlockState().setValue(LanternBlock.MOUNT,LanternBlock.Mount.WALL)
                        .setValue(LanternBlock.FACING,face).setValue(LanternBlock.SIZE,LanternBlock.Size.SMALL);
                var view=lanternCollisionView(context,wallRayFixture(owner,lamp,support));
                var offset=LanternSupport.offset(view,owner,lamp);
                var supportBox=support.getCollisionShape(view,BlockPos.ZERO).bounds();
                var body=LanternGeometry.fullShape(LanternBlock.Style.GOTHIC,LanternBlock.Mount.WALL,LanternBlock.Size.SMALL,face,false)
                        .move(owner.getX()+offset.x,offset.y,owner.getZ()+offset.z).bounds();
                Direction.Axis axis=face.getAxis();
                double rear=face.getAxisDirection()==Direction.AxisDirection.POSITIVE?body.min(axis):body.max(axis);
                double plane=face.getAxisDirection()==Direction.AxisDirection.POSITIVE?supportBox.max(axis):supportBox.min(axis);
                context.assertTrue(Math.abs(rear-plane)<1e-7,"Wall body left the actual thin support plane");
                Direction.Axis across=axis==Direction.Axis.X?Direction.Axis.Z:Direction.Axis.X;
                context.assertTrue(Math.abs((body.min(across)+body.max(across))-(supportBox.min(across)+supportBox.max(across)))<1e-7,"Thin exposed edge did not centre its wall lantern");
                var shape=LanternGeometry.fullShape(LanternBlock.Style.GOTHIC,LanternBlock.Mount.WALL,LanternBlock.Size.SMALL,face,false)
                        .move(offset.x,offset.y,offset.z);
                var pieces=shape.toAabbs().stream().map(net.minecraft.world.phys.AABB::getCenter)
                        .sorted(java.util.Comparator.comparingDouble(p -> p.get(across))).toList();
                Vec3 normal=Vec3.atLowerCornerOf(face.getNormal());
                for(int index:new int[]{0,pieces.size()/2,pieces.size()-1}) {
                    var aim=Vec3.atLowerCornerOf(owner).add(pieces.get(index));
                    var start=aim.add(normal.scale(2));
                    var expected=shape.clip(start,aim,owner);
                    var hit=view.clip(new ClipContext(start,aim,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,player));
                    context.assertTrue(expected!=null && hit.getBlockPos().equals(owner) && hit.getLocation().distanceToSqr(expected.getLocation())<1e-10,
                            "Recessed or transverse wall geometry lost a real piece of metal or glass");
                }
            }
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void builderToolsPickExposedLanternsAcrossAllLayerOffsets(GameTestHelper context) {
        int poses = 0, walls = 0, misses = 0, helpers = 0;
        for (Block fixture : LanternLayerFixture.blocks()) for (Direction anchored : Direction.Plane.HORIZONTAL)
            for (int count = 1; count <= 8; count++) for (Direction face : Direction.Plane.HORIZONTAL)
                for (var style : LanternBlock.Style.values()) for (var size : LanternBlock.Size.values()) {
                    var support = fixture.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, anchored).setValue(BlockStateProperties.LAYERS, count);
                    var owner = BlockPos.ZERO.relative(face);
                    var lamp = lantern(style).defaultBlockState().setValue(LanternBlock.MOUNT, LanternBlock.Mount.WALL)
                            .setValue(LanternBlock.FACING, face).setValue(LanternBlock.SIZE, size);
                    var states = wallRayFixture(owner, lamp, support);
                    var view = lanternCollisionView(context, states);
                    Vec3 shift = LanternSupport.offset(view, owner, lamp);
                    var shape = LanternGeometry.fullShape(style, LanternBlock.Mount.WALL, size, face, false)
                            .move(shift.x, shift.y, shift.z);
                    Vec3 normal = Vec3.atLowerCornerOf(face.getNormal());
                    poses++;
                    // Front-on rays at the lowest, centre and highest pieces include shifted helpers.
                    var points = shape.toAabbs().stream().map(net.minecraft.world.phys.AABB::getCenter)
                            .sorted(java.util.Comparator.comparingDouble(p -> p.y)).toList();
                    for (int i : new int[]{0, points.size() / 2, points.size() - 1}) {
                        var aim = Vec3.atLowerCornerOf(owner).add(points.get(i));
                        var start = aim.add(normal.scale(i == 0 ? 80 : 4));
                        var end = aim.subtract(normal.scale(2));
                        var expected = shape.clip(start, end, owner);
                        var target = owner.atY(BlockPos.containing(aim).getY());
                        // Axiom sees only the outlines in the traversed cells. A recessed
                        // body can leave the lantern's own cell completely empty.
                        var original = view.getBlockState(target).getShape(view, target).clip(start, end, target);
                        if (original == null) original = support.getShape(view, BlockPos.ZERO).clip(start, end, BlockPos.ZERO);
                        if (original == null) {
                            var cursor = start.subtract(normal.scale(64));
                            original = BlockHitResult.miss(cursor, face.getOpposite(), BlockPos.containing(cursor));
                            misses++;
                        } else if (original.getBlockPos().equals(BlockPos.ZERO)) walls++;
                        if (!target.equals(owner)) helpers++;
                        var hit = DecorBuilderTarget.resolve(view, start, normal.reverse(), original);
                        context.assertTrue(expected != null && hit.getBlockPos().equals(target)
                                        && expected.getLocation().distanceToSqr(hit.getLocation()) < 1e-10,
                                "Wrong builder pick for " + lamp + " on " + support + " at " + aim + ": " + hit);
                        // An edge-mounted lantern can sit laterally outside its owner column.
                        var blocker = BlockPos.containing(aim.add(normal.scale(2)));
                        var nearer = net.minecraft.world.phys.shapes.Shapes.block().clip(start, end, blocker);
                        context.assertTrue(nearer != null, "Blocker missed the test ray");
                        context.assertTrue(DecorBuilderTarget.resolve(view, start, normal.reverse(), nearer) == nearer,
                                "Hidden lantern displaced a nearer target for " + lamp + " on " + support + " at " + aim);
                    }
                }
        context.assertTrue(poses == 1536 && walls > 0 && misses > 0 && helpers > 0, "Incomplete builder pick coverage");
        System.out.printf("DAEDALON_BUILDER_LANTERNS poses=%d walls=%d misses=%d helpers=%d%n", poses, walls, misses, helpers);
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void translatedOwnerAndHelperRaysCannotSkipAnOpaqueDdaCell(GameTestHelper context) {
        var player=context.makeMockServerPlayerInLevel();
        var fixture=LanternLayerFixture.SOLID;
        BlockPos owner=new BlockPos(1,0,0);
        int owners=0, helpers=0;
        for (Direction anchored:Direction.Plane.HORIZONTAL)
          for(var style:LanternBlock.Style.values()) for(var size:LanternBlock.Size.values()) {
            BlockState support=fixture.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING,anchored)
                    .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LAYERS,1);
            BlockState lamp=lantern(style).defaultBlockState().setValue(LanternBlock.MOUNT,LanternBlock.Mount.WALL)
                    .setValue(LanternBlock.FACING,Direction.EAST).setValue(LanternBlock.SIZE,size);
            java.util.Map<BlockPos,BlockState> states=wallRayFixture(owner,lamp,support);
            var view=lanternCollisionView(context,states);
            for(int dy:new int[]{-1,0,1}) {
                if(dy!=0 && !LanternBlock.needsPart(lamp,dy)) continue;
                BlockPos cell=owner.above(dy);BlockState state=states.get(cell);
                var offset=LanternSupport.offset(view,owner,lamp);
                var shape=LanternGeometry.fullShape(style,LanternBlock.Mount.WALL,size,Direction.EAST,false)
                        .move(offset.x,offset.y-dy,offset.z);
                Vec3 start=null,end=null;
                for (var box:shape.toAabbs()) {
                    double low=Math.max(0,box.minY), high=Math.min(1,box.maxY);
                    if (high<=low) continue;
                    var p=box.getCenter().with(Direction.Axis.Y,(low+high)*.5);
                    if (box.minZ<-.0001 || box.maxZ>1.0001) {
                        double z=box.minZ<0 ? (box.minZ+Math.min(0,box.maxZ))/2 : (Math.max(1,box.minZ)+box.maxZ)/2;
                        end=Vec3.atLowerCornerOf(cell).add(p.x,p.y,z);
                        start=end.add(3,0,0);
                    } else if (box.minX<-.0001 || box.maxX>1.0001) {
                        double x=box.minX<0 ? (box.minX+Math.min(0,box.maxX))/2 : (Math.max(1,box.minX)+box.maxX)/2;
                        end=Vec3.atLowerCornerOf(cell).add(x,p.y,p.z);
                        start=end.add(0,0,3);
                    }
                    if (start!=null) break;
                }
                if (start==null) continue; // Some thin finials on the lantern do stay in their nominal cell.
                var raw=shape.clip(start,end,cell);
                context.assertTrue(raw!=null && !BlockPos.containing(raw.getLocation()).equals(cell),"Expected real out-of-cell geometry");
                if (dy==0) owners++; else helpers++;
                context.assertTrue(LanternRaycast.closest(view,start,end,cell,state,raw)==null,
                        "Translated owner/helper ended ray traversal before its hit's DDA cell");
                BlockPos opaque=BlockPos.containing(raw.getLocation().lerp(end,.00001));
                BlockState previous=states.put(opaque,Blocks.STONE.defaultBlockState());
                var hit=view.clip(new ClipContext(start,end,ClipContext.Block.OUTLINE,
                        ClipContext.Fluid.NONE,player));
                context.assertTrue(hit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK && hit.getBlockPos().equals(opaque),
                        "Translated lantern outline tunnelled through the opaque intervening cell");
                if (previous==null) states.remove(opaque); else states.put(opaque,previous);
            }
        }
        context.assertTrue(owners>0 && helpers>0,"Check at least one actual translated owner and continuation: "+owners+"/"+helpers);
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void actualCollisionIteratorFindsLayerMountedOwnersAndVerticalHelpers(GameTestHelper context) {
        for(Block fixture:LanternLayerFixture.blocks())
            for(var style:LanternBlock.Style.values()) for(var size:LanternBlock.Size.values())
                for(Direction anchored:Direction.Plane.HORIZONTAL) for(int count=1;count<=8;count++)
                    for(Direction face:Direction.Plane.HORIZONTAL) {
                        BlockState support=fixture.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING,anchored)
                                .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.LAYERS,count);
                        BlockPos owner=BlockPos.ZERO.relative(face);
                        BlockState lamp=lantern(style).defaultBlockState().setValue(LanternBlock.MOUNT,LanternBlock.Mount.WALL)
                                .setValue(LanternBlock.FACING,face).setValue(LanternBlock.SIZE,size);
                        var states=wallRayFixture(owner,lamp,support);
                        var view=lanternCollisionView(context,states);
                        for(int dy:new int[]{-1,0,1}) {
                            if(dy!=0 && !LanternBlock.needsPart(lamp,dy)) continue;
                            BlockPos cell=owner.above(dy);BlockState state=states.get(cell);
                            context.assertTrue(state.hasLargeCollisionShape(),"Lantern owner/helper lost dynamic overhang bounds");
                            int collisionBoxes = state.getCollisionShape(view, cell).toAabbs().size();
                            int outlineBoxes = state.getShape(view, cell).toAabbs().size();
                            context.assertTrue(collisionBoxes <= 50 && outlineBoxes <= 50,
                                    "Translated lantern exceeded the box budget for " + style + "/" + size + "/" + face
                                            + "/layers=" + count + "/cell=" + dy + ": " + collisionBoxes + "/" + outlineBoxes);
                            var offset=LanternSupport.offset(view,owner,lamp);
                            var full=LanternGeometry.fullShape(style,LanternBlock.Mount.WALL,size,face,false)
                                    .move(offset.x+owner.getX(),offset.y+owner.getY(),offset.z+owner.getZ());
                            var shape=net.minecraft.world.phys.shapes.Shapes.joinUnoptimized(full,net.minecraft.world.phys.shapes.Shapes.box(
                                    cell.getX()-2,cell.getY(),cell.getZ()-2,cell.getX()+3,cell.getY()+1,cell.getZ()+3),
                                    net.minecraft.world.phys.shapes.BooleanOp.AND);
                            if (shape.isEmpty()) continue;
                            var box=shape.bounds();
                            var samples=new java.util.ArrayList<Vec3>();
                            samples.add(shape.toAabbs().get(0).getCenter());
                            for(double fx:new double[]{.1,.9}) for(double fz:new double[]{.1,.9}) {
                                double x=box.minX+(box.maxX-box.minX)*fx,z=box.minZ+(box.maxZ-box.minZ)*fz,y=(box.minY+box.maxY)/2;
                                samples.add(new Vec3(x,y,z));
                            }
                            for (var sample:samples) {
                                var query=net.minecraft.world.phys.AABB.ofSize(sample,.0002,.0002,.0002);
                                var collisions=new net.minecraft.world.level.BlockCollisions<BlockPos>(view,null,query,false,(pos,foundShape)->pos.immutable());
                                boolean found=false;while(collisions.hasNext()) found|=collisions.next().equals(cell);
                                boolean expected=net.minecraft.world.phys.shapes.Shapes.joinIsNotEmpty(
                                        net.minecraft.world.phys.shapes.Shapes.create(query),shape,net.minecraft.world.phys.shapes.BooleanOp.AND);
                                context.assertTrue(found==expected,"Motion disagreed with the translated lantern surface: "+style+" "+size+" "+face+" "+count);
                            }
                        }
                    }
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void debugMountCycleRetainsLightAndFacingAcrossEveryDesignAndSize(GameTestHelper context) {
        var world=context.getLevel();var player=context.makeMockServerPlayerInLevel();
        world.getServer().getPlayerList().getOps().add(new ServerOpListEntry(player.getGameProfile(),4,false));
        ItemStack stick=net.minecraft.world.item.Items.DEBUG_STICK.getDefaultInstance();player.setItemInHand(InteractionHand.MAIN_HAND,stick);
        TestComponents.put(stick, DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT,"mount");
        int sample=0;
        for(var style:LanternBlock.Style.values()) for(var size:LanternBlock.Size.values()) {
            BlockPos owner=context.absolutePos(new BlockPos(200+sample++*4,40,200));
            LanternBlock block=lantern(style);
            world.setBlock(owner,block.defaultBlockState().setValue(LanternBlock.SIZE,size)
                    .setValue(LanternBlock.FACING,Direction.WEST).setValue(LanternBlock.LIT,false)
                    .setValue(LanternBlock.BRIGHTNESS,LanternBlock.Brightness.LOW),Block.UPDATE_ALL);
            for(var mount:new LanternBlock.Mount[]{LanternBlock.Mount.WALL,LanternBlock.Mount.HANGING,LanternBlock.Mount.PIER}) {
                stick.useOn(use(player,owner,Direction.UP));
                BlockState selected=world.getBlockState(owner);
                context.assertTrue(selected.getValue(LanternBlock.MOUNT)==mount,"Debug mount must cycle seated, wall, hanging for every design and size");
                context.assertTrue(selected.getValue(LanternBlock.SIZE)==size && selected.getValue(LanternBlock.FACING)==Direction.WEST
                        && !selected.getValue(LanternBlock.LIT) && selected.getValue(LanternBlock.BRIGHTNESS)==LanternBlock.Brightness.LOW,
                        "Changing mount must preserve size, facing and both saved lighting settings");
                for(int dy:new int[]{-1,1}) {
                    BlockPos part=owner.above(dy);BlockState found=world.getBlockState(part);
                    context.assertTrue(LanternBlock.needsPart(selected,dy)
                                    ? found.getBlock() instanceof LanternPartBlock && owner.equals(LanternPartBlock.resolveAnchorPos(world,part,found))
                                    : found.isAir(),"Mount cycle left a missing, stale or incorrectly owned body helper");
                }
                world.setBlock(owner.east(),Blocks.STONE.defaultBlockState(),Block.UPDATE_ALL);
                world.removeBlock(owner.east(),false);
                context.assertTrue(world.getBlockState(owner)==selected,"Neighbour changes must preserve the manually selected mount");
            }
            world.removeBlock(owner,false);
        }
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void debugMountReleasesItsOwnSuspensionAndPreservesForeignBodyCells(GameTestHelper context) {
        var world=context.getLevel();var player=context.makeMockServerPlayerInLevel();
        world.getServer().getPlayerList().getOps().add(new ServerOpListEntry(player.getGameProfile(),4,false));
        BlockPos top=context.absolutePos(new BlockPos(230,40,210));
        LanternBlock block=lantern(LanternBlock.Style.GOTHIC);
        world.setBlock(top,block.defaultBlockState().setValue(LanternBlock.MOUNT,LanternBlock.Mount.HANGING),Block.UPDATE_ALL);
        ItemStack item=block.asItem().getDefaultInstance();player.setItemInHand(InteractionHand.MAIN_HAND,item);
        item.useOn(use(player,top,Direction.DOWN));
        item.useOn(use(player,top.below(),Direction.DOWN));
        BlockPos owner=top.below(2);
        ItemStack stick=net.minecraft.world.item.Items.DEBUG_STICK.getDefaultInstance();player.setItemInHand(InteractionHand.MAIN_HAND,stick);
        TestComponents.put(stick, DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT,"mount");
        stick.useOn(use(player,top,Direction.DOWN));
        BlockState seated=world.getBlockState(owner);
        context.assertTrue(seated.getBlock()==block && seated.getValue(LanternBlock.MOUNT)==LanternBlock.Mount.PIER,
                "A chain hit must change its lantern to seated even when the new upper body replaces its old chain");
        context.assertTrue(world.getBlockState(top).isAir() && world.getBlockState(owner.below()).isAir()
                && owner.equals(LanternPartBlock.resolveAnchorPos(world,owner.above(),world.getBlockState(owner.above()))),
                "Changing away from hanging must release the chain and lower body while preserving the new upper body");
        world.setBlock(owner.below(),Blocks.STONE.defaultBlockState(),Block.UPDATE_ALL);
        stick.useOn(use(player,owner,Direction.UP));
        context.assertTrue(world.getBlockState(owner).getValue(LanternBlock.MOUNT)==LanternBlock.Mount.WALL
                && world.getBlockState(owner.below()).is(Blocks.STONE), "Wall mount must preserve the neighbouring build");
        world.removeBlock(owner.below(),false);
        stick.useOn(use(player,owner,Direction.UP));
        context.assertTrue(world.getBlockState(owner).getValue(LanternBlock.MOUNT)==LanternBlock.Mount.HANGING
                && world.getBlockState(owner).getValue(LanternBlock.CANOPY),"A fresh manually selected suspension must restore its ceiling rosette");
        world.removeBlock(owner,false);
        context.succeed();
    }

    private static java.util.Map<BlockPos,BlockState> wallRayFixture(BlockPos owner,BlockState lamp,BlockState support) {
        java.util.Map<BlockPos,BlockState> states=new java.util.HashMap<>();
        states.put(BlockPos.ZERO,support);states.put(owner,lamp);
        for(int dy:new int[]{-1,1}) if(LanternBlock.needsPart(lamp,dy))
            states.put(owner.above(dy),LanternPartBlock.withCellYOffset(ModBlocks.lanternPart().defaultBlockState(),dy));
        return states;
    }

    private static CollisionGetter lanternCollisionView(GameTestHelper context, java.util.Map<BlockPos,BlockState> states) {
        // A typed view keeps vanilla's default collision methods in both named and intermediary environments.
        class LanternCollisionFixture implements CollisionGetter, FinialRaycast.IndexedWorld {
            private FinialRaycast.Index index;

            @Override public FinialRaycast.Index daedalon$index(boolean create) {
                if (create && index == null) index = new FinialRaycast.Index();
                return index;
            }
            @Override public void daedalon$clearIndex() { index = null; }
            @Override public BlockState getBlockState(BlockPos pos) {
                return states.getOrDefault(pos, Blocks.AIR.defaultBlockState());
            }
            @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
            @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
            @Override public BlockGetter getChunkForCollisions(int chunkX, int chunkZ) { return this; }
            @Override public WorldBorder getWorldBorder() { return context.getLevel().getWorldBorder(); }
            @Override public java.util.List<VoxelShape> getEntityCollisions(Entity entity, AABB box) {
                return java.util.List.of();
            }
            @Override public int getHeight() { return 384; }
            @Override public int getMinBuildHeight() { return -64; }
        }
        var view = new LanternCollisionFixture();
        states.forEach((pos, state) -> FinialRaycast.update(view, pos, state));
        return view;
    }

    private static LanternBlock lantern(LanternBlock.Style style) { return (LanternBlock)BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon","aganite_"+style.id()+"_lantern")); }
    private static UseOnContext use(ServerPlayer player,BlockPos hit,Direction side) {
        return new UseOnContext(player,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(hit),side,hit,false));
    }
}
