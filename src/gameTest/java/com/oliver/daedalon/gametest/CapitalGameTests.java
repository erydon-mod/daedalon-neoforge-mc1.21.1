package com.oliver.daedalon.gametest;

import com.oliver.daedalon.block.CapitalBlock;
import com.oliver.daedalon.block.CapitalOrientation;
import com.oliver.daedalon.block.CapitalPartBlock;
import com.oliver.daedalon.block.CapitalTransition;
import com.oliver.daedalon.item.DaedalonDebugProperties;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.Items;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.players.ServerOpListEntry;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.GameType;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import com.mojang.authlib.GameProfile;

public final class CapitalGameTests {
    private static final class WarningPlayer extends ServerPlayer {
        private ItemStack held=ItemStack.EMPTY;
        private boolean sneaking;
        private Component message;
        WarningPlayer(MinecraftServer server,ServerLevel world) {
            super(server, world, new GameProfile(java.util.UUID.randomUUID(), "capital-warning"),
                    net.minecraft.server.level.ClientInformation.createDefault());
        }
        @Override public boolean canUseGameMasterBlocks() { return true; }
        @Override public boolean isShiftKeyDown() { return sneaking; }
        @Override public boolean isSecondaryUseActive() { return false; }
        @Override public ItemStack getItemInHand(InteractionHand hand) { return held==null ? ItemStack.EMPTY : held; }
        @Override public void displayClientMessage(Component message,boolean overlay) { this.message=message; }
        @Override public void sendSystemMessage(Component message,boolean overlay) { this.message=message; }
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 400)
    public void allCapitalStylesCanGrowAroundEveryOccupiedCell(GameTestHelper context) {
        var world=context.getLevel();
        BlockPos anchor=context.absolutePos(new BlockPos(2,2,2));
        var player=new WarningPlayer(world.getServer(),world);
        var stick=Items.DEBUG_STICK.getDefaultInstance();
        TestComponents.put(stick, DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT,"size");
        player.held=stick;
        var hit=new BlockHitResult(Vec3.atCenterOf(anchor),Direction.UP,anchor,false);
        var usage=new UseOnContext(player,InteractionHand.MAIN_HAND,hit);
        int checked=0;
        for(var style:CapitalBlock.Style.values()) {
            var capital=(CapitalBlock)BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("daedalon","aganite_"+style.name().toLowerCase(java.util.Locale.ROOT)+"_capital"));
            for(int y=0;y<2;y++) for(int x=0;x<2;x++) for(int z=0;z<2;z++) {
                if(x+y+z==0) continue;
                world.setBlock(anchor,capital.defaultBlockState(),Block.UPDATE_ALL);
                BlockPos obstruction=anchor.offset(x,y,z);
                world.setBlock(obstruction,Blocks.STONE.defaultBlockState(),Block.UPDATE_ALL);
                player.held=ItemStack.EMPTY; player.sneaking=true; player.message=null;
                context.assertTrue(capital.useItemOn(player.getMainHandItem(), world.getBlockState(anchor),world,anchor,player,InteractionHand.MAIN_HAND,hit).consumesAction(),
                        "A capital must grow beside existing construction");
                context.assertTrue(player.message==null && world.getBlockState(anchor).getValue(CapitalBlock.SIZE)==CapitalBlock.Size.DOUBLE
                        && world.getBlockState(obstruction).is(Blocks.STONE),"Empty-hand growth changed the neighbour or warned");
                player.held=stick; player.sneaking=false; player.message=null;
                Items.DEBUG_STICK.useOn(usage);
                Items.DEBUG_STICK.useOn(usage);
                context.assertTrue(world.getBlockState(anchor).getValue(CapitalBlock.SIZE)==CapitalBlock.Size.DOUBLE
                        && world.getBlockState(obstruction).is(Blocks.STONE), "Stick resize must retain the obstacle");
                for(int py=0;py<2;py++) for(int px=0;px<2;px++) for(int pz=0;pz<2;pz++) {
                    BlockPos part=anchor.offset(px,py,pz);
                    if (!part.equals(anchor) && !part.equals(obstruction))
                        context.assertTrue(com.oliver.daedalon.block.CapitalPartBlock.isOwnedBy(world.getBlockState(part),part,anchor),
                                "Every unobstructed capital cell must retain its owner");
                }
                player.held=ItemStack.EMPTY; player.sneaking=true; player.message=null;
                capital.useItemOn(player.getMainHandItem(), world.getBlockState(anchor),world,anchor,player,InteractionHand.MAIN_HAND,hit);
                context.assertTrue(world.getBlockState(anchor).getValue(CapitalBlock.SIZE)==CapitalBlock.Size.STANDARD
                        && world.getBlockState(obstruction).is(Blocks.STONE) && player.message==null,
                        "Shrinking must preserve construction and remain silent");
                world.removeBlock(obstruction,false);
                world.removeBlock(anchor,false);
                checked++;
            }
        }
        context.assertTrue(checked==42,"Cover every obstructed cell in all six styles");
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 400)
    public void capitalSelectionHidesOffsetsAndRepairsOldEdits(GameTestHelper context) {
        var world=context.getLevel();
        BlockPos anchor=context.absolutePos(new BlockPos(2,2,2));
        var player=context.makeMockServerPlayerInLevel();
        world.getServer().getPlayerList().getOps().add(new ServerOpListEntry(player.getGameProfile(),4,false));
        player.setGameMode(GameType.CREATIVE);
        var stick=Items.DEBUG_STICK.getDefaultInstance();
        player.setItemInHand(InteractionHand.MAIN_HAND,stick);
        int checked=0;
        for (var style:CapitalBlock.Style.values()) {
            var capital=(CapitalBlock)BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("daedalon","aganite_"+style.name().toLowerCase(java.util.Locale.ROOT)+"_capital"));
            for (int y=0;y<2;y++) for (int x=0;x<2;x++) for (int z=0;z<2;z++)
                for (var offset:java.util.List.of(CapitalPartBlock.X,CapitalPartBlock.Y,CapitalPartBlock.Z)) {
                    world.setBlock(anchor,capital.defaultBlockState().setValue(CapitalBlock.SIZE,CapitalBlock.Size.DOUBLE),Block.UPDATE_ALL);
                    BlockPos clicked=anchor.offset(x,y,z);
                    if (x+y+z>0) {
                        BlockState part=world.getBlockState(clicked);
                        world.setBlock(clicked,part.setValue(offset,1-part.getValue(offset)),Block.UPDATE_ALL);
                        context.assertTrue(anchor.equals(CapitalPartBlock.resolveAnchorPos(world,clicked,world.getBlockState(clicked))),"Corrupt offsets must resolve the same capital");
                        context.assertTrue(!world.getBlockState(clicked).getShape(world,clicked).isEmpty(),"A corrupt helper must remain selectable");
                    }
                    TestComponents.put(stick, DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT,offset.getName());
                    TestComponents.debug(stick, "daedalon:capital_part",offset.getName());
                    for (String selected:java.util.List.of("size","capital_orientation","size","capital_orientation","size")) {
                        Items.DEBUG_STICK.canAttackBlock(world.getBlockState(clicked),world,clicked,player);
                        context.assertTrue(selected.equals(TestComponents.data(stick).getString(DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT)),"Left-click selection must expose only Size and Orientation");
                    }
                    var usage=new UseOnContext(player,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(clicked),Direction.UP,clicked,false));
                    Items.DEBUG_STICK.useOn(usage);
                    context.assertTrue(world.getBlockState(anchor).getValue(CapitalBlock.SIZE)==CapitalBlock.Size.STANDARD,"Selection then update must shrink the whole capital");
                    for(int py=0;py<2;py++) for(int px=0;px<2;px++) for(int pz=0;pz<2;pz++)
                        if(px+py+pz>0) context.assertTrue(world.getBlockState(anchor.offset(px,py,pz)).isAir(),"Old corrupt cells must be removed on shrink");
                    var anchorUsage=new UseOnContext(player,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(anchor),Direction.UP,anchor,false));
                    Items.DEBUG_STICK.useOn(anchorUsage);
                    context.assertTrue(world.getBlockState(anchor).getValue(CapitalBlock.SIZE)==CapitalBlock.Size.DOUBLE,"Regrowing must still work after selecting at an outer cell");
                    world.setBlock(anchor,Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL);
                    checked++;
                }
        }
        context.assertTrue(checked==144,"Cover six styles, eight clicked cells and every old offset control");
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void largeCapitalsCycleFromEveryOccupiedCell(GameTestHelper context) {
        var world=context.getLevel();
        BlockPos anchor=context.absolutePos(new BlockPos(2,2,2));
        var player=context.makeMockServerPlayerInLevel();
        world.getServer().getPlayerList().getOps().add(new ServerOpListEntry(player.getGameProfile(),4,false));
        player.setGameMode(GameType.CREATIVE);
        var stick=Items.DEBUG_STICK.getDefaultInstance();
        player.setItemInHand(InteractionHand.MAIN_HAND,stick);
        int checked=0;
        for(var style:CapitalBlock.Style.values()) {
            var capital=(CapitalBlock)BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("daedalon","aganite_"+style.name().toLowerCase(java.util.Locale.ROOT)+"_capital"));
            BlockState large=capital.defaultBlockState().setValue(CapitalBlock.SIZE,CapitalBlock.Size.DOUBLE);
            world.setBlock(anchor,large,Block.UPDATE_ALL);
            for(int y=0;y<2;y++) for(int x=0;x<2;x++) for(int z=0;z<2;z++) {
                BlockPos clicked=anchor.offset(x,y,z);
                var usage=new UseOnContext(player,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(clicked),Direction.UP,clicked,false));
                TestComponents.put(stick, DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT,"capital_orientation");
                Items.DEBUG_STICK.useOn(usage);
                context.assertTrue(capital.orientation(world.getBlockState(anchor))==CapitalOrientation.DIAGONAL,"Every capital cell must edit its anchor orientation");
                player.setShiftKeyDown(true); Items.DEBUG_STICK.useOn(usage); player.setShiftKeyDown(false);
                context.assertTrue(capital.orientation(world.getBlockState(anchor))==CapitalOrientation.STRAIGHT,"Reverse cycle must work from the same cell");
                TestComponents.put(stick, DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT,"size");
                Items.DEBUG_STICK.useOn(usage);
                context.assertTrue(world.getBlockState(anchor).getValue(CapitalBlock.SIZE)==CapitalBlock.Size.STANDARD,"Every capital cell must shrink its anchor");
                for(int py=0;py<2;py++) for(int px=0;px<2;px++) for(int pz=0;pz<2;pz++) {
                    if(px+py+pz>0) context.assertTrue(world.getBlockState(anchor.offset(px,py,pz)).isAir(),"Shrinking must clear every owned cell");
                }
                var anchorUsage=new UseOnContext(player,InteractionHand.MAIN_HAND,new BlockHitResult(Vec3.atCenterOf(anchor),Direction.UP,anchor,false));
                Items.DEBUG_STICK.useOn(anchorUsage);
                context.assertTrue(world.getBlockState(anchor).getValue(CapitalBlock.SIZE)==CapitalBlock.Size.DOUBLE,"Small and large sizes must continue cycling");
                checked++;
            }
            world.setBlock(anchor,Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL);
        }
        context.assertTrue(checked==48,"Cover all eight cells and six capital styles");
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void allCapitalsCyclePersistAndTransform(GameTestHelper context) {
        var world = context.getLevel();
        BlockPos pos = context.absolutePos(new BlockPos(2, 2, 2));
        var player = context.makeMockServerPlayerInLevel();
        world.getServer().getPlayerList().getOps().add(new ServerOpListEntry(player.getGameProfile(), 4, false));
        player.setGameMode(GameType.CREATIVE);
        var stick = Items.DEBUG_STICK.getDefaultInstance();
        player.setItemInHand(InteractionHand.MAIN_HAND, stick);
        var usage = new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false));
        int count = 0;
        for (Block block : BuiltInRegistries.BLOCK) {
            if (!(block instanceof CapitalBlock capital)) continue;
            count++;
            int variants = capital.style() == CapitalBlock.Style.GREEK_IONIC ? 8 : 2;
            context.assertTrue(block.getStateDefinition().getPossibleStates().size() == variants * 2 * CapitalTransition.values().length, "Orientation, size and automatic support are the capital states");
            context.assertTrue(DaedalonDebugProperties.ordered(block.getStateDefinition().getProperties()).size() == 2,
                    "Only size and orientation are player controls");
            BlockState original = block.defaultBlockState();
            context.assertTrue(capital.orientation(original) == CapitalOrientation.STRAIGHT, "Old appearance must be the default");
            context.assertTrue(original.getValue(CapitalBlock.SIZE) == CapitalBlock.Size.STANDARD, "Legacy capitals remain standard size");
            var legacy = new CompoundTag(); legacy.putString("Name", BuiltInRegistries.BLOCK.getKey(block).toString());
            var restoredLegacy = BlockState.CODEC.parse(NbtOps.INSTANCE, legacy).result().orElseThrow();
            context.assertTrue(restoredLegacy == original, "Legacy saves without orientation must remain straight");
            world.setBlock(pos, original, Block.UPDATE_ALL);
            TestComponents.put(stick, DaedalonDebugProperties.REMEMBERED_PROPERTY_NBT, "capital_orientation");
            for (int step = 1; step <= variants; step++) {
                Items.DEBUG_STICK.useOn(usage);
                BlockState current = world.getBlockState(pos);
                context.assertTrue(capital.orientation(current).ordinal() == step % variants, "Debug cycle must advance in 45-degree steps");
                var saved = BlockState.CODEC.encodeStart(NbtOps.INSTANCE, current).result().orElseThrow();
                context.assertTrue(BlockState.CODEC.parse(NbtOps.INSTANCE, saved).result().orElseThrow() == current, "Orientation must survive serialization");
                context.assertTrue(current.getCollisionShape(world, pos) == current.getCollisionShape(world, pos), "Shapes must be cached");
                var rotated = current.rotate(Rotation.CLOCKWISE_90);
                context.assertTrue(capital.orientation(rotated).ordinal() == (step + 2) % variants,
                        "Structure quarter-turns must keep the actual facing");
                context.assertTrue(rotated.rotate(Rotation.COUNTERCLOCKWISE_90) == current, "Tool rotations must round trip");
                context.assertTrue(capital.orientation(current.mirror(Mirror.LEFT_RIGHT)).ordinal() == Math.floorMod(4 - step, variants)
                                && capital.orientation(current.mirror(Mirror.FRONT_BACK)).ordinal() == Math.floorMod(-step, variants),
                        "Structure mirrors must reflect the facing across the selected axis");
                context.assertTrue(world.getBlockEntity(pos) == null, "Capital orientation must not require a block entity");
            }
            player.setShiftKeyDown(true);
            Items.DEBUG_STICK.useOn(usage);
            context.assertTrue(capital.orientation(world.getBlockState(pos)).ordinal() == variants - 1, "Sneaking must reverse the cycle");
            player.setShiftKeyDown(false);
        }
        context.assertTrue(count == 324, "All six capital styles and 54 finishes must be tested");
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void ionicCapitalPlacementFacesPlayerAtBothSizes(GameTestHelper context) {
        var world = context.getLevel();
        BlockPos support = context.absolutePos(new BlockPos(2, 2, 2));
        BlockPos anchor = support.above();
        world.setBlock(support, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        var player = context.makeMockServerPlayerInLevel();
        var capital = (CapitalBlock) BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("daedalon", "aganite_greek_ionic_capital"));
        var hit = new BlockHitResult(Vec3.atBottomCenterOf(anchor), Direction.UP, support, false);
        Direction[] fronts = {Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST};
        CapitalOrientation[] turns = {CapitalOrientation.STRAIGHT, CapitalOrientation.STRAIGHT_90,
                CapitalOrientation.STRAIGHT_180, CapitalOrientation.STRAIGHT_270};
        for (CapitalBlock.Size size : CapitalBlock.Size.values()) {
            player.setShiftKeyDown(size == CapitalBlock.Size.DOUBLE);
            for (int quarter = 0; quarter < turns.length; quarter++) {
                player.setYRot(fronts[quarter].getOpposite().toYRot());
                player.setItemInHand(InteractionHand.MAIN_HAND, capital.asItem().getDefaultInstance());
                var result = capital.asItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
                BlockState placed = world.getBlockState(anchor);
                context.assertTrue(result.consumesAction() && placed.is(capital) && placed.getValue(CapitalBlock.SIZE) == size
                                && capital.orientation(placed) == turns[quarter],
                        "The placed " + size.getSerializedName() + " Ionic capital must face the player at yaw " + player.getYRot());
                world.removeBlock(anchor, false);
            }
        }
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void doubleCapitalOccupiesAndReleasesEightCells(GameTestHelper context) {
        var world = context.getLevel();
        Block block = BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("daedalon", "aganite_tuscan_capital"));
        BlockPos anchor = context.absolutePos(new BlockPos(2, 2, 2));
        BlockState large = block.defaultBlockState().setValue(CapitalBlock.SIZE, CapitalBlock.Size.DOUBLE);
        world.setBlock(anchor, large, Block.UPDATE_ALL);
        for (int y = 0; y < 2; y++) for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) {
            BlockPos cell = anchor.offset(x, y, z);
            context.assertTrue(x == 0 && y == 0 && z == 0
                    ? world.getBlockState(cell).is(block)
                    : world.getBlockState(cell).getBlock() instanceof com.oliver.daedalon.block.CapitalPartBlock,
                    "Double capital must occupy all eight cells");
        }
        world.setBlock(anchor, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        for (int y = 0; y < 2; y++) for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++)
            context.assertTrue(world.getBlockState(anchor.offset(x, y, z)).isAir(), "Removed capital must clear its cells");
        world.setBlock(anchor, block.defaultBlockState(), Block.UPDATE_ALL);
        BlockPos occupied = anchor.offset(1, 0, 0);
        world.setBlock(occupied, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        world.setBlock(anchor, large, Block.UPDATE_ALL);
        context.assertTrue(world.getBlockState(anchor).getValue(CapitalBlock.SIZE) == CapitalBlock.Size.DOUBLE,
                "Direct edits must support Large beside a neighbouring block");
        context.assertTrue(world.getBlockState(occupied).is(Blocks.STONE),
                "Resizing must never replace a neighbouring block");
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void capitalsAlignToEveryQuadrantOfLargeErydonColumn(GameTestHelper context) {
        var world = context.getLevel();
        BlockPos support = context.absolutePos(new BlockPos(2, 2, 2));
        BlockPos anchor = support.above();
        Block capitalBlock = BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("daedalon", "aganite_tuscan_capital"));
        var player = context.makeMockServerPlayerInLevel();
        player.setGameMode(GameType.CREATIVE);
        for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++)
            world.setBlock(support.offset(x, 0, z), LargeColumnFixture.BLOCK.defaultBlockState()
                    .setValue(LargeColumnFixture.X, x).setValue(LargeColumnFixture.Z, z)
                    .setValue(LargeColumnFixture.SECTION, LargeColumnFixture.Section.CAPITAL_UPPER), Block.UPDATE_ALL);

        for (int clickedX = 0; clickedX < 2; clickedX++) for (int clickedZ = 0; clickedZ < 2; clickedZ++) {
            BlockPos clicked = support.offset(clickedX, 0, clickedZ);
            player.setItemInHand(InteractionHand.MAIN_HAND, capitalBlock.asItem().getDefaultInstance());
            var hit = new BlockHitResult(new Vec3(clicked.getX() + 0.5, clicked.getY() + 1, clicked.getZ() + 0.5),
                    Direction.UP, clicked, false);
            capitalBlock.asItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
            BlockState placed = world.getBlockState(anchor);
            context.assertTrue(placed.is(capitalBlock) && placed.getValue(CapitalBlock.SIZE) == CapitalBlock.Size.DOUBLE,
                    "Capital must be double and anchored at the column corner for every clicked quadrant");
            for (int y = 0; y < 2; y++) for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) {
                if (x == 0 && y == 0 && z == 0) continue;
                context.assertTrue(world.getBlockState(anchor.offset(x, y, z)).getBlock() instanceof CapitalPartBlock,
                        "Aligned double capital must reserve the complete two-by-two footprint");
            }
            world.setBlock(anchor, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 400)
    public void squareAndGothicTransitionsCoverEveryCapitalStyleSizeAndFinish(GameTestHelper context) {
        var world = context.getLevel();
        BlockPos anchor = context.absolutePos(new BlockPos(2, 2, 2));
        int checked = 0;
        for (Block block : BuiltInRegistries.BLOCK) {
            if (!(block instanceof CapitalBlock capital)) continue;
            for (CapitalTransition transition : java.util.List.of(CapitalTransition.SQUARE, CapitalTransition.GOTHIC,
                    CapitalTransition.SQUARE_SHAFT, CapitalTransition.GOTHIC_SHAFT)) {
                Block support = transition == CapitalTransition.SQUARE || transition == CapitalTransition.SQUARE_SHAFT
                        ? LargeColumnFixture.SQUARE : LargeColumnFixture.GOTHIC;
                BlockState supportState = support.defaultBlockState();
                if (transition == CapitalTransition.SQUARE_SHAFT || transition == CapitalTransition.GOTHIC_SHAFT)
                    supportState = supportState.setValue(LargeColumnFixture.CAPITAL, LargeColumnFixture.Capital.NONE);
                for (CapitalBlock.Size size : CapitalBlock.Size.values()) {
                    int width = size == CapitalBlock.Size.DOUBLE ? 2 : 1;
                    for (int x = 0; x < width; x++) for (int z = 0; z < width; z++)
                        world.setBlock(anchor.offset(x, -1, z), supportState, Block.UPDATE_ALL);
                    world.setBlock(anchor, capital.defaultBlockState().setValue(CapitalBlock.SIZE, size), Block.UPDATE_ALL);
                    BlockState fitted = world.getBlockState(anchor);
                    context.assertTrue(fitted.getValue(CapitalBlock.SUPPORT) == transition, "Commands and structure-style placements must fit automatically");
                    var encoded = BlockState.CODEC.encodeStart(NbtOps.INSTANCE, fitted).result().orElseThrow();
                    context.assertTrue(BlockState.CODEC.parse(NbtOps.INSTANCE, encoded).result().orElseThrow() == fitted,
                            "Automatic support must survive save/load and structure copies");
                    context.assertTrue(fitted.rotate(Rotation.CLOCKWISE_90).getValue(CapitalBlock.SUPPORT) == transition,
                            "A tool rotation must preserve the automatic support profile");
                    var shape = capital.shapeForCell(fitted, 0, 0, 0);
                    context.assertTrue(shape == capital.shapeForCell(fitted, 0, 0, 0), "Collar shapes must be cached across lookups");
                    double tolerance = width / 32.0;
                    double lo = Double.POSITIVE_INFINITY, hi = Double.NEGATIVE_INFINITY;
                    for (int x=0; x<width; x++) for (int z=0; z<width; z++) {
                        var cell = capital.shapeForCell(fitted, x, 0, z);
                        if (!cell.isEmpty()) {
                            lo = Math.min(lo, x + cell.min(Direction.Axis.X));
                            hi = Math.max(hi, x + cell.max(Direction.Axis.X));
                        }
                    }
                    context.assertTrue(lo <= width * transition.profile(size).minX() + tolerance
                                    && hi >= width * transition.profile(size).maxX() - tolerance,
                            "The occupied cells together must follow the rendered collar footprint");
                    world.setBlock(anchor, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    for (int x = 0; x < width; x++) for (int z = 0; z < width; z++)
                        world.setBlock(anchor.offset(x, -1, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    checked++;
                }
            }
        }
        context.assertTrue(checked == 2592, "Test six capital styles, 54 finishes, two sizes and all head/shaft supports");
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void transitionsRefreshWhenAnySupportCellChangesAndStayOffCircularColumns(GameTestHelper context) {
        var world = context.getLevel();
        BlockPos anchor = context.absolutePos(new BlockPos(2, 2, 2));
        var capital = (CapitalBlock) BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("daedalon", "aganite_tuscan_capital"));
        for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++)
            world.setBlock(anchor.offset(x, -1, z), LargeColumnFixture.SQUARE.defaultBlockState(), Block.UPDATE_ALL);
        world.setBlock(anchor, capital.defaultBlockState().setValue(CapitalBlock.SIZE, CapitalBlock.Size.DOUBLE), Block.UPDATE_ALL);
        for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) {
            BlockPos support = anchor.offset(x, -1, z);
            world.setBlock(support, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
            context.assertTrue(world.getBlockState(anchor).getValue(CapitalBlock.SUPPORT) == CapitalTransition.NONE,
                    "Changing any of four support cells must remove the double collar");
            world.setBlock(support, LargeColumnFixture.SQUARE.defaultBlockState(), Block.UPDATE_ALL);
            context.assertTrue(world.getBlockState(anchor).getValue(CapitalBlock.SUPPORT) == CapitalTransition.SQUARE,
                    "Restoring the support must restore the collar without a tick or re-placement");
        }
        world.setBlock(anchor, capital.defaultBlockState(), Block.UPDATE_ALL);
        context.assertTrue(world.getBlockState(anchor).getValue(CapitalBlock.SUPPORT) == CapitalTransition.SQUARE,
                "Shrinking must keep the standard square collar");
        world.setBlock(anchor.below(), LargeColumnFixture.BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        context.assertTrue(world.getBlockState(anchor).getValue(CapitalBlock.SUPPORT) == CapitalTransition.NONE,
                "Circular columns must retain their original capital rim");
        world.setBlock(anchor.below(), LargeColumnFixture.GOTHIC.defaultBlockState(), Block.UPDATE_ALL);
        context.assertTrue(world.getBlockState(anchor).getValue(CapitalBlock.SUPPORT) == CapitalTransition.GOTHIC,
                "Existing placements must refit from a local downward neighbour update");
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void actualErydonColumnControlsRefitHeadsAndBareShaftsWithoutReplacingTheCapital(GameTestHelper context) {
        if (!hasRealErydon(context)) { context.succeed(); return; }
        var world = context.getLevel();
        BlockPos anchor = context.absolutePos(new BlockPos(3, 4, 3));
        var capital = (CapitalBlock) BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("daedalon", "aganite_tuscan_capital"));
        var player = new WarningPlayer(world.getServer(), world);
        for (String form : java.util.List.of("square", "gothic")) {
            Block column = BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("erydon", "aganite_column_" + form));
            context.assertTrue(!column.defaultBlockState().isAir(), "The real ERYDON column must be installed");
            world.setBlock(anchor.below(2), column.defaultBlockState(), Block.UPDATE_ALL);
            world.setBlock(anchor.below(), column.defaultBlockState(), Block.UPDATE_ALL);
            world.setBlock(anchor, capital.defaultBlockState(), Block.UPDATE_ALL);
            CapitalTransition head = form.equals("square") ? CapitalTransition.SQUARE : CapitalTransition.GOTHIC;
            CapitalTransition shaft = form.equals("square") ? CapitalTransition.SQUARE_SHAFT : CapitalTransition.GOTHIC_SHAFT;
            context.assertTrue(named(world.getBlockState(anchor.below()), "part").equals("capital"), "Real stack must expose its top capital part");
            context.assertTrue(world.getBlockState(anchor).getValue(CapitalBlock.SUPPORT) == head, "Existing native heads must retain the original support value");
            for (int click = 0; click < 3 && !named(world.getBlockState(anchor.below()), "capital").equals("none"); click++) {
                clickColumn(column, world, anchor.below(), player);
            }
            context.assertTrue(named(world.getBlockState(anchor.below()), "capital").equals("none"), "Side clicks must reach the real Capital None option");
            context.assertTrue(world.getBlockState(anchor).is(capital)
                            && world.getBlockState(anchor).getValue(CapitalBlock.SUPPORT) == shaft,
                    "The existing Daedalon capital must refit immediately after the real None control");
            // A stored pillar is bare regardless of its remembered capital choice.
            BlockState pillar = withNamed(world.getBlockState(anchor.below()), "part", "pillar");
            pillar = withNamed(pillar, "capital", "georgian");
            context.assertTrue(com.oliver.daedalon.block.CapitalSupportPlacement.fitted(
                    capital.defaultBlockState(), new SingleSupportView(world, anchor.below(), pillar), anchor)
                    .getValue(CapitalBlock.SUPPORT) == shaft, "A real bare pillar must not be mistaken for its remembered head style");
            clickColumn(column, world, anchor.below(), player);
            context.assertTrue(world.getBlockState(anchor).getValue(CapitalBlock.SUPPORT) == head,
                    "Cycling back to the native head must restore the legacy profile without a tick");
            world.setBlock(anchor, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            world.setBlock(anchor.below(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            world.setBlock(anchor.below(2), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void fittedIonicFollowsOnlyWholeShaftTurns(GameTestHelper context) {
        if (!hasRealErydon(context)) { context.succeed(); return; }
        var capability = net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer("erydon")
                .orElseThrow().getMetadata().getCustomValue("erydon:whole_column_rotation");
        boolean turns = capability != null && capability.getType() == net.fabricmc.loader.api.metadata.CustomValue.CvType.BOOLEAN
                && capability.getAsBoolean();
        var world = context.getLevel();
        BlockPos anchor = context.absolutePos(new BlockPos(3, 4, 3));
        var capital = (CapitalBlock) BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("daedalon", "aganite_greek_ionic_capital"));
        var ready = capital.defaultBlockState().setValue(CapitalBlock.IONIC_ORIENTATION, CapitalOrientation.STRAIGHT_180);
        var player = new WarningPlayer(world.getServer(), world);
        player.sneaking = true;
        for (String form : java.util.List.of("square", "gothic")) {
            Block column = BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("erydon", "aganite_column_" + form));
            var straight = form.equals("square") ? CapitalTransition.SQUARE_SHAFT : CapitalTransition.GOTHIC_SHAFT;
            var diagonal = form.equals("square") ? CapitalTransition.SQUARE_SHAFT_DIAGONAL : CapitalTransition.GOTHIC_SHAFT_DIAGONAL;
            var shaft = withNamed(column.defaultBlockState(), "capital", "none");
            world.setBlock(anchor.below(2), shaft, Block.UPDATE_ALL);
            world.setBlock(anchor.below(), shaft, Block.UPDATE_ALL);
            var bareTop = world.getBlockState(anchor.below());
            for (String flag : java.util.List.of("capital_orientation", "base_orientation")) {
                var legacy = withNamed(bareTop, flag, "diagonal");
                var fitted = com.oliver.daedalon.block.CapitalSupportPlacement.fitted(ready,
                        new SingleSupportView(world, anchor.below(), legacy), anchor);
                context.assertTrue(fitted.getValue(CapitalBlock.SUPPORT) == (turns ? diagonal : straight)
                                && capital.orientation(fitted) == (turns ? CapitalOrientation.DIAGONAL_225 : CapitalOrientation.STRAIGHT_180),
                        "A single saved end flag must follow the installed ERYDON shaft behaviour");
            }
            world.setBlock(anchor, ready, Block.UPDATE_ALL);
            clickColumn(column, world, anchor.below(), player);
            var turned = world.getBlockState(anchor);
            context.assertTrue(turned.getValue(CapitalBlock.SUPPORT) == (turns ? diagonal : straight)
                            && capital.orientation(turned) == (turns ? CapitalOrientation.DIAGONAL_225 : CapitalOrientation.STRAIGHT_180),
                    "Shaft and collar must turn together without losing the Ionic quadrant");
            world.removeBlock(anchor, false);
            world.setBlock(anchor, ready, Block.UPDATE_ALL);
            context.assertTrue(world.getBlockState(anchor) == turned, "Fitting after the turn must give the same join");
            clickColumn(column, world, anchor.below(), player);
            context.assertTrue(world.getBlockState(anchor) == ready.setValue(CapitalBlock.SUPPORT, straight),
                    "Turning back must restore the original carving and straight collar");
            world.removeBlock(anchor, false);
            world.removeBlock(anchor.below(), false);
            world.removeBlock(anchor.below(2), false);
        }
        context.succeed();
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE, timeoutTicks = 200)
    public void actualLargeErydonSupportsRequireFourMatchingProfilesNotOnlyTheSameBlock(GameTestHelper context) {
        if (!hasRealErydon(context)) { context.succeed(); return; }
        var world = context.getLevel();
        BlockPos anchor = context.absolutePos(new BlockPos(3, 4, 3));
        var capital = (CapitalBlock) BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("daedalon", "aganite_tuscan_capital"));
        var player = new WarningPlayer(world.getServer(), world);
        for (String form : java.util.List.of("square", "gothic")) {
            Block column = BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("erydon", "aganite_column_" + form));
            CapitalTransition head = form.equals("square") ? CapitalTransition.SQUARE : CapitalTransition.GOTHIC;
            CapitalTransition shaft = form.equals("square") ? CapitalTransition.SQUARE_SHAFT : CapitalTransition.GOTHIC_SHAFT;
            for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) {
                world.setBlock(anchor.offset(x, -2, z), column.defaultBlockState(), Block.UPDATE_ALL);
                world.setBlock(anchor.offset(x, -1, z), column.defaultBlockState(), Block.UPDATE_ALL);
            }
            world.setBlock(anchor, capital.defaultBlockState().setValue(CapitalBlock.SIZE, CapitalBlock.Size.DOUBLE), Block.UPDATE_ALL);
            context.assertTrue(world.getBlockState(anchor).getValue(CapitalBlock.SUPPORT) == head, "Four native heads must retain their existing large collar");
            int changed = 0;
            for (int x = 1; x >= 0; x--) for (int z = 1; z >= 0; z--) {
                BlockPos support = anchor.offset(x, -1, z);
                for (int click = 0; click < 3 && !named(world.getBlockState(support), "capital").equals("none"); click++)
                    clickColumn(column, world, support, player);
                changed++;
                context.assertTrue(world.getBlockState(anchor).getValue(CapitalBlock.SUPPORT)
                                == (changed == 4 ? shaft : CapitalTransition.NONE),
                        "Every helper must refresh profile agreement when a real supporting column changes");
            }
            for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++)
                context.assertTrue(world.getBlockState(anchor.offset(x, -1, z)).is(column), "Mixed-profile rejection must not rely on different block identities");
            world.setBlock(anchor, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) {
                world.setBlock(anchor.offset(x, -1, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                world.setBlock(anchor.offset(x, -2, z), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
        }
        context.succeed();
    }

    private static void clickColumn(Block column, ServerLevel world, BlockPos pos, WarningPlayer player) {
        world.getBlockState(pos).useItemOn(player.getMainHandItem(), world, player, InteractionHand.MAIN_HAND,
                new BlockHitResult(new Vec3(pos.getX() + 0.5, pos.getY() + 0.8, pos.getZ()), Direction.NORTH, pos, false));
    }

    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void pilasterTracksStructuralFacing(GameTestHelper context) {
        var world = context.getLevel();
        BlockPos pos = context.absolutePos(new BlockPos(2, 2, 2));
        var block = (CapitalBlock) BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("daedalon", "aganite_greek_ionic_capital"));
        var standard = block.defaultBlockState().setValue(block.orientationProperty(), CapitalOrientation.DIAGONAL);
        var fit = CapitalBlock.SUPPORT;
        var face = net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;
        var head = LargeColumnFixture.PILASTER.defaultBlockState().setValue(face, Direction.NORTH);
        var bare = withNamed(head, "capital", "none");
        var north = standard.setValue(fit, CapitalTransition.PILASTER_NORTH);
        java.util.function.Consumer<BlockState> below = s -> world.setBlock(pos.below(), s, Block.UPDATE_ALL);
        java.util.function.Consumer<BlockState> expect = s -> context.assertTrue(world.getBlockState(pos) == s,
                "Expected " + s + ", got " + world.getBlockState(pos));

        below.accept(bare);
        var placer = context.makeMockServerPlayerInLevel();
        placer.setYRot(Direction.EAST.toYRot());
        var placement = new net.minecraft.world.item.context.BlockPlaceContext(placer, InteractionHand.MAIN_HAND, block.asItem().getDefaultInstance(),
                new BlockHitResult(Vec3.atCenterOf(pos.below()).add(0, .5, 0), Direction.UP, pos.below(), false));
        var fittedPlacement = block.defaultBlockState().setValue(block.orientationProperty(), CapitalOrientation.STRAIGHT_90)
                .setValue(fit, CapitalTransition.PILASTER_NORTH);
        context.assertTrue(block.getStateForPlacement(placement) == fittedPlacement,
                "Ordinary placement must fit the pilaster while facing the player");
        world.setBlock(pos, standard.setValue(fit, CapitalTransition.PILASTER_WEST), Block.UPDATE_ALL);
        expect.accept(north);
        context.assertTrue(north.rotate(Rotation.CLOCKWISE_90) == standard.rotate(Rotation.CLOCKWISE_90)
                .setValue(fit, CapitalTransition.PILASTER_EAST), "Rotate the stored outward face");
        context.assertTrue(north.mirror(Mirror.LEFT_RIGHT) == standard.mirror(Mirror.LEFT_RIGHT)
                .setValue(fit, CapitalTransition.PILASTER_SOUTH), "Mirror the stored outward face");

        for (Direction d : Direction.Plane.HORIZONTAL) {
            below.accept(withNamed(head, "part", "pillar").setValue(face, d)); // remembered native head, bare top
            var support = world.getBlockState(pos).getValue(fit);
            context.assertTrue(support.isPilaster() && support.pilasterFacing() == d
                    && support.getSerializedName().equals("pilaster_" + d.getSerializedName()), "Bare pillar facing " + d);
            var box = block.renderedBounds(world.getBlockState(pos));
            boolean flush = switch (d) {
                case NORTH -> box.maxZ == 1;
                case EAST -> box.minX == 0;
                case SOUTH -> box.minZ == 0;
                case WEST -> box.maxX == 1;
                default -> false;
            };
            context.assertTrue(flush && box.minY == 0 && Math.abs(box.maxY-1) < .00003,
                    "Mounted render bounds must stop at the back and retain the top");
            expect.accept(standard.setValue(fit, support));
        }
        below.accept(head);
        expect.accept(standard);
        below.accept(bare);
        expect.accept(north);
        below.accept(Blocks.AIR.defaultBlockState());
        expect.accept(standard);

        below.accept(bare);
        var large = standard.setValue(CapitalBlock.SIZE, CapitalBlock.Size.DOUBLE);
        world.setBlock(pos, large, Block.UPDATE_ALL);
        expect.accept(large); // one pilaster cannot fit a Large capital
        for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++)
            world.setBlock(pos.offset(x, -1, z), bare, Block.UPDATE_ALL);
        expect.accept(large); // Even four identical bare pilasters are not a Large support.
        var corner = pos.offset(1, 0, 1);
        var helper = world.getBlockState(corner);
        world.setBlock(corner.below(), bare.setValue(face, Direction.WEST), Block.UPDATE_ALL);
        expect.accept(large);
        context.assertTrue(CapitalPartBlock.isOwnedBy(helper, corner, pos) && world.getBlockState(corner) == helper,
                "Changing a pilaster below a Large capital must preserve its helpers");
        context.succeed();
    }

    private static boolean hasRealErydon(GameTestHelper context) {
        boolean loaded = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("erydon");
        context.assertTrue(loaded || !Boolean.getBoolean("daedalon.test.requireErydon"),
                "This integration run requires the real ERYDON companion");
        return loaded;
    }

    private static String named(BlockState state, String propertyName) {
        var property = state.getBlock().getStateDefinition().getProperty(propertyName);
        Object value = state.getValues().get(property);
        return value instanceof net.minecraft.util.StringRepresentable named ? named.getSerializedName() : "";
    }

    private static <T extends Comparable<T>> BlockState withNamed(BlockState state, net.minecraft.world.level.block.state.properties.Property<T> property, String value) {
        return state.setValue(property, property.getValue(value).orElseThrow());
    }

    private static BlockState withNamed(BlockState state, String property, String value) {
        return withNamed(state, state.getBlock().getStateDefinition().getProperty(property), value);
    }

    private record SingleSupportView(net.minecraft.world.level.BlockGetter delegate, BlockPos position, BlockState state)
            implements net.minecraft.world.level.BlockGetter {
        @Override public net.minecraft.world.level.block.entity.BlockEntity getBlockEntity(BlockPos pos) { return delegate.getBlockEntity(pos); }
        @Override public BlockState getBlockState(BlockPos pos) { return pos.equals(position) ? state : delegate.getBlockState(pos); }
        @Override public net.minecraft.world.level.material.FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
        @Override public int getHeight() { return delegate.getHeight(); }
        @Override public int getMinBuildHeight() { return delegate.getMinBuildHeight(); }
    }
}
