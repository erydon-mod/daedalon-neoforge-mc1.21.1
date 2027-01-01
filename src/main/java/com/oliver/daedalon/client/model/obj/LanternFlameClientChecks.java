package com.oliver.daedalon.client.model.obj;

import com.oliver.daedalon.Daedalon;
import com.oliver.daedalon.block.LanternBlock;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.renderer.v1.Renderer;
import net.fabricmc.fabric.api.renderer.v1.RendererAccess;
import net.fabricmc.fabric.api.renderer.v1.material.BlendMode;
import net.fabricmc.fabric.api.renderer.v1.mesh.MeshBuilder;
import net.fabricmc.fabric.api.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.fabricmc.fabric.api.util.TriState;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;

import java.lang.reflect.Proxy;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.List;

/** Opt-in launch assertions against the loaded renderer and atlas; never registered normally. */
public final class LanternFlameClientChecks {
    private LanternFlameClientChecks() { }

    public static void register() {
        boolean[] completed={false};
        ClientTickEvents.END_CLIENT_TICK.register(client->{
            if(completed[0] || client.getOverlay()!=null) return;
            completed[0]=true;
            run(client);
        });
    }

    private static void run(Minecraft client) {
        var renderer=Objects.requireNonNull(RendererAccess.INSTANCE.getRenderer(),"Client renderer unavailable");
        var material=LanternFlame.material(renderer.materialFinder());
        require(material.blendMode()==BlendMode.TRANSLUCENT && material.emissive()
                && material.disableDiffuse() && material.ambientOcclusion()==TriState.FALSE,"Flame material flags changed");
        TextureAtlasSprite sprite=client.getTextureAtlas(TextureAtlas.LOCATION_BLOCKS).apply(LanternFlame.TEXTURE);
        Map<String,Integer> flameCounts=new HashMap<>();
        int cases=0;
        BlockPos[] origins={BlockPos.ZERO,new BlockPos(-6,5,6),new BlockPos(5,-6,-1),new BlockPos(6,-1,-6),new BlockPos(-1,6,5)};
        Direction[] facings={Direction.SOUTH,Direction.WEST,Direction.NORTH,Direction.EAST};
        int finishIndex=0;
        for(String finish:List.of("aganite","bronze","silver")) {
            for(var style:LanternBlock.Style.values()) {
                var block=BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("daedalon",finish+"_"+style.id()+"_lantern"));
                require(block instanceof LanternBlock,"Missing lantern finish/design: "+finish+"/"+style);
                for(var mount:LanternBlock.Mount.values()) for(var size:LanternBlock.Size.values()) {
                    BlockState base=block.defaultBlockState().setValue(LanternBlock.MOUNT,mount).setValue(LanternBlock.SIZE,size);
                    int seed=finishIndex+style.ordinal()+mount.ordinal()+size.ordinal();
                    Capture hidden=capture(client,base.setValue(LanternBlock.FACING,Direction.SOUTH).setValue(LanternBlock.LIT,false),sprite,origins[seed%origins.length]);
                    require(hidden.flames==0,"OFF emitted flame geometry");
                    cases++;
                    for(int facing=0;facing<facings.length;facing++) {
                        var brightness=facing%2==0?LanternBlock.Brightness.FULL:LanternBlock.Brightness.LOW;
                        BlockState on=base.setValue(LanternBlock.FACING,facings[facing]).setValue(LanternBlock.BRIGHTNESS,brightness).setValue(LanternBlock.LIT,true);
                        BlockPos origin=origins[(seed+facing)%origins.length];
                        Capture shown=capture(client,on,sprite,origin);
                        require(shown.flames>0,"ON has no flame geometry");
                        if(facing==0) require(hidden.other==shown.other && hidden.glass==shown.glass,"Lighting changed the original body or panes");
                        require(Math.abs(shown.minU-sprite.getU0())<1e-5F && Math.abs(shown.maxU-sprite.getU1())<1e-5F
                                && Math.abs(shown.minV-sprite.getV0())<1e-5F && Math.abs(shown.maxV-sprite.getV1())<1e-5F,
                                "Flame UVs cropped or escaped the stitched sprite: "+finish+"/"+style+"/"+mount+"/"+size+"/"+facings[facing]+"/"+origin);
                        Integer previous=flameCounts.put(style+"/"+mount+"/"+size,shown.flames);
                        require(previous==null || previous==shown.flames,"Brightness changed flame geometry");
                        cases++;
                    }
                }
            }
            finishIndex++;
        }
        LanternItemRenderClientChecks.run(client);
        LanternIconClientChecks.run(client);
        Daedalon.LOGGER.info("DAEDALON_LANTERN_FLAME_CHECKS_OK: {} ON/OFF cases; aganite/bronze/silver, all designs/mounts/sizes/facings, atlas filter clearance, opaque AO and isolated glass/flame flags",cases);
    }

    private static Capture capture(Minecraft client,BlockState state,TextureAtlasSprite sprite,BlockPos origin) {
        var baked=ObjMeshBakedModel.unwrapAttachedModel(client.getBlockRenderer().getBlockModel(state));
        require(baked instanceof ObjMeshBakedModel,"Lantern has no loaded OBJ model: "+state);
        ObjMeshBakedModel model=(ObjMeshBakedModel)baked;
        Capture capture=new Capture(client,model,sprite);
        model.emitBlockQuads(null,state,origin,()->RandomSource.create(0),capture.context);
        capture.flush();
        require(capture.transforms.isEmpty(),"Unbalanced lantern render transforms");
        return capture;
    }

    private static void require(boolean condition,String message) {
        if(!condition) throw new AssertionError(message);
    }

    /** Uses the real mutable quad and material implementation, discarding output after inspection. */
    private static final class Capture {
        final ArrayDeque<RenderContext.QuadTransform> transforms=new ArrayDeque<>();
        final ObjMeshBakedModel model;
        final TextureAtlasSprite sprite;
        final List<TextureAtlasSprite> bodySprites;
        int flames,glass,other;
        float minU=Float.POSITIVE_INFINITY,minV=Float.POSITIVE_INFINITY;
        float maxU=Float.NEGATIVE_INFINITY,maxV=Float.NEGATIVE_INFINITY;
        final Renderer renderer=Objects.requireNonNull(RendererAccess.INSTANCE.getRenderer());
        MeshBuilder pending=renderer.meshBuilder();
        final QuadEmitter raw=renderer.meshBuilder().getEmitter();
        final RenderContext context=(RenderContext)Proxy.newProxyInstance(RenderContext.class.getClassLoader(),new Class<?>[]{RenderContext.class},(proxy,method,args)->switch(method.getName()) {
            case "getEmitter"->pending.getEmitter();
            case "pushTransform"->{flush();transforms.push((RenderContext.QuadTransform)args[0]);yield null;}
            case "popTransform"->{flush();transforms.pop();yield null;}
            default->throw new AssertionError("Unexpected lantern render operation: "+method.getName());
        });

        Capture(Minecraft client,ObjMeshBakedModel model,TextureAtlasSprite sprite) {
            this.model=model;this.sprite=sprite;
            var atlas=client.getTextureAtlas(TextureAtlas.LOCATION_BLOCKS);
            bodySprites=model.materialTextureIds().stream().map(atlas).toList();
        }

        private void flush() {
            // Mesh.outputTo may require the renderer's concrete emitter type. Accumulate
            // into it, then inspect a real scratch quad before changing the transform stack.
            var mesh=pending.build();
            pending=renderer.meshBuilder();
            mesh.forEach(quad->{
                raw.copyFrom(quad);
                for(var transform:transforms) if(!transform.transform(raw)) return;
                // Shared hanging hardware is baked with its lead sprite and
                // retagged into this parent model's material namespace.
                inspect(bodySprites);
            });
        }

        private void inspect(List<TextureAtlasSprite> sprites) {
            var material=raw.material();
            int tag=raw.tag();
            int materialTag=ShaderTerrainNormalBridge.decodeObjMaterialTag(tag);
            require(materialTag>=0 && materialTag<sprites.size(),"Emitted lantern has no chosen material sprite");
            TextureAtlasSprite chosen=sprites.get(materialTag);
            for(int v=0;v<4;v++) require(Float.isFinite(raw.u(v)) && Float.isFinite(raw.v(v))
                    && raw.u(v)>=chosen.getU0()-1e-6F && raw.u(v)<=chosen.getU1()+1e-6F
                    && raw.v(v)>=chosen.getV0()-1e-6F && raw.v(v)<=chosen.getV1()+1e-6F,
                    "Lantern UV left its actual chosen sprite: "+model.materialTextureIds()+" tag="+materialTag+" uv="+raw.u(v)+","+raw.v(v));
            if(ShaderTerrainNormalBridge.isFlameObjQuad(tag)) {
                flames++;
                require(model.materialTextureIds().get(ShaderTerrainNormalBridge.decodeObjMaterialTag(tag)).equals(LanternFlame.TEXTURE),"Flame tag has the wrong sprite");
                require(material.blendMode()==BlendMode.TRANSLUCENT && material.emissive()
                        && material.disableDiffuse() && material.ambientOcclusion()==TriState.FALSE,"Emitted flame lost its render flags");
                for(int v=0;v<4;v++) {
                    minU=Math.min(minU,raw.u(v));maxU=Math.max(maxU,raw.u(v));
                    minV=Math.min(minV,raw.v(v));maxV=Math.max(maxV,raw.v(v));
                    require(raw.u(v)>=sprite.getU0()-1e-5F && raw.u(v)<=sprite.getU1()+1e-5F
                            && raw.v(v)>=sprite.getV0()-1e-5F && raw.v(v)<=sprite.getV1()+1e-5F,"Flame left its atlas sprite");
                }
            } else if(ShaderTerrainNormalBridge.isGlazingObjQuad(tag)) {
                glass++;
                require(material.blendMode()==BlendMode.TRANSLUCENT && !material.emissive(),"Glass acquired flame emission");
            } else {
                other++;
                require(material.blendMode()!=BlendMode.TRANSLUCENT && !material.emissive(),"Opaque hardware/stone acquired flame flags");
                require(material.ambientOcclusion()==TriState.TRUE && !material.disableDiffuse(),
                        "Block-light emission changed the lantern's ordinary surface shading");
                ResourceLocation texture=model.materialTextureIds().get(materialTag);
                if (LanternGlazing.LEAD_TEXTURE.equals(texture) || ObjGuiMetalLighting.isMetalTexture(texture)) {
                    float halfU=(chosen.getU1()-chosen.getU0())*.5F/chosen.contents().width();
                    float halfV=(chosen.getV1()-chosen.getV0())*.5F/chosen.contents().height();
                    for(int v=0;v<4;v++) require(raw.u(v)>=chosen.getU0()+halfU-1e-7F
                            && raw.u(v)<=chosen.getU1()-halfU+1e-7F
                            && raw.v(v)>=chosen.getV0()+halfV-1e-7F
                            && raw.v(v)<=chosen.getV1()-halfV+1e-7F,
                            "Opaque lantern filter footprint reached an adjacent atlas sprite: "+texture);
                }
            }
        }
    }
}
