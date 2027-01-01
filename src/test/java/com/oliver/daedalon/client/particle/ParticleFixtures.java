package com.oliver.daedalon.client.particle;

import com.oliver.daedalon.block.FinialBlock;
import com.oliver.daedalon.block.FixedDecorBlock;
import com.oliver.daedalon.block.MonopterosBlock;
import com.oliver.daedalon.block.MonopterosPartBlock;
import com.oliver.daedalon.block.UrnBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.registries.RegisterEvent;

/** Registered only in the JUnit source set, before NeoForge freezes the block registry. */
@EventBusSubscriber(modid = "daedalon", bus = EventBusSubscriber.Bus.MOD)
public final class ParticleFixtures {
    @SubscribeEvent
    public static void register(RegisterEvent event) {
        if (!event.getRegistryKey().equals(Registries.BLOCK)) return;
        for (var urn : UrnBlock.UrnStyle.values()) {
            register("break_budget_probe_urn_" + urn.name().toLowerCase(java.util.Locale.ROOT),
                    new UrnBlock(Block.Properties.ofFullCopy(Blocks.STONE), urn));
        }
        var style = java.util.Arrays.stream(FixedDecorBlock.Style.values())
                .filter(FixedDecorBlock.Style::isFinial).findFirst().orElseThrow();
        register("break_budget_probe_finial", new FinialBlock(Block.Properties.ofFullCopy(Blocks.STONE), style));
        register("hit_particle_probe_monopteros", new MonopterosBlock(Block.Properties.ofFullCopy(Blocks.STONE).dynamicShape()));
        register("landing_probe_part", new MonopterosPartBlock(Block.Properties.ofFullCopy(Blocks.STONE)));
        for (String owner : java.util.List.of("unrelated", "daedalon", "erydon")) {
            fixture(owner, "cube", Shapes.block());
        }
        fixture("daedalon", "empty", Shapes.empty());
        fixture("unrelated", "empty_hit", Shapes.empty());
        VoxelShape fragmented = Shapes.empty();
        for (int i = 0; i < 32; i++) {
            double x = (i % 4) / 4.0, y = (i / 4 % 4) / 4.0, z = (i / 16) / 2.0;
            fragmented = Shapes.or(fragmented, Shapes.box(x, y, z, x + 0.1, y + 0.1, z + 0.1));
        }
        fixture("daedalon", "fragmented", fragmented);
    }

    private static void register(String name, Block block) {
        Registry.register(BuiltInRegistries.BLOCK, ResourceLocation.fromNamespaceAndPath("daedalon", name), block);
    }

    private static void fixture(String namespace, String name, VoxelShape shape) {
        Registry.register(BuiltInRegistries.BLOCK, ResourceLocation.fromNamespaceAndPath(namespace, "break_budget_probe_daedalon_" + name),
                new Block(Block.Properties.ofFullCopy(Blocks.STONE).dynamicShape()) {
                    @Override public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
                        return shape;
                    }
                });
    }
}
