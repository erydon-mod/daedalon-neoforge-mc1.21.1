package com.oliver.daedalon.client.texturealias;

import org.junit.jupiter.api.Test;
import net.minecraft.server.Bootstrap;
import net.minecraft.SharedConstants;

/** No Minecraft window, world save or packaged test mod is needed. */
public final class CollectionPackProfileLaunchProbe {
    @Test public void checkLaunch() throws Throwable {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        CollectionPackProfileLaunchChecks.run();
    }
}
