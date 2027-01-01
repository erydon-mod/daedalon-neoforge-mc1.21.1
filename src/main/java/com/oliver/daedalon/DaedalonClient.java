package com.oliver.daedalon;

import com.oliver.daedalon.client.CollectionResourcePackNotice;
import com.oliver.daedalon.client.fountain.FountainParticles;
import com.oliver.daedalon.client.model.EntasisBakedModel;
import com.oliver.daedalon.client.model.obj.ObjGuiIconCache;
import com.oliver.daedalon.client.model.obj.ObjMeshModelLoadingPlugin;
import com.oliver.daedalon.client.model.obj.MonopterosRenderBounds;
import com.oliver.daedalon.block.FinialRaycast;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import com.oliver.daedalon.client.config.DaedalonConfigScreen;
import com.oliver.daedalon.client.glaux.GlauxClient;
import com.oliver.daedalon.options.OptionsClient;
import net.minecraft.core.registries.Registries;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.registries.RegisterEvent;

@Mod(value = Daedalon.MOD_ID, dist = Dist.CLIENT)
public final class DaedalonClient {
    public DaedalonClient(IEventBus bus, ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class,
                (mod, parent) -> new DaedalonConfigScreen(parent));
        bus.addListener(this::register);
    }

    private void register(RegisterEvent event) {
        if (!event.getRegistryKey().equals(Registries.ITEM)) return;
        new OptionsClient().onInitializeClient();
        if (Boolean.getBoolean("daedalon.debug.lanternFlameChecks")) {
            com.oliver.daedalon.client.model.obj.LanternFlameClientChecks.register();
        }
        if (Boolean.getBoolean("daedalon.debug.finialChecks")) {
            com.oliver.daedalon.client.model.obj.FinialRebuildClientChecks.register();
        }
        com.oliver.daedalon.client.FountainParticleOption.register();
        CollectionResourcePackNotice.register();
        ObjGuiIconCache.register();
        ObjMeshModelLoadingPlugin.register();
        EntasisBakedModel.register();
        MonopterosRenderBounds.register();
        ClientChunkEvents.CHUNK_LOAD.register(FinialRaycast::loadChunk);
        ClientChunkEvents.CHUNK_UNLOAD.register(FinialRaycast::unloadChunk);
        ClientPlayConnectionEvents.DISCONNECT.register((handler,client) -> FinialRaycast.clearWorld(client.level));
        FountainParticles.register();
        if (Boolean.getBoolean("daedalon.debug.objLightingChecks")) {
            try {
                Class.forName("com.oliver.daedalon.client.model.obj.ObjTerrainLightingClientProbe")
                        .getMethod("register").invoke(null);
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException("Cannot load the development lighting probe", failure);
            }
        }
        new GlauxClient().onInitializeClient();
    }
}
