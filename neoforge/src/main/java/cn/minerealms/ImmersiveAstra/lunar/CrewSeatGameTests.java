package cn.minerealms.ImmersiveAstra.lunar;

import cn.minerealms.ImmersiveAstra.Astra;
import cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior;
import cn.minerealms.ImmersiveAstra.environment.CrewPort;
import cn.minerealms.ImmersiveAstra.frontier.vehicle.FrontierTestPlayer;
import cn.minerealms.ImmersiveAstra.hv.HvPropulsion;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import cn.minerealms.ImmersiveAstra.lunar.village.LunarVillage;
import com.mojang.authlib.GameProfile;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("immersiveastra")
@PrefixGameTestTemplate(false)
public final class CrewSeatGameTests {
    private static ServerPlayer pilot(GameTestHelper test) {
        var player = new FrontierTestPlayer(test.getLevel(), new GameProfile(UUID.randomUUID(), "CrewSeatPilot"));
        test.getLevel().addNewPlayer(player);
        return player;
    }

    private static BlockPos site(GameTestHelper test) {
        return test.absolutePos(new BlockPos(8, 1, 8)).atY(test.getLevel().getMaxBuildHeight() - 30);
    }

    private static PathfinderMob worker(GameTestHelper test, BlockPos pos) {
        var worker = LunarVillage.VILLAGER.get().create(test.getLevel());
        worker.moveTo(Vec3.atBottomCenterOf(pos));
        worker.setNoAi(true);
        test.assertTrue(test.getLevel().addFreshEntity(worker), "Could not spawn crew");
        return worker;
    }

    private static LunarCraftEntity lander(GameTestHelper test, ServerPlayer pilot, BlockPos pos) {
        var lander = LunarSystems.CRAFT.get().create(test.getLevel());
        lander.initialize(pilot, Vec3.atBottomCenterOf(pos), UUID.randomUUID());
        var saved = lander.saveWithoutId(new CompoundTag());
        saved.putString("Phase", "LANDED");
        saved.putDouble("Altitude", 0);
        lander.load(saved);
        test.assertTrue(test.getLevel().addFreshEntity(lander) && pilot.startRiding(lander, true), "Could not board pilot");
        return lander;
    }

