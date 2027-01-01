package com.oliver.daedalon.gametest;

import com.oliver.daedalon.block.DecorPreviewBounds;
import com.oliver.daedalon.block.CapitalBlock;
import com.oliver.daedalon.block.MonopterosBlock;
import com.oliver.daedalon.block.SizedDecorBlock;
import com.oliver.daedalon.block.LanternBlock;
import net.minecraft.core.registries.BuiltInRegistries;
import net.fabricmc.fabric.api.gametest.v1.FabricGameTest;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;

public final class DecorPreviewGameTests {
    @GameTest(template = FabricGameTest.EMPTY_STRUCTURE)
    public void allDecorationStatesHaveUsablePreviewBounds(GameTestHelper context) {
        int supported = 0;
        int helpers = 0;
        for (var block : BuiltInRegistries.BLOCK) {
            if (!BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals("daedalon")) continue;
            if (!DecorPreviewBounds.supports(block.defaultBlockState())) { helpers++; continue; }
            supported++;
            for (var state : block.getStateDefinition().getPossibleStates()) {
                var box = DecorPreviewBounds.bounds(state);
                context.assertTrue(Double.isFinite(box.minX + box.minY + box.minZ + box.maxX + box.maxY + box.maxZ)
                        && box.maxX > box.minX && box.maxY > box.minY && box.maxZ > box.minZ,
                        "Invalid preview bounds for " + state);
                if (block instanceof MonopterosBlock) {
                    var size = state.getValue(MonopterosBlock.DIAMETER);
                    context.assertTrue(box.maxX - box.minX == size.metres && box.maxY - box.minY == size.height,
                            "Monopteros preview must include its full structure");
                }
                if (block instanceof CapitalBlock capital && state.getValue(CapitalBlock.SIZE) == CapitalBlock.Size.DOUBLE) {
                    double fittedBottom = Math.min(0, 2 * (1 - capital.fitScale(state)));
                    context.assertTrue(Math.abs(box.maxY - 2) < 2e-5 && Math.abs(box.minY - fittedBottom) < 2e-5,
                            "Double capital preview must include both cells and the sculpting below its support");
                }
                if (block instanceof SizedDecorBlock) {
                    var full = SizedDecorBlock.fullShape(state).bounds();
                    context.assertTrue(box.minX == full.minX && box.minY == full.minY && box.minZ == full.minZ
                                    && box.maxX == full.maxX && box.maxY == full.maxY && box.maxZ == full.maxZ,
                            "Every obelisk preview must retain its complete body bounds");
                    if (state.getValue(SizedDecorBlock.SIZE) == SizedDecorBlock.Size.LARGE) {
                        context.assertTrue(box.getYsize() == 5 && box.getXsize() > 1,
                                "Large previews must include the five-block height and scaled overhang");
                    }
                }
                if (block instanceof LanternBlock && state.getValue(LanternBlock.MOUNT)==LanternBlock.Mount.HANGING) {
                    context.assertTrue(Math.abs(box.minY-(.5-state.getValue(LanternBlock.SIZE).metres))<1e-6 && box.maxY>=1 && box.maxY<1.02,
                            "Hanging lantern preview must include the complete body below its anchor cell");
                }
            }
        }
        context.assertTrue(supported > 4000 && helpers == 6, "Missing decorations or duplicate helper previews");
        context.succeed();
    }
}
