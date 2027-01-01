package com.oliver.daedalon.client.model.obj;

import com.oliver.daedalon.Daedalon;
import net.minecraft.world.level.block.state.BlockState;
import com.mojang.blaze3d.platform.TextureUtil;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.ResourceReloadListenerKeys;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.LightTexture;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.item.ItemDisplayContext;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureAtlas;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.PackType;
import net.minecraft.resources.ResourceLocation;
import com.mojang.math.Axis;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executors;

/**
 * Shared flat-icon cache for high-detail OBJ items. A complete family mesh is
 * rasterized once into a shared texture-independent template; each material
 * variant then occupies one small dynamic-atlas cell and renders as one quad.
 * Unavailable OBJ icons use a flat material sprite rather than a full mesh.
 */
public final class ObjGuiIconCache {
    // The image border must not shrink a copied object's measured extent in Axiom.
    public static final float BILLBOARD_SCALE = 1.0F / ObjGuiIconTemplate.FRAME_FILL;
    private static final float UV_EPSILON = 1.0E-5F;
    private static final float[] SRGB_TO_LINEAR = createSrgbToLinearTable();
    private static final int[] LINEAR_TO_SRGB = createLinearToSrgbTable();
    static final int ATLAS_PAGE_SIZE = 2048;
    static final int ICON_GUTTER = 1;
    static final int ICON_CELL_SIZE = ObjGuiIconTemplate.ICON_RESOLUTION + ICON_GUTTER * 2;
    static final int CELLS_PER_ROW = ATLAS_PAGE_SIZE / ICON_CELL_SIZE;
    static final int CELLS_PER_PAGE = CELLS_PER_ROW * CELLS_PER_ROW;
    // 225 cells/page: 24 pages cover the catalogue including the four new panels.
    // GPU storage is allocated only as visited (384 MiB worst case), without CPU page copies.
    static final int MAX_ATLAS_PAGES = 24;
    static final int MAX_CACHED_ICONS = CELLS_PER_PAGE * MAX_ATLAS_PAGES;
    static final int MAX_PENDING_ICONS = 512;
    static final int MAX_UPLOADS_PER_TICK = 16;
    static final long UPLOAD_BUDGET_NANOS = 2_000_000L;

    private static final ResourceLocation RELOAD_ID =
            ResourceLocation.fromNamespaceAndPath(Daedalon.MOD_ID, "obj_gui_icon_cache");
    private static final ObjGuiIconCache INSTANCE = new ObjGuiIconCache();
    private static boolean registered;

    private final Map<ObjMeshBakedModel, IconCell> cells = new IdentityHashMap<>();
    private final Set<ObjMeshBakedModel> failedModels =
            Collections.newSetFromMap(new IdentityHashMap<>());
    private final ObjGuiIconWorkQueue<ObjMeshBakedModel, NativeImage> work =
            new ObjGuiIconWorkQueue<>(Executors.newSingleThreadExecutor(task -> {
                Thread thread = new Thread(task, "Daedalon icon colour worker");
                thread.setDaemon(true);
                return thread;
            }), MAX_PENDING_ICONS);
    private final List<AtlasPage> pages = new ArrayList<>();
    private static final int MAX_PREVIEW_IMAGES = 128;
    private static final float[][] PREVIEW_QUAD = {
            {-.5F,-.5F,0,1},{.5F,-.5F,1,1},{.5F,.5F,1,0},{-.5F,.5F,0,0}
    };
    private final Map<PreviewKey, PreviewImage> previewImages = new LinkedHashMap<>(128, .75F, true);
    private final Map<PreviewTemplateKey, ObjGuiIconTemplate> previewTemplates = new LinkedHashMap<>(8, .75F, true);
    private final Set<PreviewKey> failedPreviews = new java.util.HashSet<>();
    private long nextPreviewGeneration;
    private record PreviewImage(ResourceLocation id, long usedAt) {}
    // Baked model/mesh identity keeps material images and family projections in their resource epoch.
    private record PreviewKey(ObjMeshBakedModel model, LanternPreview assembly) {}
    private record PreviewTemplateKey(net.fabricmc.fabric.api.renderer.v1.mesh.Mesh mesh, LanternPreview assembly) {}
    private ResourceEpoch resources;
    private int nextCellIndex;

    private ObjGuiIconCache() {
    }

