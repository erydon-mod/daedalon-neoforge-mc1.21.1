package com.oliver.daedalon.mixin.client.axiom;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;
import org.joml.Quaternionfc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;

@Pseudo
@Mixin(targets = "com.moulberry.axiom.render.AxiomWorldRenderContext", remap = false)
public interface AxiomWorldRenderContextAccessor {
    @Accessor("poseStack") PoseStack daedalon$matrices();
    @Accessor("position") Vec3 daedalon$cameraPosition();
    @Accessor("rotation") Quaternionfc daedalon$cameraRotation();
    @Accessor("projection") Matrix4fc daedalon$projection();
}
