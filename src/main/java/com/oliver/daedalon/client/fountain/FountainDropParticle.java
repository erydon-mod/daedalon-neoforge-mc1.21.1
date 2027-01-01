package com.oliver.daedalon.client.fountain;

import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.Camera;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.multiplayer.ClientLevel;

/** Ordinary lit sprite prototype; deliberately not advertised as refractive shader water. */
final class FountainDropParticle extends TextureSheetParticle {
    private final SpriteSet sprites;
    private final double landingY;
    private final float dropletScale;
    private int splashAge = -1;

    FountainDropParticle(ClientLevel world, SpriteSet sprites,
                         double x, double y, double z, double velocityX, double velocityY, double velocityZ, double landingY,
                         int color, float dropletScale) {
        super(world, x, y, z);
        this.sprites = sprites;
        this.landingY = landingY;
        this.yd = velocityY;
        this.xd = velocityX;
        this.zd = velocityZ;
        this.dropletScale = dropletScale;
        lifetime = FountainSprayPlan.MAX_AGE;
        hasPhysics = false;
        quadSize = dropletScale;
        setColor(channel(color, 16), channel(color, 8), channel(color, 0));
        setAlpha(0.9F);
        setSprite(sprites.get(0, 1));
    }

    private static float channel(int color, int shift) {
        return 0.3F + 0.7F * ((color >> shift) & 255) / 255.0F;
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        if (++age >= lifetime) {
            remove();
        } else if (splashAge >= 0) {
            if (++splashAge >= 4) {
                remove();
            } else {
                quadSize = FountainSprayPlan.splashScale(dropletScale, splashAge);
                setAlpha(0.85F - splashAge * 0.18F);
            }
        } else {
            yd = FountainSprayPlan.velocityAfterTick(yd);
            double nextY = y + yd;
            if (yd < 0 && nextY <= landingY) {
                setPos(x + xd, landingY + 0.006, z + zd);
                yd = 0;
                splashAge = 0;
                quadSize = FountainSprayPlan.splashScale(dropletScale, 0);
                setAlpha(0.85F);
                // Both dedicated sprites are neutral, so landing retains the droplet's tint.
                setSprite(sprites.get(1, 1));
            } else {
                setPos(x + xd, nextY, z + zd);
            }
        }
    }

    @Override
    public float getQuadSize(float tickDelta) {
        // The smooth drop fills half its texture instead of the old vanilla sprite's quarter.
        return splashAge < 0 ? quadSize * 0.5F : quadSize;
    }

    @Override
    public void render(VertexConsumer vertices, Camera camera, float tickDelta) {
        if (splashAge < 0) {
            var cameraPos = camera.getPosition();
            float px = (float)(xo + (x - xo) * tickDelta - cameraPos.x);
            float py = (float)(yo + (y - yo) * tickDelta - cameraPos.y);
            float pz = (float)(zo + (z - zo) * tickDelta - cameraPos.z);
            FountainStreakGeometry.emit(vertices, camera.rotation(), px, py, pz, quadSize * .5F,
                    (float)xd, (float)yd, (float)zd,
                    getU0(), getU1(), getV0(), getV1(), rCol, gCol, bCol, alpha, getLightColor(tickDelta));
            return;
        }
        // Ripples lie on the receiving water plane, never on the camera's billboard plane.
        // In particular, do not interpolate from the last airborne Y into a tilted/floating splash.
        var cameraPos = camera.getPosition();
        FountainRippleGeometry.emit(vertices, (float) (x - cameraPos.x), (float) (y - cameraPos.y),
                (float) (z - cameraPos.z), quadSize, getU0(), getU1(), getV0(), getV1(),
                rCol, gCol, bCol, alpha, getLightColor(tickDelta));
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }
}
