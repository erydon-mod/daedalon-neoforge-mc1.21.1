package com.oliver.daedalon.client.model;

import com.oliver.daedalon.Daedalon;
import com.oliver.daedalon.block.EntasisColumnBlock;
import com.oliver.daedalon.block.EntasisProfile;
import com.oliver.daedalon.client.model.obj.DecorSurfaceLighting;
import com.oliver.daedalon.client.model.obj.ObjMeshModelLoadingPlugin;
import com.oliver.daedalon.client.model.obj.ShaderTerrainNormalBridge;
import com.oliver.daedalon.registry.DecorMaterial;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.renderer.v1.RendererAccess;
import net.fabricmc.fabric.api.renderer.v1.mesh.Mesh;
import net.fabricmc.fabric.api.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.renderer.v1.model.FabricBakedModel;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.client.resources.model.Material;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.Supplier;

public final class EntasisBakedModel implements BakedModel, FabricBakedModel {
    private static final int ITEM_SLICE = EntasisProfile.slice(1, 0);
    private static final int VARIANTS = 2 * (EntasisProfile.MAX_SLICE + 1);
    private static final int NORMAL_TAG = ShaderTerrainNormalBridge.encodeObjTag(0);
    private static final int REPEAT = 6;
    private static final int SHEET_COLUMNS = 2 * REPEAT;
    private static final int WHITE = 0xFFFFFFFF;

    private final BakedModel metadata;
    private final ModelCache cache;

    private EntasisBakedModel(BakedModel metadata, ModelCache cache) {
        this.metadata = metadata;
        this.cache = cache;
    }

    public static void register() {
        ModelLoadingPlugin.register(plugin -> {
            var variants = new AtomicReferenceArray<Variant>(VARIANTS);
            var textures = new HashMap<String, Material>();
            var caches = new HashMap<Material, ModelCache>();
            for (DecorMaterial material : DecorMaterial.values()) {
                addTexture(textures, material.id(), false);
                addTexture(textures, material.id(), true);
            }
            plugin.modifyModelAfterBake().register((model, context) -> {
                ModelResourceLocation id = context.topLevelId();
                if (id == null || !id.id().getNamespace().equals(Daedalon.MOD_ID)) return model;
                Material texture = textures.get(id.id().getPath());
                if (texture == null) return model;
                var cache = caches.computeIfAbsent(texture, sprite -> new ModelCache(context.textureGetter().apply(sprite), variants));
                return new EntasisBakedModel(model, cache);
            });
        });
    }

