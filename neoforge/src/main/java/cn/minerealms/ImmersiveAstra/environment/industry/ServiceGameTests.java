package cn.minerealms.ImmersiveAstra.environment.industry;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@GameTestHolder("immersiveastra")
@PrefixGameTestTemplate(false)
public final class ServiceGameTests {
    @GameTest(template = "drift_empty", batch = "industrial_colony")
    public static void colonyOrders(GameTestHelper test) {
        cn.minerealms.ImmersiveAstra.freight.ColonyChecks.colonyOrders(test);
    }

    public static net.minecraft.server.level.ServerPlayer colonyTestPlayer(GameTestHelper test, UUID id) {
        var level = test.getLevel();
        var profile = new com.mojang.authlib.GameProfile(id, "IA-Panel");
        return new net.minecraft.server.level.ServerPlayer(level.getServer(), level, profile, net.minecraft.server.level.ClientInformation.createDefault());
    }

    public static void prepareOutpost(GameTestHelper test, BlockPos pos, UUID owner) {
        var level = test.getLevel();
        level.setBlockAndUpdate(pos, ServiceBlocks.STATION.get().defaultBlockState());
        var tile = (ServiceTile) level.getBlockEntity(pos);
        tile.place(owner);
        test.assertTrue(!Industry.commissioned(level, pos, owner), "An unpowered outpost was commissioned");
        var energy = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, Direction.UP);
        for (int i = 0; i < 4; i++) energy.receiveEnergy(100_000, false);
        test.assertTrue(Industry.commissioned(level, pos, owner)
                && !Industry.commissioned(level, pos, UUID.randomUUID()), "Outpost ownership or power");
    }

    @GameTest(template = "drift_empty", batch = "industrial_service")
    public static void serviceRecovery(GameTestHelper test) {
        IndustryMachineChecks.testRecovery(test::assertTrue);
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "industrial_work", timeoutTicks = 500)
    public static void serviceFurnace(GameTestHelper test) {
        IndustryMachineChecks.testFurnace(test);
    }

    @GameTest(template = "drift_empty", batch = "industrial_service")
    public static void serviceFreight(GameTestHelper test) {
        cn.minerealms.ImmersiveAstra.freight.ServiceFreightChecks.exercise(test);
    }

    @GameTest(template = "drift_empty", batch = "industrial_service")
    public static void serviceMeter(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(2, 1, 2));
        var owner = UUID.randomUUID();
        var map = Industry.map(level);
        Industry.record(level, pos, owner, true, false, 140);
        Industry.record(level, pos, owner, true, true, 0);
        var site = map.get(pos, owner);
        test.assertTrue(site.batches == 1 && site.extraction == 1 && site.drills == 1, "Sample counted as output");
        site.sky = new cn.minerealms.ImmersiveAstra.environment.weather.PlanetWeather.Forecast(40, 0, 40, 100);
        // An earlier run can leave another owner's dust here. Force the maximum plume so that
        // repeating this batch in the same world always has a known irradiance.
        site.load.dust = 100;
        int solar = (int) (2000 * IndustrialLoad.cleanliness(IndustryData.mode(), 100) / 20);
        int deficit = 140 - solar * 40 / 100;
        Industry.solar(level, pos, owner, 2000, 10000);
        site.finishMeter();
        test.assertTrue(Industry.metric(level, pos, owner, "env_net") == solar - 140
                && Industry.metric(level, pos, owner, "env_deficit") == deficit
                && Industry.metric(level, pos, owner, "env_reserve") == 10000 / 20 / deficit, "Bad weather reserve");
        var neighbor = UUID.randomUUID();
        test.assertTrue(Industry.metric(level, pos, neighbor, "env_net") == Integer.MIN_VALUE, "Foreign power report");
        site.load.dust = 90;
        site.load.damage = 70;
        double output = Industry.solar(level, pos, owner, 2000, 0);
        test.assertTrue(output < 2000 && Industry.solar(level, pos, neighbor, 2000, 0) == output
                && Industry.metric(level, pos, neighbor, "env_service") == 0
                && Industry.metric(level, pos, neighbor, "env_threat") == 0, "Shared dust or private liability");
        test.assertTrue(!Industry.service(level, pos.above(7), owner, 4)
                && Industry.service(level, pos, owner, 4) && site.load.damage == 20, "Repair radius");
        var restored = new IndustryMap();
        restored.load(map.save(new net.minecraft.nbt.CompoundTag()));
        var old = restored.get(pos, owner);
        test.assertTrue(old.load.damage == 20 && old.load.dust == 90 && old.batches == 0, "Replayed output on restart");
        site.load.dust = site.load.damage = 0;
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "industrial_service")
    public static void serviceStationStockAndPower(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(2, 1, 2));
        var state = ServiceBlocks.STATION.get().defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        var tile = (ServiceTile) level.getBlockEntity(pos);
        var owner = UUID.randomUUID();
        tile.place(owner);
        var stock = level.getCapability(Capabilities.ItemHandler.BLOCK, pos, Direction.UP);
        var energy = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, Direction.UP);
        test.assertTrue(stock != null && energy != null, "Missing service capabilities");
        var filters = new ItemStack(ServiceBlocks.FILTER.get(), 8);
        test.assertTrue(stock.insertItem(ServiceStation.FILTER, filters, true).isEmpty()
                        && stock.getStackInSlot(ServiceStation.FILTER).isEmpty(),
                "Simulation inserted real stock");
        test.assertTrue(stock.insertItem(ServiceStation.FILTER, filters, false).isEmpty()
                        && stock.extractItem(ServiceStation.FILTER, 1, false).isEmpty()
                        && !stock.insertItem(ServiceStation.DRONE, new ItemStack(ServiceBlocks.DRONE.get()), false).isEmpty()
                        && !stock.insertItem(ServiceStation.OUTPUT, new ItemStack(ServiceBlocks.DUST.get()), false).isEmpty(),
                "Automation bypassed station slot restrictions");
        tile.tick(level);
        test.assertTrue(stock.getStackInSlot(ServiceStation.FILTER).getCount() == 8,
                "A station without power spent its supplies");
        int offered = energy.receiveEnergy(10_000, true);
        test.assertTrue(offered > 0 && energy.getEnergyStored() == 0 && energy.receiveEnergy(10_000, false) == offered
                        && energy.extractEnergy(1, false) == 0,
                "Input-only charge or simulation failed");
        var saved = tile.saveWithoutMetadata(level.registryAccess());
        var restored = new ServiceTile(pos, state);
        restored.loadWithComponents(saved, level.registryAccess());
        var tag = restored.saveWithoutMetadata(level.registryAccess());
        test.assertTrue(tag.getUUID("Owner").equals(owner) && tag.getInt("ReserveFE") == offered
                        && tag.getLong("NextCycle") == saved.getLong("NextCycle")
                        && restored.inventory.getStackInSlot(ServiceStation.FILTER).getCount() == 8,
                "Owner, energy, stock or cooldown changed after reload");
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "industrial_service")
    public static void stationServicesOnlyOwnedSites(GameTestHelper test) {
        var level = test.getLevel();
        var pos = test.absolutePos(new BlockPos(2, 1, 2));
        var state = ServiceBlocks.STATION.get().defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        var tile = (ServiceTile) level.getBlockEntity(pos);
        var owner = UUID.randomUUID();
        tile.place(owner);
        var site = Industry.map(level).touch(pos, owner, level.getGameTime());
        site.load.dust = 85;
        site.load.heat = 80;
        site.load.damage = 80;
        var neighbor = Industry.map(level).touch(pos.east(), UUID.randomUUID(), level.getGameTime());
        neighbor.load.dust = 90;
        neighbor.load.damage = 90;
        var stock = tile.inventory;
        stock.insertItem(ServiceStation.FILTER, new ItemStack(ServiceBlocks.FILTER.get(), 2), false);
        stock.insertItem(ServiceStation.COOLANT, new ItemStack(ServiceBlocks.COOLANT.get(), 2), false);
        stock.insertItem(ServiceStation.KIT, new ItemStack(ServiceBlocks.KIT.get(), 2), false);
        stock.insertItem(ServiceStation.DRONE, new ItemStack(ServiceBlocks.DRONE.get()), false);
        var energy = level.getCapability(Capabilities.EnergyStorage.BLOCK, pos, Direction.UP);
        for (int i = 0; i < 32; i++) energy.receiveEnergy(100_000, false);
        int before = tile.storedEu();
        tile.tick(level);
        tile.tick(level);
        test.assertTrue(site.load.dust < 85 && site.load.heat < 80 && site.load.damage < 80
                        && neighbor.load.dust == 90 && neighbor.load.damage == 90,
                "Service missed the owned site or altered a neighbor's load");
        test.assertTrue(before - tile.storedEu() == 11_200
                        && stock.getStackInSlot(ServiceStation.FILTER).getCount() == 1
                        && stock.getStackInSlot(ServiceStation.COOLANT).getCount() == 1
                        && stock.getStackInSlot(ServiceStation.KIT).getCount() == 1
                        && stock.getStackInSlot(ServiceStation.DRONE).getCount() == 1,
                "Service jobs did not charge exactly once or consumed the drone");
        test.assertTrue(!Industry.service(level, pos, UUID.randomUUID(), 4),
                "Unauthorized manual repair succeeded");
        test.succeed();
    }
}