    public static synchronized void register() {
        if (registered) {
            return;
        }
        registered = true;
        ClientTickEvents.END_CLIENT_TICK.register(client -> INSTANCE.uploadReadyIcons());
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(
                new SimpleSynchronousResourceReloadListener() {
                    @Override
                    public ResourceLocation getFabricId() {
                        return RELOAD_ID;
                    }

                    @Override
                    public Collection<ResourceLocation> getFabricDependencies() {
                        return List.of(
                                ResourceReloadListenerKeys.TEXTURES,
                                ResourceReloadListenerKeys.MODELS
                        );
                    }

                    @Override
                    public void onResourceManagerReload(ResourceManager manager) {
                        INSTANCE.reload(manager);
                    }
                }
        );
    }

    public static boolean tryRender(ItemStack stack,
                                    ItemDisplayContext renderMode,
                                    boolean leftHanded,
                                    PoseStack matrices,
                                    MultiBufferSource vertexConsumers,
                                    int light,
                                    int overlay,
                                    BakedModel bakedModel) {
        if (!Daedalon.MOD_ID.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace())) {
            return false;
        }
        // Continuity also wraps inventory models for emissive textures. Resolve
        // our shared geometry before classifying the item, otherwise those
        // wrappers bypass the bounded flat-icon path and render the full OBJ.
        bakedModel = ObjMeshBakedModel.unwrapAttachedModel(bakedModel);
        // Cancel before requesting an icon or emitting geometry, including the off hand.
        if (renderMode == ItemDisplayContext.FIRST_PERSON_LEFT_HAND
                || renderMode == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND) {
            return true;
        }
        if (renderMode != ItemDisplayContext.GUI && bakedModel instanceof ObjMeshBakedModel objModel) {
            return renderWorldIcon(stack, renderMode, matrices, vertexConsumers, light, overlay, objModel);
        }
        if (renderMode != ItemDisplayContext.GUI
                || leftHanded
                || overlay != OverlayTexture.NO_OVERLAY
                || stack.hasFoil()
                || !(bakedModel instanceof ObjMeshBakedModel objModel)
                || objModel.guiIconTemplate() == null) {
            return bakedModel instanceof ObjMeshBakedModel objModel
                    && renderWorldIcon(stack, renderMode, matrices, vertexConsumers, light, overlay, objModel);
        }

        IconCell cell = INSTANCE.getOrCreate(objModel);
        if (cell == null) {
            return renderWorldIcon(stack, renderMode, matrices, vertexConsumers, light, overlay, objModel);
        }

