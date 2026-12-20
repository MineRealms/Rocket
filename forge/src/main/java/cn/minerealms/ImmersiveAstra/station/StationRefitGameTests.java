package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.IA;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.HashMap;
import java.util.UUID;

@GameTestHolder(IA.MODID)
@PrefixGameTestTemplate(false)
public final class StationRefitGameTests {
    @GameTest(template = "venus_underground_base")
    public static void oldHullsKeepInventoryPositionsAndIdentity(GameTestHelper test) {
        var owner = UUID.randomUUID();
        var source = new StationData().reserve(owner,"Refit");
        source.status = StationData.Status.READY;
        source.body = "moon";
        source.oxygen = 1234;
        for (var layout : StationLayout.values()) {
            if (layout == StationLayout.PHASED) continue;
            var oldSave = source.save();
            oldSave.putInt("HullLayout",layout.id);
            var station = StationData.Station.load(oldSave);
            var oldMachines = machines(station);
            test.assertTrue(!station.phased() && !oldMachines.isEmpty(),"Missing old hull "+layout);
            int decks = layout.stacked() ? 2 : 0;
            station.completeRefit(decks);
            var restored = StationData.Station.load(station.save());
            test.assertTrue(restored.phased() && restored.completedDecks == decks
                    && restored.cursor == StationTemplate.cells(restored).size(),"Bad refit stage "+layout);
            test.assertTrue(restored.id.equals(source.id) && restored.owns(owner)
                    && restored.body.equals("moon") && restored.oxygen == 1234,"Lost station data "+layout);
            test.assertTrue(oldMachines.equals(machines(restored)),"GT cells moved for "+layout);
        }
        test.succeed();
    }

    @GameTest(template = "venus_underground_base")
    public static void stationKeepsLogicalOrbitOnReload(GameTestHelper test) {
        var station = new StationData().reserve(UUID.randomUUID(), "Mars Homeport", "mars");
        var restored = StationData.Station.load(station.save());
        test.assertTrue(restored.orbiting("mars") && restored.destination.equals("mars")
                && restored.anchor().equals(station.anchor()), "Logical orbit and physical coordinates survive a reload");
        test.succeed();
    }

    private static HashMap<BlockPos,BlockState> machines(StationData.Station station) {
        var result = new HashMap<BlockPos,BlockState>();
        for (var cell : StationTemplate.cells(station)) {
            if (cell.state().hasBlockEntity()) result.put(cell.local(),cell.state());
        }
        return result;
    }
}
