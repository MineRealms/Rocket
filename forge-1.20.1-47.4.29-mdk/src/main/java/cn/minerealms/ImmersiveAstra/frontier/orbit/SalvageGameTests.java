package cn.minerealms.ImmersiveAstra.frontier.orbit;

import static cn.minerealms.ImmersiveAstra.frontier.orbit.OrbitalSalvage.*;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.civilization.Civilization;
import cn.minerealms.ImmersiveAstra.station.StationData;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(ExampleMod.MODID)
@PrefixGameTestTemplate(false)
public final class SalvageGameTests {
    @GameTest(template = "drift_empty")
    public static void driftDockingProtectionAndCrew(GameTestHelper test) {
        var level = test.getLevel();
        var player = test.makeMockSurvivalPlayer();
        var station = new StationData.Station();
        station.owner = player.getUUID();
        station.id = UUID.randomUUID();
        test.assertTrue(!authorized(station, station.owner), "Station under construction accepted");
        station.status = StationData.Status.READY;
        test.assertTrue(authorized(station, station.owner) && !authorized(station, UUID.randomUUID()), "Owner check");
        station.travel = StationData.Travel.APPROACH;
        test.assertTrue(!authorized(station, station.owner), "Moving station accepted");
        var data = new SalvageData();
        var anchor = test.absolutePos(new BlockPos(11,1,1));
        var blocker = anchor.offset(23,1,19);
        level.setBlockAndUpdate(blocker, Blocks.GLASS.defaultBlockState());
        test.assertTrue(!DerelictStation.dock(level,player,anchor,station.id,data)
                && data.find(station.id)==null && level.getBlockState(blocker).is(Blocks.GLASS)
                && level.isEmptyBlock(anchor.offset(7,0,0)), "Occupied area modified");
        level.removeBlock(blocker,false);
        test.assertTrue(DerelictStation.dock(level,player,anchor,station.id,data), "Free site rejected");
        test.assertTrue(level.getBlockState(anchor.offset(DerelictStation.PORT)).is(RELAY.get())
                && level.getBlockState(blocker).is(RELAY.get()), "Missing drift relays");
        var area = new AABB(anchor.offset(-10,0,0),anchor.offset(27,7,29));
        for (var type : List.of(JELLY.get(), Civilization.SENTRY.get(), Civilization.MENDER.get())) {
            test.assertTrue(level.getEntities((net.minecraft.world.entity.Entity)null,area,e -> e.getType()==type).size()==1, "Crew count "+type);
            for (String tag : List.of("ignore_temperature","ignore_oxygen"))
                test.assertTrue(type.is(TagKey.create(Registries.ENTITY_TYPE,ResourceLocation.parse("gcyr:"+tag))),
                        "Missing protection "+tag+" "+type);
        }
        test.assertTrue(!DerelictStation.dock(level,player,anchor,station.id,data), "Repeat docking");
        test.succeed();
    }

    @GameTest(template = "drift_empty")
    public static void driftSalvageLedgerSurvivesReload(GameTestHelper test) {
        var level = test.getLevel();
        var player = test.makeMockSurvivalPlayer();
        var data = new SalvageData();
        var anchor = test.absolutePos(new BlockPos(11,1,1));
        var west = anchor.offset(DerelictStation.PORT);
        var east = anchor.offset(DerelictStation.STARBOARD);
        var station = UUID.randomUUID();
        var drone = UUID.randomUUID();
        data.dock(station,drone);
        level.setBlockAndUpdate(west,RELAY.get().defaultBlockState());
        level.setBlockAndUpdate(east,RELAY.get().defaultBlockState());
        player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.REDSTONE_TORCH,2));
        repair(level,player,west,anchor,station,data);
        repair(level,player,east,anchor,station,data);
        repair(level,player,east,anchor,station,data);
        test.assertTrue(player.getMainHandItem().getCount()==1 && data.find(station).flags()==SalvageData.EAST
                && !data.advance(station,SalvageData.CLAIMED), "Relay charged twice or early claim");
        var restored = SalvageData.load(data.save(new CompoundTag()));
        test.assertTrue(restored.find(station).drone().equals(drone) && !restored.dock(station,UUID.randomUUID()),
                "Lost persisted drone");
        var copper = net.minecraftforge.registries.ForgeRegistries.ITEMS.getValue(ResourceLocation.parse("gtceu:copper_plate"));
        test.assertTrue(copper!=null && copper!=Items.AIR, "Missing copper plate");
        player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(copper));
        repair(level,player,west,anchor,station,restored);
        test.assertTrue(player.getMainHandItem().isEmpty() && restored.find(station).has(SalvageData.BOTH),
                "Copper plate did not restore relay");
        player.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(TRACKER.get()));
        repair(level,player,west,anchor,station,restored);
        repair(level,player,east,anchor,station,SalvageData.load(restored.save(new CompoundTag())));
        test.assertTrue(player.getInventory().countItem(BEACON.get().asItem())==6, "Incorrect salvage after reload");
        test.succeed();
    }
}
