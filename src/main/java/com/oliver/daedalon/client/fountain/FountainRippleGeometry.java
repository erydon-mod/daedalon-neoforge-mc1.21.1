package com.oliver.daedalon.client.fountain;

import com.mojang.blaze3d.vertex.VertexConsumer;

/** One upward-facing, water-aligned quad. No camera rotation or per-frame allocations. */
final class FountainRippleGeometry {
    private FountainRippleGeometry() { }

    static void emit(VertexConsumer vertices, float x, float y, float z, float radius,
                     float minU, float maxU, float minV, float maxV,
                     float red, float green, float blue, float alpha, int light) {
        vertex(vertices, x - radius, y, z - radius, minU, minV, red, green, blue, alpha, light);
        vertex(vertices, x - radius, y, z + radius, minU, maxV, red, green, blue, alpha, light);
        vertex(vertices, x + radius, y, z + radius, maxU, maxV, red, green, blue, alpha, light);
        vertex(vertices, x + radius, y, z - radius, maxU, minV, red, green, blue, alpha, light);
    }

    private static void vertex(VertexConsumer vertices, float x, float y, float z, float u, float v,
                               float red, float green, float blue, float alpha, int light) {
        vertices.addVertex(x, y, z).setUv(u, v).setColor(red, green, blue, alpha).setLight(light);
    }
}
