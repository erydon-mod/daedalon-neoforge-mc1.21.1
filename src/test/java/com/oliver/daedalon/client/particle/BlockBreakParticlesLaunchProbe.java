package com.oliver.daedalon.client.particle;

import org.junit.jupiter.api.Test;
import net.minecraft.server.Bootstrap;
import net.minecraft.SharedConstants;

/** Exercises the transformed particle manager without opening a Minecraft window. */
public final class BlockBreakParticlesLaunchProbe {
    @Test public void checkLaunch() throws Throwable {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        BlockBreakParticlesLaunchChecks.run();
    }
}
