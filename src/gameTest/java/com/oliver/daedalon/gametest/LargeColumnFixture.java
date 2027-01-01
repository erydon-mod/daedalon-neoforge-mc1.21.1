package com.oliver.daedalon.gametest;

import net.fabricmc.api.ModInitializer;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;

/** Test-only ERYDON state shape, allowing the optional integration to run without ERYDON. */
public final class LargeColumnFixture implements ModInitializer {
    public static final IntegerProperty X = IntegerProperty.create("part_x", 0, 1);
    public static final IntegerProperty Z = IntegerProperty.create("part_z", 0, 1);
    public static final EnumProperty<Section> SECTION = EnumProperty.create("section", Section.class);
    public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);
    public static final EnumProperty<Capital> CAPITAL = EnumProperty.create("capital", Capital.class);
    public static Block BLOCK;
    public static Block SQUARE;
    public static Block PILASTER;
    public static Block GOTHIC;

    @Override public void onInitialize() {
        BLOCK = Registry.register(BuiltInRegistries.BLOCK,
                ResourceLocation.fromNamespaceAndPath("erydon", "test_column_circular_double"),
                new Block(BlockBehaviour.Properties.of().strength(1.5F)) {
                    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
                        builder.add(X, Z, SECTION);
                    }
                });
        PILASTER = Registry.register(BuiltInRegistries.BLOCK, ResourceLocation.fromNamespaceAndPath("erydon", "test_column_circular_pilaster"),
                new FixtureColumn() {
                    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
                        super.createBlockStateDefinition(builder);
                        builder.add(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING);
                    }
                });
        SQUARE = Registry.register(BuiltInRegistries.BLOCK, ResourceLocation.fromNamespaceAndPath("erydon", "test_column_square"),
                new FixtureColumn());
        GOTHIC = Registry.register(BuiltInRegistries.BLOCK, ResourceLocation.fromNamespaceAndPath("erydon", "test_column_gothic"),
                new FixtureColumn());
    }

    private static class FixtureColumn extends Block {
        private FixtureColumn() {
            super(BlockBehaviour.Properties.of().strength(1.5F));
            registerDefaultState(defaultBlockState().setValue(PART, Part.CAPITAL).setValue(CAPITAL, Capital.GEORGIAN));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            builder.add(PART, CAPITAL);
        }
    }

    public enum Part implements StringRepresentable {
        CAPITAL, PILLAR;
        @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    public enum Capital implements StringRepresentable {
        GEORGIAN, NONE;
        @Override public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    public enum Section implements StringRepresentable {
        CAPITAL_UPPER("capital_upper"), SHAFT("shaft");
        private final String id;
        Section(String id) { this.id = id; }
        @Override public String getSerializedName() { return id; }
    }
}
