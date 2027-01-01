package com.oliver.daedalon.gametest;

import net.minecraft.core.registries.Registries;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/** Development-only fixture mod. The normal client and server never load its registry entries. */
@Mod("daedalon_gametest")
public final class DaedalonGameTests {
    public DaedalonGameTests(IEventBus bus) {
        bus.addListener(this::fixtures);
        bus.addListener(this::tests);
    }

    private void fixtures(RegisterEvent event) {
        if (!event.getRegistryKey().equals(Registries.BLOCK)) return;
        new LargeColumnFixture().onInitialize();
        new FinialCopingFixture().onInitialize();
        new LanternLayerFixture().onInitialize();
    }

    private void tests(RegisterGameTestsEvent event) {
        String report = System.getProperty("daedalon.test.report");
        if (report != null) {
            try {
                net.minecraft.gametest.framework.GlobalTestReporter.replaceWith(
                        new net.minecraft.gametest.framework.JUnitLikeTestReporter(new java.io.File(report)));
            } catch (javax.xml.parsers.ParserConfigurationException failure) {
                throw new IllegalStateException("Cannot write the GameTest report", failure);
            }
        }
        if (Boolean.getBoolean("daedalon.test.friezes")) {
            event.register(FriezeSupportGameTests.class);
            return;
        }
        if (Boolean.getBoolean("daedalon.test.glaux")) {
            event.register(GlauxGameTests.class);
            return;
        }
        event.register(LinkedEditGameTest.class);
        event.register(DecorOverhangGameTests.class);
        event.register(DecorBuilderTargetGameTests.class);
        event.register(DecorCatalogueShapeGameTests.class);
        event.register(DecorTooltipGameTests.class);
        event.register(PropertyPickGameTests.class);
        event.register(GlauxGameTests.class);
        event.register(OlympianCompletionGameTests.class);
        event.register(OlympianGodItemGameTests.class);
        event.register(ObeliskSizeGameTests.class);
        event.register(MetalDecorGameTests.class);
        event.register(DecorPreviewGameTests.class);
        event.register(FinialGameTests.class);
        event.register(PlinthGameTests.class);
        event.register(FountainGameTests.class);
        event.register(RaisedFountainGameTests.class);
        event.register(DebugControlGameTests.class);
        event.register(CapitalGameTests.class);
        event.register(EntasisColumnGameTests.class);
        event.register(ExedraGameTests.class);
        event.register(DiagonalDecorGameTests.class);
        event.register(HedraGameTests.class);
        event.register(AnthophorosGameTests.class);
        event.register(MonopterosGameTests.class);
        event.register(DecorAssemblySelectionGameTests.class);
        event.register(FriezeGameTests.class);
        event.register(FriezeSupportGameTests.class);
        event.register(IonicFriezeGameTests.class);
        event.register(GothicFriezeGameTests.class);
        event.register(ByzantineFriezeGameTests.class);
        event.register(PanelGameTests.class);
        event.register(LanternGameTests.class);
    }
}
