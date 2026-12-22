package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.gametest.framework.*;
import net.minecraftforge.gametest.*;
import net.minecraftforge.fml.ModList;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class LineConstructionTests {
    @GameTest(template="hand_meadow",batch="factory_build_0",timeoutTicks=3800)
    public static void sixOreRows(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) LargeLineChecks.build(t,0); else t.succeed();
    }

    @GameTest(template="hand_meadow",batch="factory_build_1",timeoutTicks=3800)
    public static void eightMetalRows(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) LargeLineChecks.build(t,1); else t.succeed();
    }

    @GameTest(template="hand_meadow",batch="factory_build_2",timeoutTicks=3800)
    public static void componentCentre(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) LargeLineChecks.build(t,2); else t.succeed();
    }

    @GameTest(template="hand_meadow",batch="factory_build_3",timeoutTicks=3800)
    public static void industrialPark(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) LargeLineChecks.build(t,3); else t.succeed();
    }

    @GameTest(template="hand_meadow",batch="line_factory",timeoutTicks=1300)
    public static void production(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) LineChecks.build(t,false); else t.succeed();
    }

    @GameTest(template="hand_meadow",batch="line_restock",timeoutTicks=1600)
    public static void restock(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) LineChecks.build(t,false,true); else t.succeed();
    }

    @GameTest(template="hand_meadow",batch="line_tech",timeoutTicks=1800)
    public static void technology(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) LineChecks.technology(t); else t.succeed();
    }

    @GameTest(template="hand_meadow",batch="line_detour",timeoutTicks=2100)
    public static void cutterDetour(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) LineChecks.technology(t,true); else t.succeed();
    }

    @GameTest(template="hand_meadow",batch="line_copy",timeoutTicks=1300)
    public static void copy(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) LineChecks.build(t,true); else t.succeed();
    }
}
