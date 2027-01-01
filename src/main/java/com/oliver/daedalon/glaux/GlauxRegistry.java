package com.oliver.daedalon.glaux;

import net.fabricmc.fabric.api.object.builder.v1.block.FabricBlockSettings;
import com.oliver.daedalon.registry.ModItems;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;

public final class GlauxRegistry {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("daedalon", "glaux");
    public static final GlauxBlock BLOCK = new GlauxBlock(FabricBlockSettings.create()
            .strength(3.0F, 6.0F).sound(SoundType.METAL).noOcclusion()
            .pushReaction(PushReaction.BLOCK));
    public static final BlockItem ITEM = new GlauxItem(BLOCK, new Item.Properties());
    private static BlockEntityType<GlauxBlockEntity> type;
    private GlauxRegistry() { }
    public static synchronized void register() {
        if (type != null) return;
        Registry.register(BuiltInRegistries.BLOCK, ID, BLOCK);
        ModItems.registerBlockItem(ID, ITEM);
        type = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, ID,
                BlockEntityType.Builder.of(GlauxBlockEntity::new, BLOCK).build(null));
    }
    public static BlockEntityType<GlauxBlockEntity> blockEntityType() {
        if (type == null) throw new IllegalStateException("Glaux has not been registered");
        return type;
    }
    public static boolean isGlaux(BlockState state) { return state != null && state.getBlock() == BLOCK; }
    public static BlockPos basePos(BlockGetter world, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        return isGlaux(state) && state.getValue(GlauxBlock.HALF) == DoubleBlockHalf.UPPER ? pos.below() : pos.immutable();
    }
}