    @GameTest(template = "drift_empty", batch = "crew_seats")
    public static void carrierTransfersTwoAuthorizedCrewWithoutUsingPlayerSeats(GameTestHelper test) {
        var pos = site(test);
        var pilot = pilot(test);
        var carrier = Astra.ROCKET.get().create(test.getLevel());
        carrier.prepare(pilot, pos, HvVehicle.C20, HvPropulsion.CHEMICAL);
        test.assertTrue(test.getLevel().addFreshEntity(carrier) && pilot.startRiding(carrier, true), "Could not board carrier");
        var first = worker(test, pos.east(3));
        var second = worker(test, pos.west(3));
        var third = worker(test, pos.south(3));
        var lander = LunarSystems.CRAFT.get().create(test.getLevel());
        lander.initialize(pilot, Vec3.atBottomCenterOf(pos.north(12)), UUID.randomUUID());
        try {
            test.assertTrue(CrewSeats.board(pilot, first, false) && !first.isPassenger()
                    && !CrewSeats.crew(first, pilot.getUUID()), "Boarding check consumed a seat or issued a ticket");
            test.assertTrue(CrewSeats.board(pilot, first, true) && CrewSeats.board(pilot, second, true)
                    && carrier.getPassengers().size() == 3, "NPC seats displaced the pilot");
            test.assertTrue(!CrewSeats.board(pilot, third, true) && !third.isPassenger()
                    && !CrewSeats.crew(third, pilot.getUUID()), "A third NPC boarded");
            test.assertTrue(ResidentBehavior.habitable(first)
                    && CrewPort.request("suit", test.getLevel(), first.blockPosition(), first, pilot.getUUID()).getBoolean("Safe"),
                    "A pressurized C20 consumed EVA air");
            test.assertTrue(CrewSeats.seat(carrier, first, false).distanceToSqr(CrewSeats.seat(carrier, second, false)) > 1,
                    "Crew seats overlap");
            CrewSeats.follow(carrier, lander, UUID.randomUUID());
            test.assertTrue(first.getVehicle() == carrier && second.getVehicle() == carrier, "Another captain transferred crew");
            CrewSeats.follow(carrier, lander, pilot.getUUID());
            test.assertTrue(first.getVehicle() == lander && second.getVehicle() == lander
                    && pilot.getVehicle() == carrier && lander.getPassengers().size() == 2,
                    "Crew transfer lost a rider or moved the pilot");
        } finally {
            first.discard(); second.discard(); third.discard(); carrier.discard(); lander.discard(); pilot.discard();
        }
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "crew_cross_dimension", timeoutTicks = 400)
    public static void landerCrewRetainsIdentityAcrossADimensionRoundTrip(GameTestHelper test) {
        var pilot = pilot(test);
        var pos = site(test);
        var craft = LunarSystems.CRAFT.get().create(test.getLevel());
        craft.initialize(pilot, Vec3.atBottomCenterOf(pos), UUID.randomUUID());
        var saved = craft.saveWithoutId(new CompoundTag());
        saved.putString("Phase", "LANDED");
        saved.putDouble("Altitude", 0);
        craft.load(saved);
        test.assertTrue(test.getLevel().addFreshEntity(craft), "Could not spawn the transfer craft");
        Entity ship = craft;
        var first = worker(test, pos.east(3));
        var second = worker(test, pos.west(3));
        var ids = Set.of(first.getUUID(), second.getUUID());
        try {
            first.getPersistentData().putUUID("AstraCrewCaptain", pilot.getUUID());
            second.getPersistentData().putUUID("AstraCrewCaptain", pilot.getUUID());
            test.assertTrue(first.startRiding(ship, true) && second.startRiding(ship, true), "Could not board crew");
            var remote = test.getLevel().getServer().getLevel(Level.NETHER);
            test.assertTrue(remote != null, "Nether test dimension is missing");
            for (var destination : List.of(remote, test.getLevel())) {
                var moved = ship.changeDimension(new DimensionTransition(destination, Vec3.atBottomCenterOf(pos),
                        Vec3.ZERO, 0, 0, DimensionTransition.DO_NOTHING));
                test.assertTrue(moved != null, "Craft did not cross the boundary");
                ship = moved;
                var found = new HashSet<UUID>();
                for (var rider : ship.getPassengers()) {
                    test.assertTrue(rider.level() == destination && rider.getVehicle() == ship,
                            "Rider lost its mount or dimension");
                    if (rider != pilot) {
                        found.add(rider.getUUID());
                        test.assertTrue(CrewSeats.crew(rider, pilot.getUUID()), "Crew ticket was lost");
                    }
                }
                test.assertTrue(ship.getPassengers().size() == 2 && found.equals(ids),
                        "A crew rider was lost or duplicated");
            }
        } finally {
            List.copyOf(ship.getPassengers()).forEach(Entity::discard);
            first.discard(); second.discard(); ship.discard(); pilot.discard();
        }
        test.succeed();
    }

    @GameTest(template = "drift_empty", batch = "crew_disembark")
    public static void blockedCrewExitKeepsEveryoneAboardUntilBothSpotsAreSafe(GameTestHelper test) {
        var pilot = pilot(test);
        var pos = site(test);
        var ship = lander(test, pilot, pos);
        var first = worker(test, pos.east(3));
        var second = worker(test, pos.west(3));
        var exit = pos.east(8);
        var level = test.getLevel();
        try {
            test.assertTrue(CrewSeats.board(pilot, first, true) && CrewSeats.board(pilot, second, true), "Could not board crew");
            level.setBlockAndUpdate(exit.below(), Blocks.STONE.defaultBlockState());
            test.assertTrue(!CrewSeats.disembark(ship, Vec3.atBottomCenterOf(exit), false)
                    && first.getVehicle() == ship && second.getVehicle() == ship, "A blocked exit split the crew");
            level.setBlockAndUpdate(exit.east(2).below(), Blocks.MAGMA_BLOCK.defaultBlockState());
            test.assertTrue(!CrewSeats.disembark(ship, Vec3.atBottomCenterOf(exit), false), "Crew disembarked onto magma");
            level.setBlockAndUpdate(exit.east(2).below(), Blocks.STONE.defaultBlockState());
            test.assertTrue(CrewSeats.disembark(ship, Vec3.atBottomCenterOf(exit), false)
                    && !first.isPassenger() && !second.isPassenger() && pilot.getVehicle() == ship
                    && !first.getBoundingBox().intersects(second.getBoundingBox())
                    && level.noCollision(first, first.getBoundingBox()) && level.noCollision(second, second.getBoundingBox()),
                    "Crew did not reach distinct clear landings");
        } finally {
            first.discard(); second.discard(); ship.discard(); pilot.discard();
            level.setBlockAndUpdate(exit.below(), Blocks.AIR.defaultBlockState());
            level.setBlockAndUpdate(exit.east(2).below(), Blocks.AIR.defaultBlockState());
        }
        test.succeed();
    }
}
