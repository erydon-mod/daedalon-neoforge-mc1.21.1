package com.oliver.daedalon.gametest;

import com.oliver.daedalon.block.FriezeBlock;
import com.oliver.daedalon.registry.ModBlocks;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

public final class FriezeGameTests {
    private final FriezeBlock.Style style;
    public FriezeGameTests() { this(FriezeBlock.Style.CORINTHIAN); }
    public FriezeGameTests(FriezeBlock.Style style) { this.style=style; }

    private FriezeBlock block() {
        return (FriezeBlock) ModBlocks.blocks().stream().filter(b -> b instanceof FriezeBlock f && f.style()==style).findFirst().orElseThrow();
    }

    private static float yaw(Direction direction) {
        return switch (direction) { case SOUTH -> 0; case WEST -> 90; case NORTH -> 180; case EAST -> 270;
            default -> throw new IllegalArgumentException(); };
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void backgroundShapesNeverWaitForServerChunks(GameTestHelper context) throws Exception {
        var world = context.getLevel();
        // Deliberately outside the loaded test area. The server thread waits for
        // this worker, reproducing the lighting/chunk dependency if it queries
        // the world. A timeout turns that dependency into a bounded test failure.
        var pos = new BlockPos(1_000_000, 80, 1_000_000);
        var frieze = block();
        var states = frieze.getStateDefinition().getPossibleStates().stream()
                .filter(state -> state.getValue(FriezeBlock.MANUAL_CORNER) == FriezeBlock.CornerMode.AUTOMATIC).toList();
        var expected = states.stream().map(state -> frieze.getShape(
                state.setValue(FriezeBlock.MANUAL_CORNER, FriezeBlock.CornerMode.CORNER), world, pos, CollisionContext.empty())).toList();
        boolean safe = CompletableFuture.supplyAsync(() -> {
            for (int i = 0; i < states.size(); i++) {
                var state = states.get(i);
                if (FriezeBlock.refresh(world, pos, state) != state
                        || frieze.getShape(state, world, pos, CollisionContext.empty()) != expected.get(i)
                        || frieze.getCollisionShape(state, world, pos, CollisionContext.empty()) != expected.get(i)) {
                    return false;
                }
            }
            return true;
        }).get(5, TimeUnit.SECONDS);
        context.assertTrue(safe, "Background shapes must preserve every stored join without loading chunks");
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void angledPlacementFinishesStraightWallsAndPreservesTheChosenCorner(GameTestHelper context) {
        var world=context.getLevel(); var player=context.makeMockServerPlayerInLevel();
        var pos=context.absolutePos(new BlockPos(3,2,3));
        for (Direction wall:Direction.Plane.HORIZONTAL) for (boolean left:new boolean[]{true,false}) {
            Direction aimed=left?wall.getClockWise():wall.getCounterClockWise();
            Direction incoming=aimed.getOpposite();
            BlockPos support=pos.relative(wall.getOpposite()), neighbor=pos.relative(incoming);
            for (int i=-1;i<=1;i++) world.setBlock(support.relative(incoming,i),Blocks.STONE.defaultBlockState(),Block.UPDATE_ALL);
            var run=block().defaultBlockState().setValue(FriezeBlock.FACING,wall).setValue(FriezeBlock.PATTERN,2);
            world.setBlock(neighbor,run,Block.UPDATE_ALL);
            player.setYRot(yaw(incoming)+20); // Oblique approach, not an exact cardinal angle.
            player.setItemInHand(InteractionHand.MAIN_HAND,block().asItem().getDefaultInstance());
            var hit=new BlockHitResult(Vec3.atCenterOf(support).add(Vec3.atLowerCornerOf(wall.getNormal()).scale(.5)),wall,support,false);
            var placement=new BlockPlaceContext(new UseOnContext(player,InteractionHand.MAIN_HAND,hit));
            BlockState corner=block().getStateForPlacement(placement);
            context.assertTrue(corner.getValue(FriezeBlock.MANUAL_CORNER) == FriezeBlock.CornerMode.CORNER,"Angle did not select a corner");
            context.assertTrue(corner.getValue(FriezeBlock.FACING)==aimed && corner.getValue(FriezeBlock.PATTERN)==2,"Corner lost the placement direction or run offset");
            context.assertTrue(FriezeBlock.armFacing(corner,1)==wall,"Return did not match the wall run");
            world.setBlock(pos,corner,Block.UPDATE_ALL);
            context.assertTrue(FriezeBlock.connected(world,pos,corner,1),"Corner did not join the existing run");
            context.assertTrue(FriezeBlock.connected(world,neighbor,run,0) || FriezeBlock.connected(world,neighbor,run,1),"Run did not connect back to the corner");
            var bounds=corner.getCollisionShape(world,pos).bounds();
            context.assertTrue(bounds.maxX-bounds.minX<=style.depth()+1e-6 && bounds.maxZ-bounds.minZ<=style.depth()+1e-6,"End return projected a full metre");
            world.setBlock(neighbor,Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL);
            world.setBlock(support,Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL);
            context.assertTrue(FriezeBlock.refresh(world,pos,world.getBlockState(pos))==corner,"Wall or run edits erased the chosen corner");
            var encoded = (CompoundTag) BlockState.CODEC.encodeStart(NbtOps.INSTANCE, corner).result().orElseThrow();
            context.assertTrue(encoded.getCompound("Properties").getString("manual_corner").equals("true"),
                    "Locked corners must keep their legacy saved value");
            context.assertTrue(BlockState.CODEC.parse(NbtOps.INSTANCE, encoded).result().orElseThrow() == corner,
                    "Corner choice did not survive serialization");
            encoded.getCompound("Properties").putString("manual_corner", "false");
            context.assertTrue(BlockState.CODEC.parse(NbtOps.INSTANCE, encoded).result().orElseThrow()
                            == corner.setValue(FriezeBlock.MANUAL_CORNER, FriezeBlock.CornerMode.AUTOMATIC),
                    "Legacy automatic corners must decode with their saved join");
            context.assertTrue(corner.rotate(Rotation.CLOCKWISE_90).getValue(FriezeBlock.MANUAL_CORNER) == FriezeBlock.CornerMode.CORNER,"Rotation lost manual choice");
            context.assertTrue(corner.mirror(Mirror.LEFT_RIGHT).getValue(FriezeBlock.JOIN)==corner.getValue(FriezeBlock.JOIN).mirrored(),"Mirror lost handedness");
            world.setBlock(pos,Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL);
            for (int i=-1;i<=1;i++) world.setBlock(support.relative(incoming,i),Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL);
        }
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void wallSurfacesFormCornersWithoutAnotherFrieze(GameTestHelper context) {
        var world=context.getLevel();
        var pos=context.absolutePos(new BlockPos(3,2,3));
        for (Direction facing:Direction.Plane.HORIZONTAL) for (boolean left:new boolean[]{true,false}) {
            Direction edge=left?facing.getClockWise():facing.getCounterClockWise();
            BlockPos back=pos.relative(facing.getOpposite()), side=pos.relative(edge), diagonal=back.relative(edge);
            BlockState state=block().defaultBlockState().setValue(FriezeBlock.FACING,facing);
            world.setBlock(back,Blocks.STONE.defaultBlockState(),Block.UPDATE_ALL);
            world.setBlock(pos,state,Block.UPDATE_ALL);
            context.assertTrue(world.getBlockState(pos).getValue(FriezeBlock.JOIN)==FriezeBlock.Join.STRAIGHT,"Flat wall must stay flat");
            world.setBlock(side,Blocks.STONE.defaultBlockState(),Block.UPDATE_ALL);
            var inner=left?FriezeBlock.Join.INNER_LEFT:FriezeBlock.Join.INNER_RIGHT;
            context.assertTrue(world.getBlockState(pos).getValue(FriezeBlock.JOIN)==inner,"Wall alone must form an inside corner");
            world.setBlock(side,Blocks.OAK_FENCE.defaultBlockState(),Block.UPDATE_ALL);
            context.assertTrue(world.getBlockState(pos).getValue(FriezeBlock.JOIN)==FriezeBlock.Join.STRAIGHT,"Fence must not act as a full wall");
            world.setBlock(side,Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL);
            world.setBlock(back,Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL);
            world.setBlock(diagonal,Blocks.STONE.defaultBlockState(),Block.UPDATE_ALL);
            var outer=left?FriezeBlock.Join.OUTER_LEFT:FriezeBlock.Join.OUTER_RIGHT;
            context.assertTrue(FriezeBlock.refresh(world,pos,state).getValue(FriezeBlock.JOIN)==outer,"Diagonal wall must form an outside corner");
            var bounds=state.getCollisionShape(world,pos).bounds();
            context.assertTrue((bounds.maxX-bounds.minX)<=style.depth()+1e-6 && (bounds.maxZ-bounds.minZ)<=style.depth()+1e-6,"Collision missed diagonal wall edit");
            world.setBlock(diagonal,Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL);
            context.assertTrue(FriezeBlock.refresh(world,pos,state).getValue(FriezeBlock.JOIN)==FriezeBlock.Join.STRAIGHT,"Removing the diagonal wall must restore the straight shape");
            bounds=state.getCollisionShape(world,pos).bounds();
            context.assertTrue(Math.abs(Math.max((bounds.maxX-bounds.minX),(bounds.maxZ-bounds.minZ))-1)<1e-6,"Collision stayed stuck as a corner");
            world.setBlock(pos,Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL);
        }
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void backingWallPreventsSpuriousTurnAndTwoSideWallsStayFlat(GameTestHelper context) {
        var world=context.getLevel(); var pos=context.absolutePos(new BlockPos(3,2,3));
        for (Direction facing:Direction.Plane.HORIZONTAL) {
            Direction left=facing.getClockWise(),right=left.getOpposite();
            BlockState main=block().defaultBlockState().setValue(FriezeBlock.FACING,facing);
            world.setBlock(pos.relative(facing.getOpposite()),Blocks.STONE.defaultBlockState(),Block.UPDATE_ALL);
            world.setBlock(pos.relative(facing),main.setValue(FriezeBlock.FACING,left),Block.UPDATE_ALL);
            world.setBlock(pos,main,Block.UPDATE_ALL);
            context.assertTrue(world.getBlockState(pos).getValue(FriezeBlock.JOIN)==FriezeBlock.Join.STRAIGHT,"Unrelated frieze in front overrode flat supporting wall");
            world.setBlock(pos.relative(left),Blocks.STONE.defaultBlockState(),Block.UPDATE_ALL);
            world.setBlock(pos.relative(right),Blocks.STONE.defaultBlockState(),Block.UPDATE_ALL);
            context.assertTrue(world.getBlockState(pos).getValue(FriezeBlock.JOIN)==FriezeBlock.Join.STRAIGHT,"Narrow recess arbitrarily chose one side");
            for (Direction d:Direction.Plane.HORIZONTAL) world.setBlock(pos.relative(d),Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL);
            world.setBlock(pos,Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL);
        }
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void anyLengthRunsJoinAndBrokenEndsCloseInEveryFacing(GameTestHelper context) {
        var world=context.getLevel();
        var center=context.absolutePos(new BlockPos(3,2,3));
        for (Direction facing:Direction.Plane.HORIZONTAL) {
            Direction along=facing.getCounterClockWise();
            BlockState state=block().defaultBlockState().setValue(FriezeBlock.FACING,facing);
            // Reverse placement order must not affect the design phase.
            for (int i=2;i>=-2;i--) world.setBlock(center.relative(along,i),state,Block.UPDATE_ALL);
            for (int i=-2;i<=2;i++) {
                BlockPos pos=center.relative(along,i);
                BlockState actual=world.getBlockState(pos);
                context.assertTrue(actual.getValue(FriezeBlock.JOIN)==FriezeBlock.Join.STRAIGHT,"Straight run became a corner");
                context.assertTrue(FriezeBlock.connected(world,pos,actual,0)==(i>-2),"Wrong starting cap");
                context.assertTrue(FriezeBlock.connected(world,pos,actual,1)==(i<2),"Wrong ending cap");
                context.assertTrue(world.getBlockEntity(pos)==null,"Friezes must not allocate block entities");
            }
            world.setBlock(center,Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL);
            context.assertTrue(!FriezeBlock.connected(world,center.relative(along,-1),world.getBlockState(center.relative(along,-1)),1),"Break did not expose left run end");
            context.assertTrue(!FriezeBlock.connected(world,center.relative(along,1),world.getBlockState(center.relative(along,1)),0),"Break did not expose right run end");
            for (int i=-2;i<=2;i++) world.setBlock(center.relative(along,i),Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL);
        }
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void automaticCornersHaveReciprocalConnectionsAndRecoverOnRemoval(GameTestHelper context) {
        var world=context.getLevel();
        var pos=context.absolutePos(new BlockPos(3,2,3));
        for (Direction facing:Direction.Plane.HORIZONTAL) {
            for (FriezeBlock.Join join:FriezeBlock.Join.values()) {
                if (join==FriezeBlock.Join.STRAIGHT) continue;
                boolean inner=join==FriezeBlock.Join.INNER_LEFT || join==FriezeBlock.Join.INNER_RIGHT;
                BlockPos neighbor=pos.relative(inner?facing:facing.getOpposite());
                Direction side=join.left?facing.getCounterClockWise():facing.getClockWise();
                BlockState main=block().defaultBlockState().setValue(FriezeBlock.FACING,facing);
                BlockState other=block().defaultBlockState().setValue(FriezeBlock.FACING,side);
                for (boolean reverse:new boolean[]{false,true}) {
                    world.setBlock(reverse?neighbor:pos,reverse?other:main,Block.UPDATE_ALL);
                    world.setBlock(reverse?pos:neighbor,reverse?main:other,Block.UPDATE_ALL);
                    BlockState actual=world.getBlockState(pos);
                    context.assertTrue(actual.getValue(FriezeBlock.JOIN)==join,"Wrong corner "+facing+" "+join);
                    context.assertTrue(FriezeBlock.connected(world,pos,actual,1),"Corner return did not connect");
                    BlockState neighborState=world.getBlockState(neighbor);
                    context.assertTrue(FriezeBlock.connected(world,neighbor,neighborState,0)
                            || FriezeBlock.connected(world,neighbor,neighborState,1),"Return connection was one sided");
                    world.setBlock(neighbor,Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL);
                    context.assertTrue(world.getBlockState(pos).getValue(FriezeBlock.JOIN)==FriezeBlock.Join.STRAIGHT,"Corner did not recover");
                    world.setBlock(pos,Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL);
                }
            }
        }
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void allFinishesStayOneMetreHighAndPhaseSurvivesNegativeCoordinates(GameTestHelper context) {
        var world=context.getLevel();
        var pos=context.absolutePos(new BlockPos(3,2,3));
        var blocks=ModBlocks.blocks().stream().filter(b -> b instanceof FriezeBlock f && f.style()==style).toList();
        context.assertTrue(blocks.size()==58,"Missing material variants");
        for (var block:blocks) for (var state:block.getStateDefinition().getPossibleStates()) {
            var shape=state.getCollisionShape(world,pos); var bounds=shape.bounds();
            // A cut Corinthian return starts up to 0.0003598m above the reference plane.
            double lowerInset = style == FriezeBlock.Style.CORINTHIAN ? .0003598 : 0;
            context.assertTrue(bounds.minY>=-1e-7 && bounds.minY<=lowerInset+1e-7
                    && bounds.maxY>=.9999964 && bounds.maxY<=1+1e-7,
                    "Carved return must meet its measured one-metre profile");
            context.assertTrue(bounds.minX>=-1e-6 && bounds.maxX<=1+1e-6 && bounds.minZ>=-1e-6 && bounds.maxZ<=1+1e-6,"Geometry must remain within its owner cell");
        }
        for (Direction facing:Direction.Plane.HORIZONTAL) for (int coordinate=-34;coordinate<=34;coordinate++) {
            BlockPos p=new BlockPos(coordinate,0,coordinate);
            Direction along=facing.getCounterClockWise();
            for (int offset=0;offset<3;offset++) {
                int a=style.section(p,facing,offset);
                int b=style.section(p.relative(along),facing,offset);
                context.assertTrue(b==(a+1)%style.sections(),"Broken pattern across zero/chunk boundary");
            }
        }
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void wallAndSideClicksPlaceFacingCorrectlyAndInheritPattern(GameTestHelper context) {
        var world=context.getLevel(); var player=context.makeMockServerPlayerInLevel();
        var pos=context.absolutePos(new BlockPos(3,2,3));
        for (Direction facing:Direction.Plane.HORIZONTAL) {
            player.setYRot(yaw(facing.getOpposite()));
            BlockPos support=pos.relative(facing.getOpposite());
            world.setBlock(support,Blocks.STONE.defaultBlockState(),Block.UPDATE_ALL);
            var stack=block().asItem().getDefaultInstance(); player.setItemInHand(InteractionHand.MAIN_HAND,stack);
            var hit=new BlockHitResult(Vec3.atCenterOf(support).add(Vec3.atLowerCornerOf(facing.getNormal()).scale(.5)),facing,support,false);
            var placement=new BlockPlaceContext(new UseOnContext(player,InteractionHand.MAIN_HAND,hit));
            context.assertTrue(block().getStateForPlacement(placement).getValue(FriezeBlock.FACING)==facing,"Wall click used player direction");
            world.setBlock(pos,block().defaultBlockState().setValue(FriezeBlock.FACING,facing).setValue(FriezeBlock.PATTERN,2),Block.UPDATE_ALL);
            Direction along=facing.getCounterClockWise();
            var sideHit=new BlockHitResult(Vec3.atCenterOf(pos).add(Vec3.atLowerCornerOf(along.getNormal()).scale(.5)),along,pos,false);
            var extension=block().getStateForPlacement(new BlockPlaceContext(new UseOnContext(player,InteractionHand.MAIN_HAND,sideHit)));
            context.assertTrue(extension.getValue(FriezeBlock.FACING)==facing && extension.getValue(FriezeBlock.PATTERN)==2,"Extending a run changed its facing/offset");
            world.setBlock(pos,Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL);
            world.setBlock(support,Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL);
        }
        context.succeed();
    }
}