        PoseStack.Pose matrixEntry = matrices.last();
        Matrix4f positionMatrix = matrixEntry.pose();
        PoseStack.Pose normalMatrix = matrixEntry;
        VertexConsumer consumer = vertexConsumers.getBuffer(
                RenderType.entityTranslucent(cell.atlasId(), false)
        );
        vertex(consumer, positionMatrix, normalMatrix,
                -0.5F, -0.5F, cell.minU(), cell.maxV(), light, overlay);
        vertex(consumer, positionMatrix, normalMatrix,
                -0.5F, 0.5F, cell.minU(), cell.minV(), light, overlay);
        vertex(consumer, positionMatrix, normalMatrix,
                0.5F, 0.5F, cell.maxU(), cell.minV(), light, overlay);
        vertex(consumer, positionMatrix, normalMatrix,
                0.5F, -0.5F, cell.maxU(), cell.maxV(), light, overlay);
        return true;
    }

    /**
     * Axiom's block-list windows capture an item into another persistent atlas.
     * Queue our normal background icon work before it captures a temporary square.
     * Unsupported models and terminal failures keep their established fallback.
     */
    public static boolean isPendingAxiomPaletteIcon(BlockState state) {
        if (state == null) return false;
        var item = state.getBlock().asItem();
        if (!Daedalon.MOD_ID.equals(BuiltInRegistries.ITEM.getKey(item).getNamespace())) return false;
        BakedModel baked = ObjMeshBakedModel.unwrapAttachedModel(Minecraft.getInstance()
                .getItemRenderer().getModel(item.getDefaultInstance(), null, null, 0));
        if (!(baked instanceof ObjMeshBakedModel model) || model.guiIconTemplate() == null) return false;
        return INSTANCE.isPendingPaletteIcon(model);
    }

    private synchronized boolean isPendingPaletteIcon(ObjMeshBakedModel model) {
        return ObjGuiIconCapturePolicy.shouldWait(cells.containsKey(model),
                failedModels.contains(model) || nextCellIndex >= MAX_CACHED_ICONS,
                () -> getOrCreate(model));
    }

    private static boolean renderWorldIcon(ItemStack stack,
                                           ItemDisplayContext mode,
                                           PoseStack matrices,
                                           MultiBufferSource vertexConsumers,
                                           int light, int overlay,
                                           ObjMeshBakedModel model) {
        IconCell cell = model.guiIconTemplate() == null ? null : INSTANCE.getOrCreate(model);
        if (cell == null) {
            // Resource-pack/cache failures must not bring back an expensive 3D item.
            var sprite = model.getParticleIcon();
            cell = new IconCell(TextureAtlas.LOCATION_BLOCKS,
                    sprite.getU0(), sprite.getV0(), sprite.getU1(), sprite.getV1());
        }
        matrices.pushPose();
        try {
            // Use vanilla flat-item size and offsets, independent of OBJ dimensions.
            switch (mode) {
                case THIRD_PERSON_LEFT_HAND, THIRD_PERSON_RIGHT_HAND -> {
                    matrices.translate(0.0, 3.0 / 16.0, 1.0 / 16.0);
                    // A slight tilt keeps a paper-thin icon visible in a front view.
                    matrices.mulPose(Axis.XP.rotationDegrees(45.0F));
                    matrices.scale(0.55F, 0.55F, 0.55F);
                }
                case GROUND -> {
                    matrices.translate(0.0, 2.0 / 16.0, 0.0);
                    matrices.scale(0.5F, 0.5F, 0.5F);
                }
                case HEAD -> {
                    matrices.translate(0.0, 13.0 / 16.0, 7.0 / 16.0);
                    matrices.mulPose(Axis.YP.rotationDegrees(180.0F));
                }
                case FIXED -> matrices.mulPose(Axis.YP.rotationDegrees(180.0F));
                default -> { }
            }
            VertexConsumer consumer = ItemRenderer.getFoilBuffer(vertexConsumers,
                    RenderType.entityCutout(cell.atlasId()), true, stack.hasFoil());
            PoseStack.Pose entry = matrices.last();
            // Opposite winding and mirrored back UVs keep the picture readable from both sides.
            worldVertex(consumer, entry, -0.5F, -0.5F, cell.minU(), cell.maxV(), 1, light, overlay);
            worldVertex(consumer, entry, 0.5F, -0.5F, cell.maxU(), cell.maxV(), 1, light, overlay);
            worldVertex(consumer, entry, 0.5F, 0.5F, cell.maxU(), cell.minV(), 1, light, overlay);
            worldVertex(consumer, entry, -0.5F, 0.5F, cell.minU(), cell.minV(), 1, light, overlay);
            worldVertex(consumer, entry, 0.5F, -0.5F, cell.minU(), cell.maxV(), -1, light, overlay);
            worldVertex(consumer, entry, -0.5F, -0.5F, cell.maxU(), cell.maxV(), -1, light, overlay);
            worldVertex(consumer, entry, -0.5F, 0.5F, cell.maxU(), cell.minV(), -1, light, overlay);
            worldVertex(consumer, entry, 0.5F, 0.5F, cell.minU(), cell.minV(), -1, light, overlay);
        } finally {
            matrices.popPose();
        }
        return true;
    }

    private static void worldVertex(VertexConsumer consumer, PoseStack.Pose entry,
                                    float x, float y, float u, float v, float normalZ,
                                    int light, int overlay) {
        consumer.addVertex(entry.pose(), x, y, 0.0F)
                .setColor(255, 255, 255, 255).setUv(u, v).setOverlay(overlay).setLight(light)
                .setNormal(entry, 0.0F, 0.0F, normalZ);
    }

    /** One image quad; the caller provides the camera-facing world matrix. */
    public static void renderAxiomPreview(ItemStack stack, PoseStack matrices,
                                          MultiBufferSource.BufferSource consumers, float opacity) {
        renderAxiomPreview(stack, null, matrices, consumers, opacity);
    }

    public static void renderAxiomPreview(ItemStack stack, LanternPreview assembly, PoseStack matrices,
                                          MultiBufferSource.BufferSource consumers, float opacity) {
        if (!Daedalon.MOD_ID.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace())) return;
        BakedModel baked = ObjMeshBakedModel.unwrapAttachedModel(Minecraft.getInstance()
                .getItemRenderer().getModel(stack, null, null, 0));
        if (!(baked instanceof ObjMeshBakedModel model)) return;
        ResourceLocation image = INSTANCE.previewImage(model, assembly, consumers);
        // A pier inventory picture cannot stand in for a wall or a complete hanging assembly.
        if (image == null && assembly != null) return;
        IconCell cell = image == null ? INSTANCE.getOrCreate(model) : new IconCell(image, 0, 0, 1, 1);
        if (cell == null) return;
        VertexConsumer consumer = consumers.getBuffer(RenderType.entityTranslucentEmissive(cell.atlasId()));
        var entry = matrices.last();
        int alpha = Math.round(Math.max(0, Math.min(1, opacity)) * 255);
        for (float[] vertex : PREVIEW_QUAD) consumer.addVertex(entry.pose(), vertex[0], vertex[1], 0)
                .setColor(255,255,255,alpha).setUv(cell.minU() + vertex[2] * (cell.maxU() - cell.minU()),
                        cell.minV() + vertex[3] * (cell.maxV() - cell.minV()))
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT)
                .setNormal(entry,0,0,1);
    }

    private synchronized ResourceLocation previewImage(ObjMeshBakedModel model, LanternPreview assembly,
                                                   MultiBufferSource.BufferSource consumers) {
        PreviewKey key = new PreviewKey(model, assembly);
        long now = System.nanoTime();
        PreviewImage cached = previewImages.get(key);
        if (cached != null) {
            previewImages.put(key, new PreviewImage(cached.id(), now));
            return cached.id();
        }
        if (failedPreviews.contains(key) || now < nextPreviewGeneration) return null;
        var oldest = previewImages.isEmpty() ? null : previewImages.entrySet().iterator().next();
        // Keep images used by the current selection; excess materials use the existing GUI atlas.
        boolean full = previewImages.size() >= MAX_PREVIEW_IMAGES;
        if (full && now - oldest.getValue().usedAt() < 1_000_000_000L) return null;
        nextPreviewGeneration = now + 50_000_000L;
        NativeImage image = null;
        try {
            ObjGuiIconTemplate template = previewTemplates.computeIfAbsent(new PreviewTemplateKey(model.previewMesh(), assembly),
                    ignored -> model.createAxiomPreviewTemplate(assembly));
            if (previewTemplates.size() > 8) previewTemplates.remove(previewTemplates.keySet().iterator().next());
            ResourceEpoch epoch = resourceEpoch();
            List<SourceTexture> materials = new ArrayList<>();
            for (ResourceLocation id : model.materialTextureIds()) materials.add(sourceTexture(epoch, id));
            image = new NativeImage(256, 256, true);
            image.fillRect(0, 0, 256, 256, 0);
            // The projection already supplies its own transparent edge padding.
            renderIcon(model, template, materials, image, -ICON_GUTTER, -ICON_GUTTER);
            DynamicTexture texture = new DynamicTexture(image);
            ResourceLocation id = full ? oldest.getValue().id()
                    : ResourceLocation.fromNamespaceAndPath(Daedalon.MOD_ID, "dynamic/axiom_preview_" + previewImages.size());
            if (full) {
                // Deferred vertices may still reference this slot. Submit them before reusing it.
                consumers.endBatch();
                previewImages.remove(oldest.getKey());
                Minecraft.getInstance().getTextureManager().release(id);
            }
            Minecraft.getInstance().getTextureManager().register(id, texture);
            texture.setFilter(true, false);
            image = null; // Owned by the texture manager until resource reload.
            previewImages.put(key, new PreviewImage(id, now));
            return id;
        } catch (IOException | RuntimeException exception) {
            failedPreviews.add(key);
            Daedalon.LOGGER.warn("Unable to create Axiom decoration preview for {}: {}", model.modelId(), exception.getMessage());
            return null;
        } finally {
            if (image != null) image.close();
        }
    }

    private synchronized IconCell getOrCreate(ObjMeshBakedModel model) {
        IconCell cached = cells.get(model);
        if (cached != null) return cached;
        if (failedModels.contains(model) || nextCellIndex >= MAX_CACHED_ICONS) return null;
        ResourceEpoch epoch = resourceEpoch();
        // Rendering only requests work. No PNG decoding, colour raster or GL upload here.
        // Identity de-duplication also covers the flat fallback's second request.
        work.request(model, () -> generateCell(model, epoch));
        return null;
    }

    private ResourceEpoch resourceEpoch() {
        if (resources == null) resources = new ResourceEpoch(Minecraft.getInstance().getResourceManager());
        return resources;
    }

    private static NativeImage generateCell(ObjMeshBakedModel model, ResourceEpoch epoch) throws IOException {
        List<SourceTexture> materials = new ArrayList<>(model.materialTextureIds().size());
        for (ResourceLocation id : model.materialTextureIds()) materials.add(sourceTexture(epoch, id));
        NativeImage image = new NativeImage(ICON_CELL_SIZE, ICON_CELL_SIZE, true);
        try {
            image.fillRect(0, 0, ICON_CELL_SIZE, ICON_CELL_SIZE, 0);
            renderIcon(model, materials, image, 0, 0);
            return image; // Owned by the queue, then by the upload batch.
        } catch (IOException | RuntimeException exception) {
            image.close();
            throw exception;
        }
    }

    /** Runs between frames on the client thread, never from an item draw. */
    private synchronized void uploadReadyIcons() {
        long started = System.nanoTime();
        int processed = 0;
        while (processed < MAX_UPLOADS_PER_TICK && nextCellIndex < MAX_CACHED_ICONS) {
            int slot = nextCellIndex % CELLS_PER_PAGE;
            int rowRemaining = CELLS_PER_ROW - slot % CELLS_PER_ROW;
            int limit = Math.min(rowRemaining, MAX_UPLOADS_PER_TICK - processed);
            List<ObjGuiIconWorkQueue.Completed<ObjMeshBakedModel, NativeImage>> batch = new ArrayList<>(limit);
            while (batch.size() < limit && processed < MAX_UPLOADS_PER_TICK) {
                if (processed > 0 && System.nanoTime() - started >= UPLOAD_BUDGET_NANOS) break;
                var result = work.poll();
                if (result == null) break;
                processed++;
                if (result.failure() != null) {
                    iconFailed(result.key(), result.failure());
                } else {
                    batch.add(result);
                }
            }
            if (batch.isEmpty()) return;
            try (NativeImage strip = new NativeImage(batch.size() * ICON_CELL_SIZE, ICON_CELL_SIZE, true)) {
                // Each source includes a zero-filled gutter. Merge consecutive cells into one upload.
                for (int index = 0; index < batch.size(); index++) {
                    batch.get(index).value().copyRect(strip, 0, 0, index * ICON_CELL_SIZE, 0,
                            ICON_CELL_SIZE, ICON_CELL_SIZE, false, false);
                }
                AtlasPage page = atlasPage(nextCellIndex / CELLS_PER_PAGE);
                int cellX = slot % CELLS_PER_ROW * ICON_CELL_SIZE;
                int cellY = slot / CELLS_PER_ROW * ICON_CELL_SIZE;
                page.upload(strip, cellX, cellY);
                // Publish only after the GPU contains the pixels. Cells are never recycled.
                for (var result : batch) {
                    IconCell created = iconCell(page.id(), nextCellIndex % CELLS_PER_PAGE);
                    cells.put(result.key(), created);
                    nextCellIndex++;
                }
            } catch (RuntimeException exception) {
                for (var result : batch) iconFailed(result.key(), exception);
            } finally {
                for (var result : batch) result.value().close();
            }
            if (nextCellIndex >= MAX_CACHED_ICONS) {
                work.reset(); // Close any excess completed images instead of retaining them indefinitely.
                return;
            }
            // Soft time limit: a single allocation/upload is indivisible, with a hard cell cap too.
            if (System.nanoTime() - started >= UPLOAD_BUDGET_NANOS) return;
        }
    }

    private void iconFailed(ObjMeshBakedModel model, Exception exception) {
        failedModels.add(model);
        Daedalon.LOGGER.warn(
                "[Daedalon OBJ GUI] Unable to cache full-model icon for {}; using flat material icon fallback: {}",
                model.modelId(), exception.getMessage());
    }

    private static IconCell iconCell(ResourceLocation page, int slot) {
        int x = slot % CELLS_PER_ROW * ICON_CELL_SIZE + ICON_GUTTER;
        int y = slot / CELLS_PER_ROW * ICON_CELL_SIZE + ICON_GUTTER;
        return new IconCell(page, x / (float) ATLAS_PAGE_SIZE, y / (float) ATLAS_PAGE_SIZE,
                (x + ObjGuiIconTemplate.ICON_RESOLUTION) / (float) ATLAS_PAGE_SIZE,
                (y + ObjGuiIconTemplate.ICON_RESOLUTION) / (float) ATLAS_PAGE_SIZE);
    }

    private static SourceTexture sourceTexture(ResourceEpoch epoch, ResourceLocation logicalTextureId)
            throws IOException {
        synchronized (epoch.sourceTextures) {
            SourceTexture cached = epoch.sourceTextures.get(logicalTextureId);
            if (cached != null) return cached;
            SourceTexture loaded = readTexture(epoch.manager, logicalTextureId);
            epoch.sourceTextures.put(logicalTextureId, loaded);
            return loaded;
        }
    }

    static SourceTexture readTexture(ResourceManager manager, ResourceLocation logicalTextureId)
            throws IOException {
        ResourceLocation pngId = textureResourceId(logicalTextureId);
        ResourceLocation metadataId = pngId.withPath(pngId.getPath() + ".mcmeta");
        if (manager.getResource(metadataId).isPresent()) {
            throw new IOException("animated or metadata-backed texture " + logicalTextureId);
        }

        Optional<Resource> resource = manager.getResource(pngId);
        if (resource.isEmpty()) {
            throw new IOException("missing active texture " + pngId);
        }

        // Worker and Axiom can share immutable ABGR pixels. Never retain/close a source
        // NativeImage under another reader, including when a resource reload cancels work.
        try (InputStream input = resource.get().open(); NativeImage image = NativeImage.read(input)) {
            boolean transparentSource = allowsTransparentSource(logicalTextureId);
            int[] pixels = new int[image.getWidth() * image.getHeight()];
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    int pixel = image.getPixelRGBA(x, y);
                    pixels[y * image.getWidth() + x] = transparentSource ? pixel : opaqueTexel(pixel, logicalTextureId);
                }
            }
            return new SourceTexture(image.getWidth(), image.getHeight(), pixels);
        }
    }

    static int opaqueTexel(int pixel, ResourceLocation texture) throws IOException {
        // Laurentium's stone and urn sheets have a handful of 254/255 alpha samples.
        // Round the one-step export error in the icon only. Keep rejecting cutouts.
        if ((pixel >>> 24) < 254) throw new IOException("transparent texture " + texture);
        return pixel | 0xFF000000;
    }

    static boolean allowsTransparentSource(ResourceLocation texture) {
        // Lantern material lists retain panes even when the icon mesh omits them.
        // Flame previews need authored alpha; lead retains its artist's 254/255 edges.
        return LanternGlazing.isGlazingTexture(texture) || LanternGlazing.LEAD_TEXTURE.equals(texture)
                || LanternFlame.isFlameTexture(texture);
    }

    private AtlasPage atlasPage(int pageIndex) {
        while (pages.size() <= pageIndex) {
            int index = pages.size();
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(
                    Daedalon.MOD_ID,
                    "dynamic/obj_gui_icons_" + index
            );
            IconAtlasTexture texture = new IconAtlasTexture();
            texture.setFilter(true, false);
            Minecraft.getInstance().getTextureManager().register(id, texture);
            pages.add(new AtlasPage(id, texture));
            Daedalon.LOGGER.info(
                    "[Daedalon OBJ GUI] allocated bounded icon atlas page {} of {}",
                    index + 1,
                    MAX_ATLAS_PAGES
            );
        }
        return pages.get(pageIndex);
    }

    private static void renderIcon(ObjMeshBakedModel model,
                                   List<SourceTexture> materials,
                                   NativeImage atlas,
                                   int cellX,
                                   int cellY) throws IOException {
        renderIcon(model, model.guiIconTemplate(), materials, atlas, cellX, cellY);
    }

    static void renderIcon(ObjMeshBakedModel model, ObjGuiIconTemplate template,
                                   List<SourceTexture> materials, NativeImage atlas,
                                   int cellX, int cellY) throws IOException {
        // Logical materials, rather than pixel colours, distinguish silver from
        // grey stone and include bronze handles on an otherwise stone model.
        boolean[] metallic = new boolean[materials.size()];
        for (int material = 0; material < metallic.length; material++) {
            metallic[material] = ObjGuiMetalLighting.isMetalTexture(model.materialTextureIds().get(material));
        }
        String path = model.modelId().getPath();
        boolean carving = path.endsWith("_wall_panel") || path.endsWith("_frieze");
        int writtenPixels = 0;
        for (int iconY = 0; iconY < template.resolution(); iconY++) {
            for (int iconX = 0; iconX < template.resolution(); iconX++) {
                long alphaSum = 0L;
                double redPremultiplied = 0.0D;
                double greenPremultiplied = 0.0D;
                double bluePremultiplied = 0.0D;

                for (int sampleY = 0; sampleY < ObjGuiIconTemplate.SUPERSAMPLE; sampleY++) {
                    for (int sampleX = 0; sampleX < ObjGuiIconTemplate.SUPERSAMPLE; sampleX++) {
                        int rasterX = iconX * ObjGuiIconTemplate.SUPERSAMPLE + sampleX;
                        int rasterY = iconY * ObjGuiIconTemplate.SUPERSAMPLE + sampleY;
                        int sampleIndex = rasterY * (template.resolution() * ObjGuiIconTemplate.SUPERSAMPLE) + rasterX;
                        if (!template.isCovered(sampleIndex)) {
                            continue;
                        }

                        int material = template.materialAt(sampleIndex);
                        if (material < 0 || material >= materials.size()) {
                            throw new IOException("GUI raster material tag outside active material list");
                        }
                        int color = materials.get(material).sample(
                                model.guiTextureU(material, template.uAt(sampleIndex)),
                                model.guiTextureV(material, template.vAt(sampleIndex))
                        );
                        int alpha = color >>> 24 & 0xFF;
                        int blue = color >>> 16 & 0xFF;
                        int green = color >>> 8 & 0xFF;
                        int red = color & 0xFF;
                        float shade = template.shadeAt(sampleIndex);
                        alphaSum += alpha;
                        if (metallic[material]) {
                            int reflection = template.reflectionAt(sampleIndex);
                            redPremultiplied += ObjGuiMetalLighting.channel(SRGB_TO_LINEAR[red], reflection, 0, shade) * alpha;
                            greenPremultiplied += ObjGuiMetalLighting.channel(SRGB_TO_LINEAR[green], reflection, 8, shade) * alpha;
                            bluePremultiplied += ObjGuiMetalLighting.channel(SRGB_TO_LINEAR[blue], reflection, 16, shade) * alpha;
                        } else {
                            float highlight = carving
                                    ? ObjGuiMetalLighting.carvingHighlight(template.reflectionAt(sampleIndex), shade)
                                    : 0.0F;
                            shade *= 1.0F - highlight;
                            redPremultiplied += (SRGB_TO_LINEAR[red] * shade + highlight) * alpha;
                            greenPremultiplied += (SRGB_TO_LINEAR[green] * shade + highlight) * alpha;
                            bluePremultiplied += (SRGB_TO_LINEAR[blue] * shade + highlight) * alpha;
                        }
                    }
                }

                if (alphaSum == 0L) {
                    continue;
                }
                int outputAlpha = clampColor(Math.round(
                        alphaSum / (float) (ObjGuiIconTemplate.SUPERSAMPLE
                                * ObjGuiIconTemplate.SUPERSAMPLE)
                ));
                int outputRed = linearToSrgb(redPremultiplied / alphaSum);
                int outputGreen = linearToSrgb(greenPremultiplied / alphaSum);
                int outputBlue = linearToSrgb(bluePremultiplied / alphaSum);
                int output = outputAlpha << 24
                        | outputBlue << 16
                        | outputGreen << 8
                        | outputRed;
                atlas.setPixelRGBA(
                        cellX + ICON_GUTTER + iconX,
                        cellY + ICON_GUTTER + iconY,
                        output
                );
                writtenPixels++;
            }
        }
        if (writtenPixels == 0) {
            throw new IOException("full-model GUI raster produced an empty icon");
        }
    }

    private synchronized void reload(ResourceManager manager) {
        // Cancels queued generations and closes every completed staged image. A running
        // old job owns its immutable source arrays and closes its late image itself.
        work.reset();
        resources = new ResourceEpoch(manager);
        TextureManager textureManager = Minecraft.getInstance().getTextureManager();
        for (AtlasPage page : pages) {
            textureManager.release(page.id());
        }
        pages.clear();
        for (PreviewImage image : previewImages.values()) textureManager.release(image.id());
        nextPreviewGeneration = 0;
        previewImages.clear();
        previewTemplates.clear();
        failedPreviews.clear();
        cells.clear();
        failedModels.clear();
        nextCellIndex = 0;
    }

    private static ResourceLocation textureResourceId(ResourceLocation logicalTextureId) {
        String path = logicalTextureId.getPath();
        if (path.startsWith("textures/") && path.endsWith(".png")) {
            return logicalTextureId;
        }
        return ResourceLocation.fromNamespaceAndPath(
                logicalTextureId.getNamespace(),
                "textures/" + path + ".png"
        );
    }

    private static int clampColor(int component) {
        return Math.max(0, Math.min(255, component));
    }

    private static float[] createSrgbToLinearTable() {
        float[] table = new float[256];
        for (int channel = 0; channel < table.length; channel++) {
            table[channel] = (float) Math.pow(channel / 255.0F, 2.2D);
        }
        return table;
    }

    private static int[] createLinearToSrgbTable() {
        int[] table = new int[65_536];
        for (int index = 0; index < table.length; index++) {
            table[index] = clampColor((int) Math.round(Math.pow(index / (double) (table.length - 1), 1.0D / 2.2D) * 255.0D));
        }
        return table;
    }

    static int linearToSrgb(double linear) {
        int index = (int) Math.round(Math.max(0.0D, Math.min(1.0D, linear)) * (LINEAR_TO_SRGB.length - 1));
        return LINEAR_TO_SRGB[index];
    }

    private static void vertex(VertexConsumer consumer,
                               Matrix4f positionMatrix,
                               PoseStack.Pose normalMatrix,
                               float x,
                               float y,
                               float u,
                               float v,
                               int light,
                               int overlay) {
        consumer.addVertex(positionMatrix, x, y, 0.0F)
                .setColor(255, 255, 255, 255)
                .setUv(u, v)
                .setOverlay(overlay)
                // The atlas already contains deterministic model lighting;
                // full-bright avoids Axiom/REI applying a second dim pass.
                .setLight(LightTexture.FULL_BRIGHT)
                // The cached pixels already contain the model's vanilla
                // two-light shading. An upward quad normal makes the entity
                // shader contribute exactly 1.0 instead of dimming the whole
                // icon a second time (a forward normal contributed only 0.74).
                .setNormal(normalMatrix, 0.0F, 1.0F, 0.0F);
    }

    private record IconCell(ResourceLocation atlasId, float minU, float minV, float maxU, float maxV) {
    }

    private record AtlasPage(ResourceLocation id, IconAtlasTexture texture) {
        private void upload(NativeImage strip, int x, int y) {
            texture.bind();
            // Explicit blur/clamp/mipmap/close flags: the shorter overload's first
            // boolean controls mipmaps, not linear filtering.
            strip.upload(0, x, y, 0, 0, strip.getWidth(), strip.getHeight(), true, false, false, false);
        }
    }

    /** GPU allocation only: cells supply their own fully initialized pixels and gutters. */
    private static final class IconAtlasTexture extends AbstractTexture {
        private IconAtlasTexture() {
            TextureUtil.prepareImage(getId(), ATLAS_PAGE_SIZE, ATLAS_PAGE_SIZE);
        }

        @Override public void setFilter(boolean bilinear, boolean mipmap) {
            // Entity render phases request nearest filtering whenever they bind a
            // texture. These pictures retain linear sampling at every GUI scale.
            super.setFilter(true, false);
        }

        @Override public void load(ResourceManager manager) { }
        @Override public void close() { releaseId(); }
    }

    private static final class ResourceEpoch {
        private final ResourceManager manager;
        private final Map<ResourceLocation, SourceTexture> sourceTextures = new LinkedHashMap<>();

        private ResourceEpoch(ResourceManager manager) { this.manager = manager; }
    }

    record SourceTexture(int width, int height, int[] pixels) {
        int sample(float u, float v) throws IOException {
            if (!Float.isFinite(u) || !Float.isFinite(v)) {
                throw new IOException("non-finite generated GUI UV");
            }
            if (u < -UV_EPSILON || u > 1.0F + UV_EPSILON
                    || v < -UV_EPSILON || v > 1.0F + UV_EPSILON) {
                throw new IOException("GUI UV outside the source texture");
            }
            int x = Math.round(
                    Math.max(0.0F, Math.min(1.0F, u)) * (width - 1)
            );
            int y = Math.round(
                    Math.max(0.0F, Math.min(1.0F, v)) * (height - 1)
            );
            return pixels[y * width + x];
        }
    }
}
