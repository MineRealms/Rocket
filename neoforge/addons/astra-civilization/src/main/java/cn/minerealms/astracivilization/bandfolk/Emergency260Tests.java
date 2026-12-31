package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcEmergency;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(Bandfolk.ID)
@PrefixGameTestTemplate(false)
public final class Emergency260Tests {
    @GameTest(template="hand_meadow", batch="emergency260_workers")
    public static void generatedFlowsNeverQueryClaims(GameTestHelper t) {
        var level = t.getLevel();
        var at = t.absolutePos(new BlockPos(1, 2, 1));
        var before = Blocks.AIR.defaultBlockState();
        var flow = Blocks.WATER.defaultBlockState().setValue(LiquidBlock.LEVEL, 1);
        boolean[] observed = {false};
        NpcEmergency.trackHazard(level, at, before, flow, p -> {
            observed[0] = true;
            return false;
        });
        t.assertTrue(observed[0], "Live flowing water must still be investigated");
        var result = CompletableFuture.runAsync(() -> {
            NpcEmergency.trackHazard(level, at, before, flow, p -> {
                throw new AssertionError("Worker consulted a live claim");
            });
            VillageRules.emergencyBlockChanged(level, at, before, flow);
        });
        // Keep ticking the server while the generation worker checks the hook.
        t.succeedWhen(() -> {
            t.assertTrue(result.isDone(), "Worker did not finish");
            result.join();
            System.out.println("EMERGENCY260 live=true worker=ignored");
        });
    }
}
