package com.oliver.daedalon.client.particle;

import com.oliver.daedalon.block.MonopterosBlock;
import com.oliver.daedalon.block.MonopterosPartBlock;
import com.oliver.daedalon.block.LandingParticleSurface;
import com.oliver.daedalon.client.model.obj.LandingParticleModelsLaunchChecks;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.particle.TerrainParticle;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;

import java.lang.reflect.Field;

/** Calls the transformed ParticleManager without creating a window, world or graphics context. */
public final class BlockBreakParticlesLaunchChecks {
    private BlockBreakParticlesLaunchChecks() { }

    /** Run after Minecraft bootstrap, using the fixtures registered on the test mod bus. */
    public static void run() throws Exception {
        LandingParticleModelsLaunchChecks.run();
        Field singleton = field(Minecraft.class, "instance");
        Object previous = singleton.get(null);
        try {
            Minecraft client = allocate(Minecraft.class);
            BlockRenderDispatcher renderer = allocate(BlockRenderDispatcher.class);
            field(BlockRenderDispatcher.class, "blockModelShaper").set(renderer, new BlockModelShaper(null) {
                @Override public TextureAtlasSprite getParticleIcon(BlockState state) { return null; }
                // NeoForge refreshes the particle sprite with model data after construction.
                @Override public TextureAtlasSprite getTexture(BlockState state, Level level, BlockPos pos) {
                    return getParticleIcon(state);
                }
            });
            field(Minecraft.class, "blockRenderer").set(client, renderer);
            field(Minecraft.class, "blockColors").set(client, new BlockColors());
            singleton.set(null, client);
            // Pre-launch skips the shader reload that initializes Iris's per-block render layers.
            // Supply the ordinary no-shader map, leaving Iris's real particle mixin installed.
            if (FabricLoader.getInstance().isModLoaded("iris")) {
                Class<?> type = Class.forName("net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings");
                Object settings = type.getField("INSTANCE").get(null);
                if (type.getMethod("getBlockTypeIds").invoke(settings) == null) {
                    type.getMethod("setBlockTypeIds", java.util.Map.class).invoke(settings, java.util.Map.of());
                }
            }
            Counter manager = allocate(Counter.class);
            checkMiningHitParticles(manager);
            require(count(manager, Blocks.STONE.defaultBlockState()) == 64, "Vanilla stone debris changed");
            require(count(manager, fixture("unrelated", "cube", Shapes.block())) == 64,
                    "Other namespaces must retain vanilla debris");
            require(count(manager, fixture("daedalon", "cube", Shapes.block())) == 16,
                    "Own namespace must reach the actual ParticleManager cap");
            int otherExpected = FabricLoader.getInstance().isModLoaded("erydon") ? 16 : 64;
            require(count(manager, fixture("erydon", "cube", Shapes.block())) == otherExpected,
                    "The other mod's independent mixin must compose without double emission");
            require(count(manager, fixture("daedalon", "empty", Shapes.empty())) == 0,
                    "Empty outlines must stay empty");
            require(count(manager, Blocks.AIR.defaultBlockState()) == 0, "Air unexpectedly emitted debris");
            VoxelShape fragmented = Shapes.empty();
            for (int i = 0; i < 32; i++) {
                double x = (i % 4) / 4.0, y = (i / 4 % 4) / 4.0, z = (i / 16) / 2.0;
                fragmented = Shapes.or(fragmented,
                        Shapes.box(x, y, z, x + 0.1, y + 0.1, z + 0.1));
            }
            require(fragmented.toAabbs().size() > 16, "Fragmented regression fixture is trivial");
            require(count(manager, fixture("daedalon", "fragmented", fragmented)) <= 16,
                    "Separate outline boxes multiplied the event budget");
            int urnStates = 0, mostUrnBoxes = 0, largestUrnBurst = 0;
            for (var urnStyle : com.oliver.daedalon.block.UrnBlock.UrnStyle.values()) {
                Block urn = probe("break_budget_probe_urn_" + urnStyle.name().toLowerCase(java.util.Locale.ROOT));
                for (BlockState state : urn.getStateDefinition().getPossibleStates()) {
                    var outline = state.getShape(null, new BlockPos(10, 70, -30));
                    mostUrnBoxes = Math.max(mostUrnBoxes, outline.toAabbs().size());
                    int emitted = count(manager, state);
                    require(emitted > 0 && emitted <= BlockBreakParticleBudget.MAX_PARTICLES,
                            "An actual urn break bypassed the total event budget: " + urnStyle + " / " + state + " / " + emitted);
                    largestUrnBurst = Math.max(largestUrnBurst, emitted);
                    urnStates++;
                }
            }
            require(urnStates == 264, "Cover every actual urn style, size, offset and facing");
            require(mostUrnBoxes > 16, "Actual urn regression must include nontrivial fragmented outlines");
            System.out.println("DAEDALON_URN_BREAK_PARTICLES_OK: " + urnStates + " actual urn states; maxBurst="
                    + largestUrnBurst + "; maxOutlineBoxes=" + mostUrnBoxes + "; same-owner extended/offset break events");
            Block finial = probe("break_budget_probe_finial");
            int states = 0;
            for (BlockState state : finial.getStateDefinition().getPossibleStates()) {
                int emitted = count(manager, state);
                require(emitted > 0 && emitted <= 16, "Finial outline hook bypassed the total event budget: " + state);
                states++;
            }
            System.out.println("DAEDALON_FINIAL_BREAK_PARTICLES_OK: " + states + " states, including fitted and slab supports");
            System.out.println("DAEDALON_BREAK_PARTICLES_OK: actual mixed-in ParticleManager; own blocks <=16; empty=0; vanilla/foreign=64; other mod loaded=" + FabricLoader.getInstance().isModLoaded("erydon"));
        } finally {
            singleton.set(null, previous);
        }
    }

