package com.oliver.daedalon.client.model.obj;

import com.oliver.daedalon.client.model.obj.ObjMeshModelLoadingPlugin.PreparedModels;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

import static org.junit.jupiter.api.Assertions.*;

final class ObjModelIndexTest {
    private static UnbakedModel model() {
        return (UnbakedModel) Proxy.newProxyInstance(UnbakedModel.class.getClassLoader(),
                new Class<?>[]{UnbakedModel.class}, (proxy, method, args) -> {
                    throw new AssertionError("Resolving a model must not bake it");
                });
    }

    @Test
    void registrationOrderWinsAndEveryAliasSurvivesOutOfOrderPreparation() {
        ResourceLocation plain = ResourceLocation.fromNamespaceAndPath("daedalon", "statue");
        ResourceLocation item = ResourceLocation.fromNamespaceAndPath("daedalon", "item/statue");
        ResourceLocation other = ResourceLocation.fromNamespaceAndPath("daedalon", "mesh/urn");
        UnbakedModel statue = model(), urn = model();
        var aliases = new LinkedHashMap<ResourceLocation, UnbakedModel>();
        aliases.put(item, statue);
        aliases.put(plain, statue);
        var first = new CompletableFuture<PreparedModels>();
        var second = new PreparedModels(List.of(), Map.of(other, urn, item, urn));
        var loading = PreparedModels.collect(List.of(first, CompletableFuture.completedFuture(second)));
        assertFalse(loading.isDone());
        first.complete(new PreparedModels(List.of(), aliases));

        PreparedModels index = loading.join();
        assertSame(statue, index.resolve(plain));
        assertSame(statue, index.resolve(item));
        assertSame(urn, index.resolve(other));
        assertNull(index.resolve(ResourceLocation.fromNamespaceAndPath("minecraft", "statue")));
        assertThrows(UnsupportedOperationException.class, () -> index.byModelId().clear());
        var reloaded = PreparedModels.collect(List.of(CompletableFuture.completedFuture(second))).join();
        assertSame(urn, reloaded.resolve(item));
        assertNull(reloaded.resolve(plain));
    }

    @Test
    void failedFamilyPreventsPublishingAPartialReload() {
        var failure = new IllegalStateException("Missing OBJ");
        var loading = PreparedModels.collect(List.of(
                CompletableFuture.completedFuture(new PreparedModels(List.of(), Map.of())),
                CompletableFuture.failedFuture(failure)));
        assertSame(failure, assertThrows(CompletionException.class, loading::join).getCause());
    }
}
