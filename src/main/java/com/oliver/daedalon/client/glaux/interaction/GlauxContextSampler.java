package com.oliver.daedalon.client.glaux.interaction;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.oliver.daedalon.client.glaux.dialogue.GlauxDialogueService;
import com.oliver.daedalon.client.texturealias.CollectionResourcePackCompatibility;
import com.oliver.daedalon.compat.FamilyReleaseCompatibility;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.PackType;
import net.minecraft.resources.ResourceLocation;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Observations only: loaded on this client does not imply server/public support. */
final class GlauxContextSampler {
    private static final ResourceLocation MARKER = ResourceLocation.fromNamespaceAndPath("erydon", "erydon_collection_pack.json");
    private final Map<String,String> mods;
    private final String minecraft;
    private volatile List<GlauxDialogueService.Pack> packs = List.of();
    private volatile boolean packsKnown;

    GlauxContextSampler() {
        Map<String,String> observed = new LinkedHashMap<>();
        FabricLoader.getInstance().getAllMods().forEach(container -> observed.put(
                container.getMetadata().getId(), container.getMetadata().getVersion().getFriendlyString()));
        mods = Map.copyOf(observed);
        minecraft = SharedConstants.getCurrentVersion().getName();
    }

    void registerReload() {
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
            @Override public ResourceLocation getFabricId() { return ResourceLocation.fromNamespaceAndPath("daedalon", "glaux_context"); }
            @Override public void onResourceManagerReload(ResourceManager manager) {
                Minecraft.getInstance().execute(() -> {
                    scanPacks(Minecraft.getInstance());
                    GlauxInteraction.invalidateLayout();
                });
            }
        });
    }

    void scanPacks(Minecraft client) {
        if (client.getResourcePackRepository() == null) { packsKnown = false; return; }
        List<GlauxDialogueService.Pack> observed = new ArrayList<>();
        Set<String> enabled = Set.copyOf(client.getResourcePackRepository().getSelectedIds());
        boolean complete = true;
        int expectedFamily = FamilyReleaseCompatibility.currentGeneration("daedalon");
        for (Pack profile : client.getResourcePackRepository().getAvailablePacks()) {
            try (PackResources pack = profile.open()) {
                // openRoot lets us read a marker even when the compatibility wrapper
                // has intentionally disabled that pack's actual render resources.
                IoSupplier<InputStream> supplier = pack.getRootResource("assets", "erydon", "erydon_collection_pack.json");
                if (supplier == null) supplier = pack.getResource(PackType.CLIENT_RESOURCES, MARKER);
                if (supplier == null) continue;
                try (InputStream input = supplier.get()) {
                    byte[] bytes = input.readNBytes(8193);
                    if (bytes.length > 8192) { complete = false; continue; }
                    JsonObject marker = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
                    if (!marker.has("schema") || marker.get("schema").getAsInt() != 1
                            || !marker.has("resolution") || !marker.has("release")
                            || !marker.get("release").getAsString().matches("[0-9]+\\.[0-9]+\\.[0-9]+")) {
                        complete = false; continue;
                    }
                    int resolution = marker.get("resolution").getAsInt();
                    if (resolution != 32 && resolution != 64) { complete = false; continue; }
                    Boolean compatible = marker.has("family_asset_generation") && marker.has("family_compatibility_generation")
                            ? marker.get("family_asset_generation").getAsInt()
                                    == CollectionResourcePackCompatibility.CURRENT_FAMILY_ASSET_GENERATION
                            && marker.get("family_compatibility_generation").getAsInt() == expectedFamily : null;
                    observed.add(new GlauxDialogueService.Pack(resolution, true, enabled.contains(profile.getId()), compatible));
                }
            } catch (Exception ignored) { complete = false; }
        }
        packs = List.copyOf(observed);
        packsKnown = complete;
    }

    GlauxDialogueService.Context sample(Minecraft client) {
        GlauxDialogueService.HeldItem held = new GlauxDialogueService.HeldItem(false, false, "", "", "", "");
        if (client.player != null) {
            ItemStack stack = client.player.getMainHandItem();
            if (stack.isEmpty()) held = new GlauxDialogueService.HeldItem(true, true, "", "", "", "");
            else {
                ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
                held = new GlauxDialogueService.HeldItem(true, false, id.toString(), stack.getHoverName().getString(), id.getNamespace(), family(id.getPath()));
            }
        }
        return new GlauxDialogueService.Context(minecraft, "neoforge", mods, true, packs, packsKnown, held);
    }

    private static String family(String path) {
        String id = path.toLowerCase(Locale.ROOT);
        if (id.equals("glaux")) return "glaux";
        if (id.contains("lantern")) return "lantern";
        if (id.contains("bench") || id.contains("hedra") || id.contains("exedra")) return "bench";
        if (id.contains("panel") || id.contains("coffered")) return "panel";
        if (id.contains("statue") || id.contains("bust")) return "statue";
        if (id.contains("column")) return "column";
        if (id.contains("cornice")) return "cornice";
        if (id.contains("urn") || id.contains("vase")) return "urn";
        if (id.endsWith("book")) return "book";
        return "";
    }
}
