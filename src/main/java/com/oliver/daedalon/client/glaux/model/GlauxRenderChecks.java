package com.oliver.daedalon.client.glaux.model;

import com.oliver.daedalon.glaux.GlauxBlock;
import com.oliver.daedalon.glaux.GlauxRegistry;
import net.fabricmc.fabric.api.renderer.v1.RendererAccess;
import net.fabricmc.fabric.api.renderer.v1.mesh.MeshBuilder;
import net.fabricmc.fabric.api.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.renderer.v1.model.FabricBakedModel;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;

import java.lang.reflect.Proxy;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Opt-in probes against actual baked chunk/head meshes and the current atlas. */
public final class GlauxRenderChecks {
    private GlauxRenderChecks() { }
    public static Map<String,Object> inspect(Minecraft client){
        Map<String,Object> report=new LinkedHashMap<>();TextureAtlasSprite bronze=client.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(ResourceLocation.fromNamespaceAndPath("daedalon","block/bronze"));
        require(bronze.contents().name().equals(ResourceLocation.fromNamespaceAndPath("daedalon","block/bronze")),"Missing Glaux bronze sprite");
        report.put("sprite",bronze.contents().name().toString());report.put("spriteWidth",bronze.contents().width());report.put("spriteHeight",bronze.contents().height());
        report.put("textureProvider",client.getResourceManager().getResource(ResourceLocation.fromNamespaceAndPath("daedalon","textures/block/bronze.png")).orElseThrow().sourcePackId());
        Map<String,Object> body=new LinkedHashMap<>();
        for(Direction facing:Direction.Plane.HORIZONTAL){Set<String> lower=null,upper=null;for(DoubleBlockHalf half:DoubleBlockHalf.values()){
            var state=GlauxRegistry.BLOCK.defaultBlockState().setValue(GlauxBlock.FACING,facing).setValue(GlauxBlock.HALF,half);var model=client.getBlockRenderer().getBlockModel(state);
            require(model instanceof FabricBakedModel&&!((FabricBakedModel)model).isVanillaAdapter(),"Glaux body did not resolve a Fabric OBJ model: "+state);
            Capture capture=new Capture(bronze,half==DoubleBlockHalf.LOWER?1:0);((FabricBakedModel)model).emitBlockQuads(null,state,half==DoubleBlockHalf.LOWER?BlockPos.ZERO:BlockPos.ZERO.above(),()->RandomSource.create(0),capture.context);capture.flush();
            require(capture.transforms.isEmpty(),"Unbalanced Glaux body transforms");require(capture.quads>0,"Glaux static body is empty");require(capture.minY>=-1e-5&&capture.maxY<=1.00001,"Glaux static body crosses its vertical chunk cell");
            body.put(facing.getSerializedName()+"_"+half.getSerializedName(),Map.of("quads",capture.quads,"minY",capture.minY,"maxY",capture.maxY,"seamSamples",capture.seam.size()));if(half==DoubleBlockHalf.LOWER)lower=capture.seam;else upper=capture.seam;
        }require(lower!=null&&!lower.isEmpty()&&lower.equals(upper),"Loaded Glaux body seam UV phase differs: "+facing);}
        report.put("body",body);report.put("itemGuiIcon",com.oliver.daedalon.client.model.obj.GlauxObjBridge.itemIconDiagnostics(client.getItemRenderer().getModel(GlauxRegistry.ITEM.getDefaultInstance(),null,null,0)));GlauxHeadMeshes heads=Objects.requireNonNull(GlauxHeadMeshes.current,"Glaux head cache missing");GlauxRig rig=Objects.requireNonNull(GlauxRig.current,"Glaux pose recipe missing");require(rig.hinges.length==29,"Glaux feather hinge recipe changed");
        int near=inspectHeads(heads.near(),bronze),middle=inspectHeads(heads.middle(),bronze),far=inspectHeads(heads.far(),bronze);require(near>middle&&middle>far&&near<=20000&&middle<3500&&far<600,"Glaux cached LOD budgets/order failed");
        report.put("headQuads",Map.of("near",near,"middle",middle,"far",far));report.put("headCacheIdentity",System.identityHashCode(heads));report.put("headParts",Map.of("near",heads.near().size(),"middle",heads.middle().size(),"far",heads.far().size()));report.put("bodySeamAllFourFacings",true);report.put("materialPolicy","Fixed canonical bronze sprite; authored common-space UV; no Continuity requirement");return report;
    }
    /** Live fixture: a normal owl and the same facing owl sharing its upper cell with a different block. */
    public static int verifySharedUpperBody(Minecraft client, BlockPos normal, BlockPos shared) {
        var world = Objects.requireNonNull(client.level);
        BlockState lower = world.getBlockState(normal);
        BlockState upper = world.getBlockState(normal.above());
        require(lower.is(GlauxRegistry.BLOCK) && lower.getValue(GlauxBlock.HALF) == DoubleBlockHalf.LOWER
                && upper == lower.setValue(GlauxBlock.HALF, DoubleBlockHalf.UPPER), "Expected a complete reference owl");
        require(world.getBlockState(shared) == lower && !world.getBlockState(shared.above()).is(GlauxRegistry.BLOCK)
                && !world.getBlockState(shared.above()).isAir(), "Expected a second owl sharing an occupied upper cell");
        TextureAtlasSprite bronze = client.getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                .apply(ResourceLocation.fromNamespaceAndPath("daedalon", "block/bronze"));
        Capture base = captureAt(client, normal, bronze, 1);
        Capture top = captureAt(client, normal.above(), bronze, 0);
        Capture combined = captureAt(client, shared, bronze, 1);
        require(combined.quads == base.quads + top.quads && base.quads > 0 && top.quads > 0,
                "Sharing a block omitted or duplicated body geometry");
        require(Math.abs(combined.minY - base.minY) < 1e-5 && Math.abs(combined.maxY - (1 + top.maxY)) < 1e-5,
                "Shared upper body did not render at its normal height");
        require(!base.seam.isEmpty() && base.seam.equals(top.seam) && base.seam.equals(combined.seam),
                "Sharing a block changed the bronze mesh seam");
        return combined.quads;
    }