    private static void addTexture(Map<String, Material> textures, String material, boolean aged) {
        String finish = aged ? "_aged" : "";
        String path = material + finish + "_entasis_column";
        if (!(BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath(Daedalon.MOD_ID, path)) instanceof EntasisColumnBlock)) return;
        var texture = ResourceLocation.fromNamespaceAndPath(Daedalon.MOD_ID, "block/" + ObjMeshModelLoadingPlugin.SPARTAN_BLOCK_PREFIX + material + finish);
        textures.put(path, new Material(InventoryMenu.BLOCK_ATLAS, texture));
    }

    @Override
    public boolean isVanillaAdapter() {
        return false;
    }

    @Override
    public void emitBlockQuads(BlockAndTintGetter world, BlockState state, BlockPos pos, Supplier<RandomSource> random,
                               RenderContext context) {
        Variant variant = cache.variant(state.getValue(EntasisColumnBlock.SLICE), state.getValue(EntasisColumnBlock.BASE));
        if (world == null) {
            cache.emit(variant, 0, 0, context);
            return;
        }
        int column = Math.floorMod(pos.getX() + pos.getZ(), REPEAT);
        int row = Math.floorMod(-pos.getY(), REPEAT);
        try (var lighting = DecorSurfaceLighting.acquire(world, pos)) {
            context.pushTransform(lighting);
            try {
                cache.emit(variant, column, row, context);
            } finally {
                context.popTransform();
            }
        }
    }

    @Override
    public void emitItemQuads(ItemStack stack, Supplier<RandomSource> random, RenderContext context) {
        cache.emit(cache.variant(ITEM_SLICE, true), 0, 0, context);
    }

    @Override
    public List<BakedQuad> getQuads(BlockState state, Direction face, RandomSource random) {
        if (face != null) return List.of();
        return state == null ? cache.vanilla(ITEM_SLICE, true)
                : cache.vanilla(state.getValue(EntasisColumnBlock.SLICE), state.getValue(EntasisColumnBlock.BASE));
    }

    @Override public boolean useAmbientOcclusion() { return false; }
    @Override public boolean isGui3d() { return true; }
    @Override public boolean usesBlockLight() { return metadata.usesBlockLight(); }
    @Override public boolean isCustomRenderer() { return false; }
    @Override public TextureAtlasSprite getParticleIcon() { return metadata.getParticleIcon(); }
    @Override public ItemTransforms getTransforms() { return metadata.getTransforms(); }
    @Override public ItemOverrides getOverrides() { return metadata.getOverrides(); }

    /** Shares geometry across materials and binds the atlas sprite for each finish. */
    private static final class ModelCache {
        private final TextureAtlasSprite sprite;
        private final AtomicReferenceArray<Variant> variants;
        private final AtomicReferenceArray<List<BakedQuad>> vanilla = new AtomicReferenceArray<>(VARIANTS);
        private final RenderContext.QuadTransform[][] textures = new RenderContext.QuadTransform[REPEAT][REPEAT];

        private ModelCache(TextureAtlasSprite sprite, AtomicReferenceArray<Variant> variants) {
            this.sprite = sprite;
            this.variants = variants;
            float minU = sprite.getU0();
            float minV = sprite.getV0();
            float uScale = (sprite.getU1() - minU) / SHEET_COLUMNS;
            float vScale = (sprite.getV1() - minV) / REPEAT;
            for (int column = 0; column < REPEAT; column++) {
                for (int row = 0; row < REPEAT; row++) {
                    float uOffset = column;
                    float vOffset = row;
                    textures[column][row] = quad -> {
                        for (int vertex = 0; vertex < 4; vertex++) {
                            quad.uv(vertex, minU + (uOffset + quad.u(vertex)) * uScale,
                                    minV + (vOffset + quad.v(vertex)) * vScale);
                        }
                        return true;
                    };
                }
            }
        }

        private Variant variant(int slice, boolean base) {
            int index = variantIndex(slice, base);
            Variant variant = variants.get(index);
            if (variant == null) {
                var created = new Variant(EntasisGeometry.build(slice, base));
                variant = variants.compareAndExchange(index, null, created);
                if (variant == null) variant = created;
            }
            return variant;
        }

        private List<BakedQuad> vanilla(int slice, boolean base) {
            int index = variantIndex(slice, base);
            List<BakedQuad> value = vanilla.get(index);
            if (value == null) {
                var created = variant(slice, base).bakeVanilla(sprite);
                value = vanilla.compareAndExchange(index, null, created);
                if (value == null) value = created;
            }
            return value;
        }

        private static int variantIndex(int slice, boolean base) {
            return slice * 2 + (base ? 1 : 0);
        }

        private void emit(Variant variant, int column, int row, RenderContext context) {
            context.pushTransform(textures[column][row]);
            try {
                variant.mesh().outputTo(context.getEmitter());
            } finally {
                context.popTransform();
            }
        }
    }

    private static float atlasU(TextureAtlasSprite sprite, float u) {
        return sprite.getU0() + u * ((sprite.getU1() - sprite.getU0()) / SHEET_COLUMNS);
    }

    private static float atlasV(TextureAtlasSprite sprite, float v) {
        return sprite.getV0() + v * ((sprite.getV1() - sprite.getV0()) / REPEAT);
    }

    private static final class Variant {
        private final List<EntasisGeometry.Face> geometry;
        private volatile Mesh mesh;

        private Variant(List<EntasisGeometry.Face> geometry) {
            this.geometry = geometry;
        }

        private Mesh mesh() {
            Mesh value = mesh;
            return value == null ? prepareMesh() : value;
        }

        private synchronized Mesh prepareMesh() {
            if (mesh != null) return mesh;
            var builder = RendererAccess.INSTANCE.getRenderer().meshBuilder();
            QuadEmitter quad = builder.getEmitter();
            for (var face : geometry) {
                quad.nominalFace(face.direction()).tag(NORMAL_TAG);
                emitVertex(quad, 0, face.a());
                emitVertex(quad, 1, face.b());
                emitVertex(quad, 2, face.c());
                emitVertex(quad, 3, face.d());
                quad.emit();
            }
            mesh = builder.build();
            return mesh;
        }

        private List<BakedQuad> bakeVanilla(TextureAtlasSprite sprite) {
            var result = new ArrayList<BakedQuad>(geometry.size());
            for (var face : geometry) {
                int[] vertices = new int[32];
                writeVanilla(vertices, 0, face.a(), sprite);
                writeVanilla(vertices, 8, face.b(), sprite);
                writeVanilla(vertices, 16, face.c(), sprite);
                writeVanilla(vertices, 24, face.d(), sprite);
                result.add(new BakedQuad(vertices, -1, face.direction(), sprite, true));
            }
            return List.copyOf(result);
        }

        private static void emitVertex(QuadEmitter quad, int index, EntasisGeometry.Vertex vertex) {
            quad.pos(index, vertex.x(), vertex.y(), vertex.z());
            quad.normal(index, vertex.nx(), vertex.ny(), vertex.nz());
            quad.color(index, WHITE);
            quad.uv(index, vertex.u(), vertex.v());
        }

        private static void writeVanilla(int[] data, int offset, EntasisGeometry.Vertex vertex, TextureAtlasSprite sprite) {
            data[offset] = Float.floatToRawIntBits(vertex.x());
            data[offset + 1] = Float.floatToRawIntBits(vertex.y());
            data[offset + 2] = Float.floatToRawIntBits(vertex.z());
            data[offset + 3] = WHITE;
            data[offset + 4] = Float.floatToRawIntBits(atlasU(sprite, vertex.u()));
            data[offset + 5] = Float.floatToRawIntBits(atlasV(sprite, vertex.v()));
            data[offset + 7] = signedNormal(vertex.nx()) | signedNormal(vertex.ny()) << 8 | signedNormal(vertex.nz()) << 16;
        }

        private static int signedNormal(float component) {
            return Math.round(component * 127) & 0xFF;
        }
    }
}
