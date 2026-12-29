package cn.minerealms.ImmersiveAstra.frontier.proxima;

import cn.minerealms.ImmersiveAstra.Astra;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.minecraft.core.BlockPos;

@GameTestHolder(Astra.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HabitatTests {
    @GameTest(template = "drift_empty", batch = "proxima_habitat")
    public static void habitatHarvestAndRecovery(GameTestHelper test) {
        var level = test.getLevel();
        var habitat = new HabitatData(level);
        long now = level.getGameTime();
        long section = Habitat.section(BlockPos.ZERO);
        test.assertTrue(habitat.collect(section, now, false, true, 2) == 3 && habitat.seeds(section, now) == 8,
                "A sheltered harvest depleted the seed bank");
        for (int i = 0; i < 2; i++) {
            test.assertTrue(habitat.collect(section, now, true, false, 2) == 5, "Intensive harvest did not boost yield");
        }
        var restored = new HabitatData(level);
        restored.read(habitat.write(new CompoundTag(), now));
        test.assertTrue(restored.seeds(section, now) == 2 && restored.collect(section, now, true, false, 2) == 1,
                "Reload cleared depletion or allowed repeated bonuses");
        test.assertTrue(restored.seeds(Habitat.section(new BlockPos(16, 0, 0)), now) == 8,
                "Depletion spread beyond the local section");
        restored.change(section, now, -2);
        test.assertTrue(restored.seeds(section, now) == 2 && restored.seeds(section, now + 600) == 3,
                "Pollination or natural recovery failed");
        restored.change(section, now, -4);
        test.assertTrue(restored.seeds(section, now) == 6 && restored.seeds(section, now + 1200) == 8,
                "Cultivation did not restore seed stock");
        test.succeed();
    }
}
