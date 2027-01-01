package com.oliver.daedalon.gametest;

import com.oliver.daedalon.block.DecorPreviewBounds;
import com.oliver.daedalon.block.FinialBlock;
import com.oliver.daedalon.block.FinialSupport;
import com.oliver.daedalon.block.FixedDecorBlock;
import com.oliver.daedalon.block.FinialSupportPlacement;
import com.oliver.daedalon.block.FinialRaycast;
import com.oliver.daedalon.block.TwoSizeDecorBlock;
import com.oliver.daedalon.item.DaedalonDebugProperties;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.InteractionHand;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import com.mojang.authlib.GameProfile;

public final class FinialGameTests {
    private static final class WarningPlayer extends ServerPlayer {
        private ItemStack held=ItemStack.EMPTY;
        private Component message;
        WarningPlayer(MinecraftServer server,ServerLevel world) {
            super(server, world, new GameProfile(java.util.UUID.randomUUID(), "finial-warning"),
                    net.minecraft.server.level.ClientInformation.createDefault());
        }
        @Override public boolean canUseGameMasterBlocks() { return true; }
        @Override public boolean isShiftKeyDown() { return false; }
        @Override public ItemStack getItemInHand(InteractionHand hand) { return held==null ? ItemStack.EMPTY : held; }
        @Override public void displayClientMessage(Component message,boolean overlay) { this.message=message; }
        @Override public void sendSystemMessage(Component message,boolean overlay) { this.message=message; }
    }
    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE,timeoutTicks=600)
    public void allFinialMaterialsKeepUprightBoundsAndTransformTheirSavedFits(GameTestHelper context) {
        int blocks=0,cases=0;
        for(var block:BuiltInRegistries.BLOCK) {
            if(!(block instanceof FinialBlock finial)) continue;
            blocks++;
            context.assertTrue(DaedalonDebugProperties.ordered(block.getStateDefinition().getProperties()).stream()
                    .allMatch(property -> property==TwoSizeDecorBlock.SIZE),"Automatic finial metadata leaked into debug controls");
            for(var size:TwoSizeDecorBlock.Size.values()) for(var profile:FinialSupport.Profile.values())
                for(Direction facing:Direction.Plane.HORIZONTAL) {
                    var state=block.defaultBlockState().setValue(TwoSizeDecorBlock.SIZE,size).setValue(FinialBlock.SUPPORT,profile).setValue(FinialBlock.FACING,facing);
                    var fit=FinialSupport.fit(state,finial.style());
                    var shape=state.getCollisionShape(context.getLevel(),BlockPos.ZERO,CollisionContext.empty());
                    var box=shape.bounds();
                    var particles=finial.getBreakParticleShape(state);
                    if(fit.mounted()) {
                        context.assertTrue(particles.toAabbs().size()==1 && particleCount(particles)<=64,
                                "Fitted base detail must never multiply vanilla break debris");
                    } else context.assertTrue(particles==shape,"Ordinary freestanding finial debris must remain unchanged");
                    context.assertTrue(Math.abs(box.maxY-fit.bodyY()-(size==TwoSizeDecorBlock.Size.SMALL ? 1 : 2))<1e-6,
                            "Finial ornament must retain its upright height: "+state);
                    context.assertTrue(DecorPreviewBounds.bounds(state).equals(box),"Axiom preview bounds differ from saved collision");
                    var rotated=FinialSupport.fit(state.rotate(Rotation.CLOCKWISE_90),finial.style());
                    context.assertTrue(Math.abs(rotated.centreX()-(1-fit.centreZ()))<1e-6
                            && Math.abs(rotated.centreZ()-fit.centreX())<1e-6,"Copied finial fit did not rotate");
                    for(var mirror:new Mirror[]{Mirror.LEFT_RIGHT,Mirror.FRONT_BACK}) {
                        var reflected=FinialSupport.fit(state.mirror(mirror),finial.style());
                        context.assertTrue(Math.abs(reflected.centreX()-(mirror==Mirror.FRONT_BACK ? 1-fit.centreX() : fit.centreX()))<1e-6
                                && Math.abs(reflected.centreZ()-(mirror==Mirror.LEFT_RIGHT ? 1-fit.centreZ() : fit.centreZ()))<1e-6,
                                "Copied finial fit did not mirror: "+state+" / "+mirror);
                    }
                    cases++;
                }
        }
        context.assertTrue(blocks==280 && cases==280*2*FinialSupport.Profile.values().length*4,"Missing material/finish/size coverage");
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE,timeoutTicks=600)
    public void fullWidthCopingFinialsStayOverTheirBlockCentreWithoutMovingTheMountingPlane(GameTestHelper context) {
        int cases=0;
        int minBoxes = Integer.MAX_VALUE, maxBoxes = 0, maxEdges = 0;
        for(var style:FixedDecorBlock.Style.values()) {
            if(!style.isFinial()) continue;
            var finial=(FinialBlock)BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon","bronze_"+style.idSuffix()));
            for(var size:TwoSizeDecorBlock.Size.values()) for(var profile:FinialSupport.Profile.values())
                for(Direction facing:Direction.Plane.HORIZONTAL) {
                    var state=finial.defaultBlockState().setValue(TwoSizeDecorBlock.SIZE,size)
                            .setValue(FinialBlock.SUPPORT,profile).setValue(FinialBlock.FACING,facing);
                    var fit=FinialSupport.fit(state,style);
                    assertCopingAnchor(context,state,fit);
                    // Reconstruct the actual top plane from a point extruded along the source normal.
                    // Moving its anchor must not translate the surface itself.
                    double gradient=profile.gradient(),normalLength=Math.sqrt(1+gradient*gradient);
                    double midpoint=(profile.start+profile.end)/2;
                    double sourceX=midpoint+gradient*profile.copingThickness/normalLength,sourceZ=.5;
                    if(profile.alignment!=FinialSupport.Alignment.AXIS) {
                        sourceX=.5+profile.alignment.offsetX; sourceZ=.5+profile.alignment.offsetZ;
                    }
                    var source=turnedAnchor(sourceX,sourceZ,facing,profile.offset);
                    double sourceY=profile.height(midpoint)+profile.copingThickness/normalLength-(profile.coping ? 1 : 0);
                    double expectedPlane=sourceY+fit.gradientX()*(fit.centreX()-source[0])+fit.gradientZ()*(fit.centreZ()-source[1]);
                    context.assertTrue(Math.abs(fit.planeY()-expectedPlane)<1e-8,
                            "Recentering changed the physical mounting plane: "+profile+"/"+facing);
                    var shape = state.getShape(context.getLevel(), BlockPos.ZERO);
                    context.assertTrue(shape == state.getCollisionShape(context.getLevel(), BlockPos.ZERO, CollisionContext.empty()),
                            "Finial outline and collision must share the same compact shape: " + state);
                    int boxes = shape.toAabbs().size();
                    context.assertTrue(boxes > 0 && boxes <= 50, "Finial must use 1–50 collision boxes: " + boxes + "/" + state);
                    minBoxes = Math.min(minBoxes, boxes);
                    maxBoxes = Math.max(maxBoxes, boxes);
                    int[] edges = {0};
                    shape.forAllEdges((minX, minY, minZ, maxX, maxY, maxZ) -> edges[0]++);
                    maxEdges = Math.max(maxEdges, edges[0]);
                    var box = shape.bounds();
                    if (fit.mounted()) {
                        double half = fit.baseWidth() * .5;
                        double low = Double.POSITIVE_INFINITY;
                        for (double x : new double[]{-half, half}) for (double z : new double[]{-half, half}) {
                            low = Math.min(low, fit.bottom(fit.x(x, z), fit.z(x, z)));
                        }
                        context.assertTrue(Math.abs(box.minY - low) < 1e-8,
                                "The compact finial base must reach the mounting plane: " + state);
                    }
                    context.assertTrue(Math.abs((box.minX+box.maxX)/2-fit.centreX())<1e-8
                                    && Math.abs((box.minZ+box.maxZ)/2-fit.centreZ())<1e-8,
                            "Selection and collision must share the centered ornament anchor");
                    cases++;
                }
        }
        context.assertTrue(cases==5*2*FinialSupport.Profile.values().length*4,"Cover every profile, style, size and facing");
        System.out.printf("DAEDALON_FINIAL_CENTRES passed cases=%d boxes=%d..%d edges<=%d%n",
                cases, minBoxes, maxBoxes, maxEdges);
        context.succeed();
    }

    private static void assertCopingAnchor(GameTestHelper context,net.minecraft.world.level.block.state.BlockState state,FinialSupport.Fit fit) {
        var profile=state.getValue(FinialBlock.SUPPORT);
        double nativeX=(profile.start+profile.end)/2,nativeZ=.5;
        // Preserve the finite steep top decks, whose centers differ from the supporting half-cell.
        if(profile.coping && profile.end-profile.start==.5) nativeX+=2*profile.copingThickness/Math.sqrt(5);
        if(profile.alignment!=FinialSupport.Alignment.AXIS) {
            nativeX=.5+profile.alignment.offsetX; nativeZ=.5+profile.alignment.offsetZ;
        }
        var expected=turnedAnchor(nativeX,nativeZ,state.getValue(FinialBlock.FACING),profile.offset);
        context.assertTrue(Math.abs(fit.centreX()-expected[0])<1e-8 && Math.abs(fit.centreZ()-expected[1])<1e-8,
                "Finial must keep its block/finite-deck center: "+profile+"/"+state.getValue(FinialBlock.FACING)
                        +" expected="+java.util.Arrays.toString(expected)+" actual="+fit.centreX()+","+fit.centreZ());
    }

    private static double[] turnedAnchor(double x,double z,Direction facing,boolean offset) {
        double[] result=switch(facing) {
            case SOUTH -> new double[]{1-z,x}; case WEST -> new double[]{1-x,1-z};
            case NORTH -> new double[]{z,1-x}; default -> new double[]{x,z};
        };
        if(offset) { result[0]-=facing.getStepX(); result[1]-=facing.getStepZ(); }
        return result;
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE,timeoutTicks=600)
    public void realPlacementChoosesEveryCopingProfileAndKeepsTheFittedBaseSelectable(GameTestHelper context) {
        var world=context.getLevel();
        var player=context.makeMockServerPlayerInLevel();
        BlockPos support=context.absolutePos(new BlockPos(4,3,4)),owner=support.above();
        player.setPos(Vec3.atCenterOf(owner.offset(5,4,5)));
        for(int y=-2;y<=4;y++) for(int x=-3;x<=3;x++) for(int z=-3;z<=3;z++)
            world.setBlock(support.offset(x,y,z),Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS);
        for(var style:FixedDecorBlock.Style.values()) {
            if(!style.isFinial()) continue;
            var block=(FinialBlock)BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon","bronze_"+style.idSuffix()));
            for(var copingBlock:java.util.List.of(FinialCopingFixture.BLOCK,FinialCopingFixture.GRAND))
            for(var size:TwoSizeDecorBlock.Size.values()) for(var surface:FinialCopingFixture.Surface.values())
                for(Direction facing:Direction.Plane.HORIZONTAL) for(boolean offset:new boolean[]{false,true}) {
                    if(offset && surface!=FinialCopingFixture.Surface.STEEP_UPPER) continue;
                    world.removeBlock(owner,false);
                    var coping=copingBlock.defaultBlockState().setValue(FinialCopingFixture.SURFACE,surface)
                            .setValue(FinialCopingFixture.OFFSET,offset).setValue(BlockStateProperties.HORIZONTAL_FACING,facing);
                    world.setBlock(support,coping,Block.UPDATE_ALL);
                    var stack=block.asItem().getDefaultInstance();
                    TestComponents.state(stack, "size",size.getSerializedName());
                    player.setItemInHand(InteractionHand.MAIN_HAND,stack);
                    var hit=new BlockHitResult(Vec3.atCenterOf(support),Direction.NORTH,support,false);
                    var result=stack.useOn(new UseOnContext(player,InteractionHand.MAIN_HAND,hit));
                    var placed=world.getBlockState(owner);
                    context.assertTrue(result.consumesAction() && placed.is(block),"Side hit must place the finial above the coping: "+style+"/"+size+"/"+surface+"/"+facing+"/offset="+offset+" result="+result);
                    var expected=FinialSupport.Profile.find(offset ? "steep_upper_offset" : surface.getSerializedName(),
                            true,copingBlock==FinialCopingFixture.GRAND);
                    context.assertTrue(placed.getValue(TwoSizeDecorBlock.SIZE)==size
                            && placed.getValue(FinialBlock.SUPPORT)==expected && placed.getValue(FinialBlock.FACING)==facing,
                            "Placement lost the coping profile or selected size");
                    var fit=FinialSupport.fit(placed,style);
                    Vec3 top=Vec3.atLowerCornerOf(owner).add(fit.centreX(),fit.bodyY()+.01,fit.centreZ());
                    var selected=world.clipWithInteractionOverride(top.add(0,.05,0),top.add(0,-.1,0),support,
                            coping.getCollisionShape(world,support,CollisionContext.empty()),coping);
                    context.assertTrue(selected!=null && selected.getBlockPos().equals(owner),"Fitted lower base must select its owner");
                    world.removeBlock(support,false);
                    context.assertTrue(world.getBlockState(owner).is(block),"An unsupported finial must retain its fitted state");
                }
        }
        world.removeBlock(owner,false);
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE,timeoutTicks=1200)
    public void installedErydonCopingAcceptsFirstUseFromActualOutlineHits(GameTestHelper context) throws ReflectiveOperationException {
        var ordinary=ResourceLocation.fromNamespaceAndPath("erydon","aganite_coping_georgian");
        if(!BuiltInRegistries.BLOCK.containsKey(ordinary)) {
            context.assertTrue(!Boolean.getBoolean("daedalon.test.requireErydon"),"Requested real ERYDON integration but its coping is not installed");
            System.out.println("DAEDALON_ERYDON_FINIAL_INTEGRATION unavailable (standalone fixture run)");
            context.succeed();
            return;
        }
        var world=context.getLevel();
        var player=context.makeMockServerPlayerInLevel();
        BlockPos support=context.absolutePos(new BlockPos(4,5,4)),owner=support.above();
        player.setPos(Vec3.atCenterOf(owner.offset(8,6,8)));
        for(int y=-3;y<=5;y++) for(int x=-4;x<=4;x++) for(int z=-4;z<=4;z++)
            world.setBlock(support.offset(x,y,z),Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS);
        var finial=(FinialBlock)BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon","bronze_sphaira_finial"));
        int cases=0;
        for(String path:new String[]{"aganite_coping_georgian","aganite_coping_georgian_grand"}) {
            var id=ResourceLocation.fromNamespaceAndPath("erydon",path);
            context.assertTrue(BuiltInRegistries.BLOCK.containsKey(id),"Real grand coping is missing from the integration runtime");
            var copingBlock=BuiltInRegistries.BLOCK.get(id);
            context.assertTrue(copingBlock.getClass().getName().equals("com.oliver.erydon.block.CopingBlock"),"Integration must exercise the real ERYDON implementation");
            var attachment=copingBlock.getClass().getMethod("attachmentPose",net.minecraft.world.level.block.state.BlockState.class);
            for(var coping:copingBlock.getStateDefinition().getPossibleStates()) {
                String surface=FinialSupportPlacement.named(coping,"surface");
                boolean offset=FinialSupportPlacement.named(coping,"offset").equals("true");
                if(FinialSupportPlacement.named(coping,"waterlogged").equals("true") || offset && !surface.equals("steep_upper")) continue;
                world.setBlock(support,coping,Block.UPDATE_CLIENTS);
                var outline=coping.getShape(world,support,CollisionContext.empty());
                Vec3 centre=outline.bounds().getCenter().add(Vec3.atLowerCornerOf(support));
                var pose=attachment.invoke(null,coping);
                var poseType=pose.getClass();
                double px=(double)poseType.getMethod("centreX").invoke(pose),pz=(double)poseType.getMethod("centreZ").invoke(pose);
                double py=(double)poseType.getMethod("topCentreY").invoke(pose);
                double gx=(double)poseType.getMethod("gradientX").invoke(pose),gz=(double)poseType.getMethod("gradientZ").invoke(pose);
                double yaw=(double)poseType.getMethod("yawRadians").invoke(pose);
                double run=(double)poseType.getMethod("runLength").invoke(pose),width=(double)poseType.getMethod("width").invoke(pose);
                for(var size:TwoSizeDecorBlock.Size.values()) for(Direction approach:Direction.values()) {
                    world.removeBlock(owner,false);
                    var stack=finial.asItem().getDefaultInstance();
                    TestComponents.state(stack, "size",size.getSerializedName());
                    player.setItemInHand(InteractionHand.MAIN_HAND,stack);
                    Vec3 start=centre.add(approach.getStepX()*4,approach.getStepY()*4,approach.getStepZ()*4);
                    var hit=outline.clip(start,centre,support);
                    String detail=path+"/"+surface+"/"+FinialSupportPlacement.named(coping,"facing")+"/offset="+offset+"/"+size+"/"+approach;
                    context.assertTrue(hit!=null,"Actual coping outline was not reached: "+detail);
                    var result=stack.useOn(new UseOnContext(player,InteractionHand.MAIN_HAND,hit));
                    var placed=world.getBlockState(owner);
                    context.assertTrue(result.consumesAction() && placed.is(finial),"First actual outline hit rejected: "+detail+" / "+result);
                    var expected=FinialSupport.Profile.find(offset ? "steep_upper_offset" : surface,true,path.endsWith("_grand"));
                    context.assertTrue(placed.getValue(FinialBlock.SUPPORT)==expected && placed.getValue(TwoSizeDecorBlock.SIZE)==size,
                            "Real coping placement selected the wrong saved fit: "+detail);
                    var fit=FinialSupport.fit(placed,finial.style());
                    assertCopingAnchor(context,placed,fit);
                    double dx=fit.centreX()-px,dz=fit.centreZ()-pz;
                    context.assertTrue(Math.abs(dx*Math.cos(yaw)+dz*Math.sin(yaw))<=run/2+1e-8
                                    && Math.abs(-dx*Math.sin(yaw)+dz*Math.cos(yaw))<=width/2+1e-8,
                            "Centered anchor must remain inside the actual finite coping top deck: "+detail);
                    double half=fit.baseWidth()/2;
                    for(double u:new double[]{-half,half}) for(double v:new double[]{-half,half}) {
                        double x=fit.x(u,v),z=fit.z(u,v);
                        double authoredTop=py+gx*(x-px)+gz*(z-pz);
                        context.assertTrue(Math.abs(fit.bottom(x,z)+1-authoredTop)<1e-8,
                                "Centered finial base must stay on ERYDON's actual authored attachment plane: "+detail);
                    }
                    cases++;
                }
                world.removeBlock(owner,false);
                world.removeBlock(support,false);
            }
        }
        context.assertTrue(cases==1632,"Real coping matrix must cover 16 surfaces, all facings, offset steep uppers, both designs/sizes and six approach rays: "+cases);
        System.out.println("DAEDALON_ERYDON_FINIAL_INTEGRATION passed cases="+cases);
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE,timeoutTicks=600)
    public void copingOverhangHitsPassTheRealServerPacketCheckOnlyForFinials(GameTestHelper context) {
        var world=context.getLevel();
        var player=context.makeMockServerPlayerInLevel();
        world.getServer().getPlayerList().getOps().add(new ServerOpListEntry(player.getGameProfile(),4,false));
        player.setGameMode(GameType.CREATIVE);
        player.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(1));
        BlockPos support=context.absolutePos(new BlockPos(4,5,4)),owner=support.above();
        for(int y=-3;y<=5;y++) for(int x=-4;x<=4;x++) for(int z=-4;z<=4;z++)
            world.setBlock(support.offset(x,y,z),Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS);
        var finial=(FinialBlock)BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon","bronze_sphaira_finial"));
        int sequence=0,placements=0,invalid=0;
        var copings=new java.util.ArrayList<Block>(java.util.List.of(FinialCopingFixture.BLOCK,FinialCopingFixture.GRAND));
        for(String path:new String[]{"aganite_coping_georgian","aganite_coping_georgian_grand"}) {
            var id=ResourceLocation.fromNamespaceAndPath("erydon",path);
            if(BuiltInRegistries.BLOCK.containsKey(id)) copings.add(BuiltInRegistries.BLOCK.get(id));
        }
        for(var copingBlock:copings)
            for(Direction facing:Direction.Plane.HORIZONTAL) {
                var property=copingBlock.getStateDefinition().getProperty("surface");
                var coping=withNamed(copingBlock.defaultBlockState(),property,"diagonal").setValue(BlockStateProperties.HORIZONTAL_FACING,facing);
                world.setBlock(support,coping,Block.UPDATE_CLIENTS);
                var outline=coping.getShape(world,support,CollisionContext.empty());
                var hit=overhangHit(outline,support);
                context.assertTrue(hit!=null,"The diagonal coping must expose a genuine hit outside vanilla's owner-centre tolerance");
                Vec3 eye=hit.getLocation().add(hit.getDirection().getStepX()*2,1,hit.getDirection().getStepZ()*2);
                player.setPos(eye.x,eye.y-player.getEyeHeight(player.getPose()),eye.z);
                context.assertTrue(player.getEyePosition().distanceToSqr(Vec3.atCenterOf(support))<36,"Packet regression must stay within ordinary reach");
                for(var size:TwoSizeDecorBlock.Size.values()) for(var hand:InteractionHand.values()) {
                    world.removeBlock(owner,false);
                    var stack=finial.asItem().getDefaultInstance();
                    TestComponents.state(stack, "size",size.getSerializedName());
                    player.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
                    player.setItemInHand(InteractionHand.OFF_HAND,ItemStack.EMPTY);
                    player.setItemInHand(hand,stack);
                    player.connection.handleUseItemOn(new ServerboundUseItemOnPacket(hand,hit,sequence++));
                    context.assertTrue(world.getBlockState(owner).is(finial)
                                    && world.getBlockState(owner).getValue(TwoSizeDecorBlock.SIZE)==size,
                            "Valid coping overhang packet must place on the first use: "+copingBlock+"/"+facing+"/"+size+"/"+hand);
                    placements++;
                    world.removeBlock(owner,false);
                    var spoofed=new BlockHitResult(hit.getLocation().add(0,2,0),hit.getDirection(),support,false);
                    player.connection.handleUseItemOn(new ServerboundUseItemOnPacket(hand,spoofed,sequence++));
                    context.assertTrue(world.getBlockState(owner).isAir(),"An off-outline packet must retain vanilla rejection");
                    invalid++;
                }
                // A finial in the other hand must not grant an unrelated item an exception.
                player.setItemInHand(InteractionHand.MAIN_HAND,Items.STONE.getDefaultInstance());
                player.setItemInHand(InteractionHand.OFF_HAND,finial.asItem().getDefaultInstance());
                player.connection.handleUseItemOn(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND,hit,sequence++));
                context.assertTrue(world.getBlockState(owner).isAir()
                                && world.getBlockState(hit.getBlockPos().relative(hit.getDirection())).isAir(),
                        "An unrelated packet hand must retain vanilla's hit-location validation");
                invalid++;
                world.removeBlock(support,false);
            }
        context.assertTrue(placements==copings.size()*16 && invalid==copings.size()*20,
                "Cover both coping designs, all facings, both sizes and both packet hands");
        System.out.println("DAEDALON_FINIAL_PACKETS passed placements="+placements+" invalid="+invalid);
        context.succeed();
    }

    private static <T extends Comparable<T>> net.minecraft.world.level.block.state.BlockState withNamed(net.minecraft.world.level.block.state.BlockState state,
            net.minecraft.world.level.block.state.properties.Property<T> property,String value) {
        return state.setValue(property,property.getValue(value).orElseThrow());
    }

    private static BlockHitResult overhangHit(net.minecraft.world.phys.shapes.VoxelShape outline,BlockPos support) {
        Vec3 ownerCentre=Vec3.atCenterOf(support);
        for(var box:outline.toAabbs()) for(Direction approach:Direction.Plane.HORIZONTAL) {
            Vec3 centre=box.getCenter().add(Vec3.atLowerCornerOf(support));
            var hit=outline.clip(centre.add(approach.getStepX()*4,0,approach.getStepZ()*4),centre,support);
            if(hit==null) continue;
            var delta=hit.getLocation().subtract(ownerCentre);
            if(Math.abs(delta.x)>1.001 || Math.abs(delta.y)>1.001 || Math.abs(delta.z)>1.001) return hit;
        }
        return null;
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE,timeoutTicks=600)
    public void slabsAndHalfLayersKeepEveryFinialOnTheirActualSurface(GameTestHelper context) {
        var world=context.getLevel();
        var player=context.makeMockServerPlayerInLevel();
        BlockPos support=context.absolutePos(new BlockPos(4,5,4)),owner=support.above();
        var bottom=Blocks.STONE_SLAB.defaultBlockState().setValue(net.minecraft.world.level.block.SlabBlock.TYPE,net.minecraft.world.level.block.state.properties.SlabType.BOTTOM);
        var top=bottom.setValue(net.minecraft.world.level.block.SlabBlock.TYPE,net.minecraft.world.level.block.state.properties.SlabType.TOP);
        var doubled=bottom.setValue(net.minecraft.world.level.block.SlabBlock.TYPE,net.minecraft.world.level.block.state.properties.SlabType.DOUBLE);
        var layer=FinialCopingFixture.LAYER.defaultBlockState();
        var multiface=FinialCopingFixture.MULTIFACE_LAYER.defaultBlockState();
        var supports=java.util.List.of(bottom,top,doubled,layer,multiface);
        player.setPos(Vec3.atCenterOf(owner.offset(5,4,5)));
        for(int y=-2;y<=4;y++) for(int x=-3;x<=3;x++) for(int z=-3;z<=3;z++)
            world.setBlock(support.offset(x,y,z),Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS);
        int checked=0,loweredRays=0;
        for(var style:FixedDecorBlock.Style.values()) {
            if(!style.isFinial()) continue;
            var finial=(FinialBlock)BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon","bronze_"+style.idSuffix()));
            for(var size:TwoSizeDecorBlock.Size.values()) for(var supportState:supports) for(Direction face:Direction.values()) {
                world.removeBlock(owner,false);
                world.setBlock(support,supportState,Block.UPDATE_ALL);
                var stack=finial.asItem().getDefaultInstance();
                TestComponents.state(stack, "size",size.getSerializedName());
                player.setItemInHand(InteractionHand.MAIN_HAND,stack);
                var hit=new BlockHitResult(Vec3.atCenterOf(support),face,support,false);
                var result=stack.useOn(new UseOnContext(player,InteractionHand.MAIN_HAND,hit));
                var placed=world.getBlockState(owner);
                boolean half=supportState!=top && supportState!=doubled;
                context.assertTrue(result.consumesAction() && placed.is(finial),"Slab/layer side placement lost its owner: "+supportState+"/"+face);
                context.assertTrue(world.getBlockState(support)==supportState && placed.getValue(TwoSizeDecorBlock.SIZE)==size,
                        "Mounting changed its supporting slab/layer or selected size");
                context.assertTrue(placed.getValue(FinialBlock.SUPPORT)==(half ? FinialSupport.Profile.HALF_HEIGHT : FinialSupport.Profile.NONE),
                        "Slab or layer chose the wrong persisted support height");
                var fit=FinialSupport.fit(placed,style);
                context.assertTrue(!fit.mounted() && Math.abs(fit.bodyY()-(half ? -.5 : 0))<1e-8,
                        "A horizontal slab must keep the ornament upright without adding a pedestal");
                context.assertTrue(FinialSupportPlacement.isClear(placed,world,owner),"Slab contact was incorrectly blocked");
                if(half) {
                    var bounds=placed.getShape(world,owner).bounds();
                    Vec3 start=Vec3.atLowerCornerOf(owner).add(bounds.minX-.25,bounds.minY+.125,fit.centreZ());
                    Vec3 end=Vec3.atLowerCornerOf(owner).add(bounds.maxX+.25,bounds.minY+.125,fit.centreZ());
                    var expected=placed.getShape(world,owner).clip(start,end,owner);
                    context.assertTrue(expected!=null && BlockPos.containing(expected.getLocation()).getY()==support.getY(),
                            "Outside-body ray must meet the lowered ornament below its owner cell");
                    String detail=" style="+style+" size="+size+" support="+supportState+" clickedFace="+face;
                    var indexed=FinialRaycast.closest(world,start,end,support,supportState,null);
                    context.assertTrue(indexed!=null && indexed.getBlockPos().equals(owner)
                                    && indexed.getLocation().distanceToSqr(expected.getLocation())<1e-10,
                            "Lowered ornament index differs from its actual geometry"+detail);
                    var supportOutline=supportState.getShape(world,support,CollisionContext.empty());
                    var supportHit=supportOutline.clip(start,end,support);
                    boolean supportNearer=supportHit!=null
                            && supportHit.getLocation().distanceToSqr(start)<=expected.getLocation().distanceToSqr(start);
                    var nearest=supportNearer ? supportHit : expected;
                    var selected=world.clipWithInteractionOverride(start,end,support,supportOutline,supportState);
                    context.assertTrue(selected!=null && selected.getBlockPos().equals(nearest.getBlockPos())
                                    && selected.getLocation().distanceToSqr(nearest.getLocation())<1e-10,
                            "Lowered selection must retain the physically nearer support or finial"+detail);
                    loweredRays++;
                    world.setBlock(support,top,Block.UPDATE_ALL);
                    context.assertTrue(world.getBlockState(owner).getValue(FinialBlock.SUPPORT)==FinialSupport.Profile.NONE,
                            "Changing a bottom slab to a top slab did not refresh the saved height");
                    world.setBlock(support,bottom,Block.UPDATE_ALL);
                    world.removeBlock(support,false);
                    context.assertTrue(world.getBlockState(owner).getValue(FinialBlock.SUPPORT)==FinialSupport.Profile.HALF_HEIGHT,
                            "Removing a support must retain the saved lowered pose");
                }
                checked++;
            }
            world.removeBlock(owner,false);
            for(var invalid:java.util.List.of(layer.setValue(FinialCopingFixture.LAYERS,3),layer.setValue(FinialCopingFixture.TOP,true),
                    multiface.setValue(BlockStateProperties.EAST,true),multiface.setValue(BlockStateProperties.DOWN,false).setValue(BlockStateProperties.UP,true))) {
                world.setBlock(support,invalid,Block.UPDATE_ALL);
                context.assertTrue(FinialSupportPlacement.fitted(finial.defaultBlockState(),world,support).getValue(FinialBlock.SUPPORT)==FinialSupport.Profile.NONE,
                        "Unsupported layer arrangement acquired a half-height fit");
            }
            for(Direction facing:java.util.List.of(Direction.NORTH,Direction.WEST)) {
                world.removeBlock(owner,false);
                world.setBlock(support,bottom,Block.UPDATE_ALL);
                world.setBlock(owner,finial.defaultBlockState().setValue(FinialBlock.FACING,facing)
                        .setValue(FinialBlock.SUPPORT,FinialSupport.Profile.HALF_HEIGHT),Block.UPDATE_ALL);
                for(var changedSupport:java.util.List.of(top,doubled,bottom,layer,multiface)) {
                    world.setBlock(support,changedSupport,Block.UPDATE_ALL);
                    context.assertTrue(world.getBlockState(owner).getValue(FinialBlock.FACING)==facing,
                            "Slab/layer refit reset a copied or mirrored finial's saved facing");
                }
            }
        }
        context.assertTrue(checked==300,"Cover five styles, both sizes, five supports and all six clicked faces");
        context.assertTrue(loweredRays==180,"Cover every lowered slab/layer ray without skipping a support");
        world.removeBlock(owner,false);
        assertMultifacePostOccludesIndexedOverhang(context,support,bottom,multiface);
        context.succeed();
    }

    private static void assertMultifacePostOccludesIndexedOverhang(GameTestHelper context,BlockPos support,
            net.minecraft.world.level.block.state.BlockState bottom,net.minecraft.world.level.block.state.BlockState multiface) {
        var world=context.getLevel();
        BlockPos owner=support.east().above();
        var finial=(FinialBlock)BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon","bronze_sphaira_finial"));
        var large=finial.defaultBlockState().setValue(TwoSizeDecorBlock.SIZE,TwoSizeDecorBlock.Size.LARGE)
                .setValue(FinialBlock.SUPPORT,FinialSupport.Profile.HALF_HEIGHT);
        world.setBlock(support,multiface,Block.UPDATE_ALL);
        world.setBlock(support.east(),bottom,Block.UPDATE_ALL);
        context.assertTrue(FinialSupportPlacement.isClear(large,world,owner),
                "The adversarial finial overhang must fit without intersecting either half-layer collision");
        world.setBlock(owner,large,Block.UPDATE_ALL);
        Vec3 start=Vec3.atLowerCornerOf(support).add(-.25,.625,.5),end=start.add(3,0,0);
        var expected=large.getShape(world,owner).clip(start,end,owner);
        context.assertTrue(expected!=null && BlockPos.containing(expected.getLocation()).equals(support),
                "The finial must extend into the same cell as the multiface targeting post");
        var indexed=FinialRaycast.closest(world,start,end,support,multiface,null);
        context.assertTrue(indexed!=null && indexed.getBlockPos().equals(owner)
                        && indexed.getLocation().distanceToSqr(expected.getLocation())<1e-10,
                "The adversarial ray must discover the indexed finial behind the targeting post");
        var supportOutline=multiface.getShape(world,support,CollisionContext.empty());
        var postHit=supportOutline.clip(start,end,support);
        context.assertTrue(postHit!=null && postHit.getLocation().y>support.getY()+.5
                        && postHit.getLocation().distanceToSqr(start)<expected.getLocation().distanceToSqr(start),
                "The authentic multiface targeting post must be strictly nearer than the indexed overhang");
        var selected=world.clipWithInteractionOverride(start,end,support,supportOutline,multiface);
        context.assertTrue(selected!=null && selected.getBlockPos().equals(support)
                        && selected.getLocation().distanceToSqr(postHit.getLocation())<1e-10,
                "An indexed finial must not be selected through a nearer multiface targeting post");
        world.removeBlock(owner,false);
        world.removeBlock(support.east(),false);
        world.removeBlock(support,false);
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void largePlacementPreservesIntrudingBlocksAndRespectsBuildHeight(GameTestHelper context) {
        var world=context.getLevel();
        var player=context.makeMockServerPlayerInLevel();
        BlockPos support=context.absolutePos(new BlockPos(4,3,4)),owner=support.above();
        var block=(FinialBlock)BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon","bronze_sphaira_finial"));
        var coping=FinialCopingFixture.BLOCK.defaultBlockState().setValue(FinialCopingFixture.SURFACE,FinialCopingFixture.Surface.FLAT);
        world.setBlock(support,coping,Block.UPDATE_ALL);
        world.setBlock(owner.above(),Blocks.STONE.defaultBlockState(),Block.UPDATE_ALL);
        var stack=block.asItem().getDefaultInstance();
        TestComponents.state(stack, "size","large");
        player.setItemInHand(InteractionHand.MAIN_HAND,stack);
        var hit=new BlockHitResult(Vec3.atCenterOf(support),Direction.UP,support,false);
        context.assertTrue(stack.useOn(new UseOnContext(player,InteractionHand.MAIN_HAND,hit)).consumesAction()
                && world.getBlockState(owner).is(block) && world.getBlockState(owner.above()).is(Blocks.STONE),
                "Large finials must place beside an existing obstruction without replacing it");
        world.removeBlock(owner.above(),false);
        var placed=world.getBlockState(owner);
        context.assertTrue(!FinialSupportPlacement.isClear(placed,world,new BlockPos(owner.getX(),world.getMaxBuildHeight()-1,owner.getZ())),
                "Full Large bounds must respect build height");
        world.removeBlock(owner,false);
        world.setBlock(support,coping.setValue(FinialCopingFixture.POST,true),Block.UPDATE_ALL);
        var small=FinialSupportPlacement.fitted(block.defaultBlockState(),world,support);
        context.assertTrue(FinialSupportPlacement.isClear(small,world,owner),
                "A decorative mounting may overlap a coping post");
        world.setBlock(support,Blocks.STONE.defaultBlockState(),Block.UPDATE_ALL);
        context.assertTrue(stack.useOn(new UseOnContext(player,InteractionHand.MAIN_HAND,hit)).consumesAction()
                && world.getBlockState(owner).getValue(FinialBlock.SUPPORT)==FinialSupport.Profile.NONE,
                "Ordinary full-block placement must work without an ERYDON support");
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE,timeoutTicks=600)
    public void directSlopePlacementFitsEveryGradientAndTheOccupiedSteepUpperOwner(GameTestHelper context) {
        var world=context.getLevel();
        var player=context.makeMockServerPlayerInLevel();
        BlockPos support=context.absolutePos(new BlockPos(4,5,4));
        int checked=0;
        for(var style:FixedDecorBlock.Style.values()) {
            if(!style.isFinial()) continue;
            var finial=(FinialBlock)BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon","bronze_"+style.idSuffix()));
            for(var size:TwoSizeDecorBlock.Size.values()) for(var entry:FinialCopingFixture.SLOPES.entrySet())
                for(Direction facing:Direction.Plane.HORIZONTAL) for(boolean offset:new boolean[]{false,true}) {
                    if(offset && entry.getKey()!=FinialSupport.Profile.STEEP_UPPER) continue;
                    var slope=entry.getValue().defaultBlockState().setValue(BlockStateProperties.HALF,Half.BOTTOM)
                            .setValue(BlockStateProperties.HORIZONTAL_FACING,facing);
                    world.setBlock(support,slope,Block.UPDATE_ALL);
                    BlockPos owner=offset ? support.above().relative(facing) : support.above();
                    if(offset) world.setBlock(support.above(),FinialCopingFixture.SLOPES.get(FinialSupport.Profile.STEEP_LOWER)
                            .defaultBlockState().setValue(BlockStateProperties.HALF,Half.BOTTOM).setValue(BlockStateProperties.HORIZONTAL_FACING,facing),Block.UPDATE_ALL);
                    var stack=finial.asItem().getDefaultInstance();
                    TestComponents.state(stack, "size",size.getSerializedName());
                    player.setItemInHand(InteractionHand.MAIN_HAND,stack);
                    var hit=new BlockHitResult(Vec3.atCenterOf(support),Direction.NORTH,support,false);
                    context.assertTrue(stack.useOn(new UseOnContext(player,InteractionHand.MAIN_HAND,hit)).consumesAction(),
                            "Direct slope fallback must place from a side hit");
                    var placed=world.getBlockState(owner);
                    context.assertTrue(placed.is(finial) && placed.getValue(TwoSizeDecorBlock.SIZE)==size
                                    && placed.getValue(FinialBlock.SUPPORT)==(offset ? FinialSupport.Profile.STEEP_UPPER_OFFSET : entry.getKey())
                                    && placed.getValue(FinialBlock.FACING)==facing,"Direct slope placement lost its fit or steep owner offset");
                    world.removeBlock(owner,false);
                    world.removeBlock(support.above(),false);
                    world.removeBlock(support,false);
                    checked++;
                }
        }
        context.assertTrue(checked==240,"Cover all five styles, both sizes, three gradients/positions and four facings");
        var finial=(FinialBlock)BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon","bronze_sphaira_finial"));
        world.setBlock(support,FinialCopingFixture.corner(FinialCopingFixture.SLOPES.get(FinialSupport.Profile.SLOPE)),Block.UPDATE_ALL);
        context.assertTrue(FinialSupportPlacement.fitted(finial.defaultBlockState(),world,support).getValue(FinialBlock.SUPPORT)==FinialSupport.Profile.NONE,
                "A non-planar slope corner must never be assigned a straight inclined base");
        world.removeBlock(support,false);
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void debugStickGrowthPreservesIntrudingBlocks(GameTestHelper context) {
        var world=context.getLevel();
        BlockPos support=context.absolutePos(new BlockPos(4,3,4)),owner=support.above();
        var player=new WarningPlayer(world.getServer(),world);
        var stick=Items.DEBUG_STICK.getDefaultInstance();
        TestComponents.put(stick, DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT,"size");
        player.held=stick;
        var usage=new UseOnContext(player,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(owner),Direction.UP,owner,false));
        world.setBlock(support,FinialCopingFixture.BLOCK.defaultBlockState().setValue(FinialCopingFixture.SURFACE,FinialCopingFixture.Surface.FLAT),Block.UPDATE_ALL);
        int checked=0;
        for(var style:FixedDecorBlock.Style.values()) {
            if(!style.isFinial()) continue;
            var finial=(FinialBlock)BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon","bronze_"+style.idSuffix()));
            var small=FinialSupportPlacement.fitted(finial.defaultBlockState(),world,support);
            world.setBlock(owner,small,Block.UPDATE_ALL);
            world.setBlock(owner.above(),Blocks.STONE.defaultBlockState(),Block.UPDATE_ALL);
            player.message=null;
            context.assertTrue(Items.DEBUG_STICK.useOn(usage).consumesAction(), "Finial size edit must be handled");
            context.assertTrue(world.getBlockState(owner).getValue(TwoSizeDecorBlock.SIZE)==TwoSizeDecorBlock.Size.LARGE
                    && world.getBlockState(owner.above()).is(Blocks.STONE), "Growth must preserve the neighbouring block");
            context.assertTrue(player.message!=null && player.message.getContents() instanceof TranslatableContents text
                    && text.getKey().equals("item.minecraft.debug_stick.update"), "Growth should report the selected size");
            world.removeBlock(owner.above(),false);
            Items.DEBUG_STICK.useOn(usage);
            context.assertTrue(world.getBlockState(owner).getValue(TwoSizeDecorBlock.SIZE)==TwoSizeDecorBlock.Size.SMALL,
                    "Successful resize must keep cycling");
            world.removeBlock(owner,false);
            checked++;
        }
        context.assertTrue(checked==5,"Cover every finial family");
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE,timeoutTicks=200)
    public void indexedAirOverhangSurvivesChunkReloadAndClearsOnResizeOrRemoval(GameTestHelper context) {
        var world=context.getLevel();
        var base=context.absolutePos(new BlockPos(4,12,4));
        BlockPos owner=new BlockPos((base.getX()>>4)*16+16,base.getY(),base.getZ());
        var finial=(FinialBlock)BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon","bronze_sphaira_finial"));
        for(var profile:new FinialSupport.Profile[]{FinialSupport.Profile.COPING_SHALLOW_NARROW_RIGHT,
                FinialSupport.Profile.COPING_STEEP_UPPER_OFFSET}) {
            var large=finial.defaultBlockState().setValue(TwoSizeDecorBlock.SIZE,TwoSizeDecorBlock.Size.LARGE)
                    .setValue(FinialBlock.SUPPORT,profile).setValue(FinialBlock.FACING,Direction.EAST);
            world.setBlock(owner,large,Block.UPDATE_CLIENTS);
            var largeShape=large.getShape(world,owner);
            var smallShape=large.setValue(TwoSizeDecorBlock.SIZE,TwoSizeDecorBlock.Size.SMALL).getShape(world,owner);
            Vec3 through=null;
            findSurface: for (var box:largeShape.toAabbs()) for (double fx:new double[]{.01,.5,.99})
                for (double fy:new double[]{.01,.5,.99}) {
                    var sample=Vec3.atLowerCornerOf(owner).add(box.minX+(box.maxX-box.minX)*fx,
                            box.minY+(box.maxY-box.minY)*fy,box.getCenter().z);
                    var sampleCell=BlockPos.containing(sample);
                    if (Math.abs(sampleCell.getX()-owner.getX())<2 && owner.getY()-sampleCell.getY()<3) continue;
                    var from=sample.add(0,0,-2);
                    var to=sample.add(0,0,2);
                    if (largeShape.clip(from,to,owner)!=null && smallShape.clip(from,to,owner)==null) {
                        through=sample;
                        break findSurface;
                    }
                }
            context.assertTrue(through!=null,"Large finial needs a real cross-cell silhouette beyond the old lookup radius "+profile);
            Vec3 start=through.add(0,0,-2),end=through.add(0,0,2);
            BlockPos cell=BlockPos.containing(through);
            world.setBlock(cell,Blocks.AIR.defaultBlockState(),Block.UPDATE_CLIENTS);
            context.assertTrue(!cell.equals(owner) && (Math.abs(cell.getX()-owner.getX())>=2
                    || owner.getY()-cell.getY()>=3),"Probe must reach past the old fixed neighbour-search envelope");
            assertIndexedHit(context,world,start,end,cell,owner,true);
            int ownerX=owner.getX()>>4,ownerZ=owner.getZ()>>4;
            FinialRaycast.forgetChunk(world,ownerX-1,ownerZ);
            assertIndexedHit(context,world,start,end,cell,owner,true);
            FinialRaycast.forgetChunk(world,ownerX,ownerZ);
            assertIndexedHit(context,world,start,end,cell,owner,false);
            FinialRaycast.loadChunk(world,world.getChunkAt(owner));
            assertIndexedHit(context,world,start,end,cell,owner,true);
            // Direct chunk mutation is the same mixed-in return path used by client packet updates.
            world.getChunkAt(owner).setBlockState(owner,large.setValue(TwoSizeDecorBlock.SIZE,TwoSizeDecorBlock.Size.SMALL),false);
            assertIndexedHit(context,world,start,end,cell,owner,false);
            world.getChunkAt(owner).setBlockState(owner,large,false);
            assertIndexedHit(context,world,start,end,cell,owner,true);
            world.removeBlock(owner,false);
            assertIndexedHit(context,world,start,end,cell,owner,false);
        }
        context.succeed();
    }

    private static void assertIndexedHit(GameTestHelper context,ServerLevel world,Vec3 start,Vec3 end,
                                         BlockPos cell,BlockPos owner,boolean expected) {
        var hit=world.clipWithInteractionOverride(start,end,cell,Shapes.empty(),world.getBlockState(cell));
        context.assertTrue((hit!=null && hit.getBlockPos().equals(owner))==expected,
                "Indexed AIR raycast differs after placement/resize/removal/chunk lifecycle at "+cell);
    }
    private static int particleCount(net.minecraft.world.phys.shapes.VoxelShape shape) {
        int total=0;
        for(var box:shape.toAabbs()) {
            int x=Math.max(2,(int)Math.ceil(Math.min(1,box.maxX-box.minX)/.25)),
                    y=Math.max(2,(int)Math.ceil(Math.min(1,box.maxY-box.minY)/.25)),
                    z=Math.max(2,(int)Math.ceil(Math.min(1,box.maxZ-box.minZ)/.25));
            total+=x*y*z;
        }
        return total;
    }
}
