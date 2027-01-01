package com.oliver.daedalon.benchmark.gpu;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;

/** Client-only observer activated through daedalon-gpu-details.mixins.json. */
@Mod(value = "daedalon_gpu_details", dist = Dist.CLIENT)
public final class GraphicsDetails {}
