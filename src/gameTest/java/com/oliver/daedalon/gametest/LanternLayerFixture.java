package com.oliver.daedalon.gametest;

import net.fabricmc.api.ModInitializer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import java.util.List;
import java.util.Objects;

/** Optional ERYDON layer collision contracts, registered before registry freeze. */
public final class LanternLayerFixture implements ModInitializer {
    public static Block SOLID,TRANSLUCENT;
    @Override public void onInitialize() {
        SOLID=Registry.register(BuiltInRegistries.BLOCK,ResourceLocation.fromNamespaceAndPath("daedalon_gametest","vertical_layer"),new LayerVerticalBlock());
        TRANSLUCENT=Registry.register(BuiltInRegistries.BLOCK,ResourceLocation.fromNamespaceAndPath("daedalon_gametest","vertical_layer_translucent"),new LayerVerticalTranslucentBlock());
    }
    public static List<Block> blocks() { return List.of(SOLID,TRANSLUCENT); }
    private static class LayerVerticalBlock extends Block {
        LayerVerticalBlock() { super(Properties.ofFullCopy(Blocks.STONE).dynamicShape()); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) { builder.add(BlockStateProperties.HORIZONTAL_FACING,BlockStateProperties.LAYERS); }
        @Override public VoxelShape getCollisionShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext context) {
            // A collision hook such as Conquest's can look up the block at this position.
            Objects.requireNonNull(world, "Vertical layer collision requires a block view");
            double thickness=state.getValue(BlockStateProperties.LAYERS)/8.;
            return switch(state.getValue(BlockStateProperties.HORIZONTAL_FACING)) {
                case NORTH->Shapes.box(0,0,0,1,1,thickness);
                case SOUTH->Shapes.box(0,0,1-thickness,1,1,1);
                case WEST->Shapes.box(0,0,0,thickness,1,1);
                default->Shapes.box(1-thickness,0,0,1,1,1);
            };
        }
        @Override public VoxelShape getShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext context) { return getCollisionShape(state,world,pos,context); }
    }
    private static final class LayerVerticalTranslucentBlock extends LayerVerticalBlock {}
}
