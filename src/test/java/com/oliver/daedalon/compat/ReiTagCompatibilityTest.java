package com.oliver.daedalon.compat;

import com.electronwill.nightconfig.toml.TomlParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ReiTagCompatibilityTest {
    @Test
    void standaloneAndMixedInstallationsElectOneSupportedOwner() throws IOException {
        var resources = Path.of(System.getProperty("daedalon.testRoot", "."), "src/main/resources");
        var mod = new TomlParser().parse(Files.readString(resources.resolve("META-INF/neoforge.mods.toml")));
        List<String> versions = mod.get("modproperties.daedalon.erydon:rei_tag_loading");
        assertEquals(List.of("16.0.799"), versions);
        List<com.electronwill.nightconfig.core.UnmodifiableConfig> declarations = mod.get("mods");
        String self = declarations.getFirst().get("modId");
        for (String version : versions) {
            for (int mask = 0; mask < 8; mask++) {
                var available = Map.of("erydon", (mask & 1) != 0 ? versions : List.<String>of(),
                        "themelios", (mask & 2) != 0 ? versions : List.<String>of(),
                        "daedalon", (mask & 4) != 0 ? versions : List.<String>of());
                String expected = (mask & 1) != 0 ? "erydon" : (mask & 2) != 0 ? "themelios"
                        : (mask & 4) != 0 ? "daedalon" : null;
                assertEquals(expected, ReiTagCompatibility.owner(version, available::get));
            }
            assertEquals(self, ReiTagCompatibility.owner(version,
                    id -> id.equals(self) ? versions : List.of("other-version")));
        }
        assertNull(ReiTagCompatibility.owner(null, id -> fail("REI is absent")));
        assertNull(ReiTagCompatibility.owner("unrecognised", id -> versions));
    }
}