    private static Capture captureAt(Minecraft client, BlockPos pos, TextureAtlasSprite bronze, int seamHeight) {
        var state = client.level.getBlockState(pos);
        var model = (FabricBakedModel) client.getBlockRenderer().getBlockModel(state);
        Capture capture = new Capture(bronze, seamHeight);
        model.emitBlockQuads(client.level, state, pos, () -> RandomSource.create(0), capture.context);
        capture.flush();
        require(capture.transforms.isEmpty(), "Unbalanced transforms when rendering the owl");
        return capture;
    }

    private static int inspectHeads(java.util.List<GlauxHeadMeshes.Part> parts,TextureAtlasSprite bronze){int quads=0;for(var part:parts){float[] v=part.vertices();require(v.length%32==0,"Glaux head buffer is not complete quads");quads+=v.length/32;for(int i=0;i<v.length;i+=8){for(int j=0;j<8;j++)require(Float.isFinite(v[i+j]),"Non-finite Glaux head vertex");require(v[i+6]>=bronze.getU0()-1e-6&&v[i+6]<=bronze.getU1()+1e-6&&v[i+7]>=bronze.getV0()-1e-6&&v[i+7]<=bronze.getV1()+1e-6,"Glaux head UV escaped bronze sprite");double normal=v[i+3]*v[i+3]+v[i+4]*v[i+4]+v[i+5]*v[i+5];require(normal>.8&&normal<1.2,"Glaux head normal lost rigid surface orientation");}}return quads;}
    private static void require(boolean condition,String message){if(!condition)throw new AssertionError(message);}
    private static final class Capture {
        final ArrayDeque<RenderContext.QuadTransform> transforms=new ArrayDeque<>();
        final net.fabricmc.fabric.api.renderer.v1.Renderer renderer=Objects.requireNonNull(RendererAccess.INSTANCE.getRenderer());
        MeshBuilder pending=renderer.meshBuilder();final QuadEmitter scratch=renderer.meshBuilder().getEmitter();
        final Set<String> seam=new HashSet<>();final TextureAtlasSprite sprite;final double seamY;
        int quads;double minY=Double.POSITIVE_INFINITY,maxY=Double.NEGATIVE_INFINITY;
        final RenderContext context=(RenderContext)Proxy.newProxyInstance(RenderContext.class.getClassLoader(),new Class<?>[]{RenderContext.class},(proxy,method,args)->switch(method.getName()){
            case "getEmitter"->pending.getEmitter();case "pushTransform"->{flush();transforms.push((RenderContext.QuadTransform)args[0]);yield null;}case "popTransform"->{flush();transforms.pop();yield null;}default->throw new AssertionError("Unexpected Glaux render operation: "+method.getName());});
        Capture(TextureAtlasSprite sprite,double seamY){this.sprite=sprite;this.seamY=seamY;}
        void flush(){var mesh=pending.build();pending=renderer.meshBuilder();mesh.forEach(q->{scratch.copyFrom(q);for(var transform:transforms)if(!transform.transform(scratch))return;quads++;for(int i=0;i<4;i++){float y=scratch.y(i),u=scratch.u(i),v=scratch.v(i);minY=Math.min(minY,y);maxY=Math.max(maxY,y);require(u>=sprite.getU0()-1e-6&&u<=sprite.getU1()+1e-6&&v>=sprite.getV0()-1e-6&&v<=sprite.getV1()+1e-6,"Glaux body UV escaped bronze sprite");if(Math.abs(y-seamY)<1e-6)seam.add(Math.round(scratch.x(i)*1e6)+","+Math.round(scratch.z(i)*1e6)+","+Math.round(u*1e7)+","+Math.round(v*1e7));}});}
    }
}