    private static void checkMiningHitParticles(Counter manager) throws Exception {
        BlockPos pos = new BlockPos(10, 70, -30);
        HitWorld world = allocate(HitWorld.class);
        Field particleWorld = field(ParticleEngine.class, "level");
        Object previous = particleWorld.get(manager);
        particleWorld.set(manager, world);
        field(ParticleEngine.class, "random").set(manager, RandomSource.create(17L));
        try {
            Block dome = probe("hit_particle_probe_monopteros");
            var part = (MonopterosPartBlock) probe("landing_probe_part");
            BlockState helper = part.stateForOffset(new BlockPos(1, 0, 0));
            world.state = dome.defaultBlockState();
            require(LandingParticleSurface.resolve(world, pos.east(), helper) == world.state,
                    "Landing on a dome helper must send its visible material");
            world.state = Blocks.STONE.defaultBlockState();
            require(LandingParticleSurface.resolve(world, pos.east(), helper) == helper,
                    "An orphan must not borrow a different block's material");
            require(LandingParticleSurface.resolve(world, pos, world.state) == world.state,
                    "Vanilla stone landing dust changed");
            for (var diameter : MonopterosBlock.Diameter.values()) {
                BlockState anchor = dome.defaultBlockState().setValue(MonopterosBlock.DIAMETER, diameter);
                require(anchor.getShape(world, pos).isEmpty(), "The Monopteros owner cell must remain hollow");
                require(hitCount(manager, world, anchor, pos, Direction.UP) == 0,
                        "The hollow Monopteros owner emitted a mining-hit particle: " + diameter);
            }
            BlockState empty = fixture("unrelated", "empty_hit", Shapes.empty());
            require(hitCount(manager, world, empty, pos, Direction.NORTH) == 0,
                    "An empty outline from another mod must also skip mining-hit particles");
            for (Direction face : Direction.values()) {
                require(hitCount(manager, world, Blocks.STONE.defaultBlockState(), pos, face) == 1,
                        "An ordinary stone hit must still emit one vanilla particle: " + face);
            }
            System.out.println("DAEDALON_EMPTY_HIT_PARTICLES_OK: all three hollow Monopteros owner cells, an empty foreign outline and all six stone faces");
        } finally {
            particleWorld.set(manager, previous);
        }
    }

    private static Block probe(String name) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.fromNamespaceAndPath("daedalon", name)).orElseThrow();
    }

    private static BlockState fixture(String namespace, String name, VoxelShape shape) {
        var key = ResourceLocation.fromNamespaceAndPath(namespace, "break_budget_probe_daedalon_" + name);
        BlockState state = BuiltInRegistries.BLOCK.getOptional(key).orElseThrow().defaultBlockState();
        require(!Shapes.joinIsNotEmpty(state.getShape(null, BlockPos.ZERO), shape, net.minecraft.world.phys.shapes.BooleanOp.NOT_SAME),
                "Particle fixture shape changed: " + key);
        return state;
    }

    private static int count(Counter manager, BlockState state) {
        manager.count = 0;
        manager.destroy(new BlockPos(10, 70, -30), state);
        return manager.count;
    }

    private static int hitCount(Counter manager, HitWorld world, BlockState state, BlockPos pos, Direction face) {
        world.state = state;
        manager.count = 0;
        manager.crack(pos, face);
        return manager.count;
    }

    private static void require(boolean value, String message) { if (!value) throw new AssertionError(message); }
    private static Field field(Class<?> type, String name) throws Exception {
        Field field = type.getDeclaredField(name); field.setAccessible(true); return field;
    }
    private static <T> T allocate(Class<T> type) throws Exception {
        Field field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe"); field.setAccessible(true);
        return type.cast(((sun.misc.Unsafe) field.get(null)).allocateInstance(type));
    }
    private static final class HitWorld extends ClientLevel {
        private BlockState state;
        private HitWorld() { super(null, null, null, null, 0, 0, null, null, false, 0L); }
        @Override public BlockState getBlockState(BlockPos pos) { return state; }
    }

    private static final class Counter extends ParticleEngine {
        int count;
        private Counter() { super(null, null); }
        @Override public void add(Particle particle) {
            require(particle instanceof TerrainParticle, "Break effect changed particle type");
            count++;
        }
    }
}
