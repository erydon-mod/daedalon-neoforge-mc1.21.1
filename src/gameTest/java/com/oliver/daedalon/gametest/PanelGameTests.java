package com.oliver.daedalon.gametest;

import com.oliver.daedalon.block.PanelBlock;
import com.oliver.daedalon.registry.ModBlocks;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import java.util.EnumMap;

public final class PanelGameTests {
    private static double sourceDepth(PanelBlock.Style style) {
        return switch(style) {
            case GOTHIC -> .0902173;
            case CORINTHIAN -> .0874;
            case BYZANTINE -> .075;
            case GEORGIAN -> .055;
            case RENAISSANCE -> .0885;
        };
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void everyFinishHasThreeSquareSizesAndFlushBacking(GameTestHelper context) {
        var panels=ModBlocks.blocks().stream().filter(b->b instanceof PanelBlock).toList();
        context.assertTrue(panels.size()==PanelBlock.Style.values().length*58,"Expected one dual-purpose panel per style and finish");
        for (var style:PanelBlock.Style.values()) {
            context.assertTrue(panels.stream().filter(block->((PanelBlock)block).style()==style).count()==58,
                    "Missing finishes for panel style "+style);
        }
        var representatives=new EnumMap<PanelBlock.Style,PanelBlock>(PanelBlock.Style.class);
        for (var block:panels) {
            var panel=(PanelBlock)block;
            representatives.putIfAbsent(panel.style(),panel);
        }
        var pos=context.absolutePos(new BlockPos(2,3,2));
        for (Block block:panels) for (var state:block.getStateDefinition().getPossibleStates()) {
            var panel=(PanelBlock)block;
            var shape=state.getShape(context.getLevel(),pos);
            var representative=representatives.get(panel.style()).defaultBlockState()
                    .setValue(PanelBlock.SIZE,state.getValue(PanelBlock.SIZE)).setValue(PanelBlock.CEILING,state.getValue(PanelBlock.CEILING))
                    .setValue(PanelBlock.FACING,state.getValue(PanelBlock.FACING));
            context.assertTrue(shape==representative.getShape(context.getLevel(),pos),
                    "Panel collision profile was allocated per material instead of per style");
            var bounds=shape.bounds();
            double size=state.getValue(PanelBlock.SIZE).metres;
            var normal=state.getValue(PanelBlock.CEILING)?Direction.DOWN:state.getValue(PanelBlock.FACING);
            context.assertTrue(panel.transform(state).direction(Direction.SOUTH)==normal,"Carving faces into its support");
            for (var axis:Direction.Axis.values()) {
                Direction.Axis heightAxis = panel.transform(state).direction(Direction.UP).getAxis();
                double original = axis == normal.getAxis() ? sourceDepth(panel.style())
                        : axis == heightAxis && panel.style() == PanelBlock.Style.RENAISSANCE ? .9901066 : 1;
                double expected=original*size;
                context.assertTrue(Math.abs((bounds.max(axis)-bounds.min(axis))-expected)<1e-6,"Wrong panel dimensions");
                if (axis!=normal.getAxis())
                    context.assertTrue(Math.abs((bounds.min(axis)+bounds.max(axis))/2-.5)<1e-6,"Resizing moved the panel centre");
            }
            double back=normal.getAxisDirection()==Direction.AxisDirection.POSITIVE?bounds.min(normal.getAxis()):bounds.max(normal.getAxis());
            context.assertTrue(Math.abs(back-(normal.getAxisDirection()==Direction.AxisDirection.POSITIVE?0:1))<1e-6,"Panel floats away from its supporting plane");
            context.assertTrue(bounds.equals(state.getCollisionShape(context.getLevel(),pos).bounds()),"Collision differs from the cached panel shape");
        }
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void wallClicksFollowTheSurfaceAndCeilingsFaceDown(GameTestHelper context) {
        var world=context.getLevel();var player=context.makeMockServerPlayerInLevel();
        var support=context.absolutePos(new BlockPos(4,4,4));
        world.setBlock(support,Blocks.STONE.defaultBlockState(),Block.UPDATE_ALL);
        for (var style:PanelBlock.Style.values())
            for (Block block:ModBlocks.blocks().stream().filter(b->b instanceof PanelBlock panel && panel.style()==style).limit(2).toList()) {
            var panel=(PanelBlock)block;
            for (Direction side:Direction.values()) {
                if (side==Direction.UP)continue;
                player.setItemInHand(InteractionHand.MAIN_HAND,block.asItem().getDefaultInstance());
                player.setYRot(137);
                var hit=new BlockHitResult(Vec3.atCenterOf(support).add(Vec3.atLowerCornerOf(side.getNormal()).scale(.5)),side,support,false);
                var state=block.getStateForPlacement(new BlockPlaceContext(new UseOnContext(player,InteractionHand.MAIN_HAND,hit)));
                context.assertTrue(state.getValue(PanelBlock.SIZE)==PanelBlock.Size.SMALL,"Placement must start at 1x1");
                context.assertTrue(panel.transform(state).direction(Direction.SOUTH)==(side==Direction.DOWN?Direction.DOWN:side),"Wrong mounted orientation");
                if (side==Direction.DOWN) {
                    for (var size:PanelBlock.Size.values()) {
                        var placed=state.setValue(PanelBlock.SIZE,size);
                        var target=support.below();
                        world.setBlock(target,placed,Block.UPDATE_ALL);
                        var stored=world.getBlockState(target);
                        context.assertTrue(stored.getValue(PanelBlock.CEILING),"Underside placement lost ceiling mount");
                        var bounds=stored.getShape(world,target).bounds();
                        context.assertTrue(Math.abs(bounds.maxY-1)<1e-6,"Ceiling back must meet its support");
                        context.assertTrue(Math.abs(bounds.minY-(1-sourceDepth(panel.style())*size.metres))<1e-6,"Ceiling carving must project down");
                    }
                }
            }
        }
        context.succeed();
    }

    @GameTest(template=FabricGameTest.EMPTY_STRUCTURE)
    public void rotationsAndMirrorsPreserveSizesAndMount(GameTestHelper context) {
        for (Block block:ModBlocks.blocks().stream().filter(b->b instanceof PanelBlock).toList()) {
            for (var original:block.getStateDefinition().getPossibleStates()) {
                var state=original;
                for (int i=0;i<4;i++)state=state.rotate(Rotation.CLOCKWISE_90);
                context.assertTrue(state==original,"Four rotations changed the panel");
                for (var mirror:new Mirror[]{Mirror.LEFT_RIGHT,Mirror.FRONT_BACK})
                    context.assertTrue(original.mirror(mirror).mirror(mirror)==original,"Mirroring lost the panel size or facing");
            }
        }
        context.succeed();
    }
}
