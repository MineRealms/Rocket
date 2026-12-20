package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.hv.FueledFlightKit;
import cn.minerealms.ImmersiveAstra.hv.HvEntities;
import cn.minerealms.ImmersiveAstra.hv.HvProgramData;
import cn.minerealms.ImmersiveAstra.hv.HvPropulsion;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import cn.minerealms.ImmersiveAstra.hv.L10Relays;
import cn.minerealms.ImmersiveAstra.hv.gt.HvGroundMachine;
import cn.minerealms.ImmersiveAstra.hv.gt.HvLayout;
import cn.minerealms.ImmersiveAstra.hv.gt.HvMachines;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetrySatellites;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.GTBlocks;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/** Real LP-1 deployment and service commands in three executions of one scratch world. */
@Mod.EventBusSubscriber(modid = IA.MODID)
public final class L10RelayFixture {
    private static final UUID OWNER = UUID.fromString("05da46db-f121-4bb6-a62b-bda430e6cd14");
    private static final UUID OUTSIDER = UUID.fromString("054d6710-eb66-4ac1-a1cf-1fe39e3b3355");
    private static final BlockPos PAD = new BlockPos(128, 81, 128);
    private static final long PERIOD = 1_200;
    private static final long LIFETIME = 72_000;
    private static boolean finished;
    private static HvGroundMachine pad;
    private static UUID rocketId;
    private static long deployedAt = -1;

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        var stage = System.getProperty("astra.relay.stage", "");
        if (finished || event.phase != TickEvent.Phase.END || stage.isBlank() || event.getServer().getTickCount() < 45) return;
        var server = event.getServer();
        try {
            check(server.getTickCount() < 12_000, "L-10 relay fixture timeout");
            switch (stage) {
                case "relayflight" -> flight(server);
                case "relayservice" -> service(server);
                case "relayresume" -> resume(server);
                default -> throw new IllegalStateException("Unknown relay test stage " + stage);
            }
        } catch (Throwable error) {
            finished = true;
            LogUtils.getLogger().error("ASTRA L10 RELAY FAIL " + stage, error);
            server.halt(false);
        }
    }

    private static void flight(MinecraftServer server) throws Exception {
        var ground = server.overworld();
        if (pad == null) {
            var owner = player(server, OWNER, "RelayOperator");
            var outsider = player(server, OUTSIDER, "RelayStranger");
            pad = buildPad(ground);
            LoopFacility.claim(ground, PAD, owner);
            var progress = HvProgramData.get(server);
            progress.certifyGround(OWNER);
            progress.progress(OWNER).guidance = true;
            progress.setDirty();
            var fueled = FueledFlightKit.stack(HvVehicle.L10, HvPropulsion.CHEMICAL, "gtceu:light_fuel");
            check(pad.input().getInventory().insertItemInternal(0, fueled, false).isEmpty(), "inserted real fueled kit");
            check(pad.action("assemble", OWNER) && pad.craft().loaded(), "native LP-1 assembled and loaded the L-10");
            owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.RECOVERY_COMPASS));
            outsider.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.RECOVERY_COMPASS));
            String position = PAD.getX() + " " + PAD.getY() + " " + PAD.getZ();
            check(command(outsider, "ia satellite load " + position) == 0 && outsider.getMainHandItem().getCount() == 1,
                    "foreign player cannot install a relay payload");
            check(command(owner, "ia satellite load " + position) == 1 && owner.getMainHandItem().isEmpty(),
                    "owner's payload was consumed exactly once");
            var craft = pad.craft();
            rocketId = craft.getUUID();
            check(L10Relays.loaded(craft) && !L10Relays.deployed(server, rocketId),
                    "ground payload is not already recorded as a deployment");
            HvEntities.flightSteps = ship -> rocketId.equals(ship.getUUID()) ? 36 : 1;
            check(pad.action("launch", OWNER), "flight initiated through the native launch action");
            return;
        }
        if (deployedAt < 0 && L10Relays.deployed(server, rocketId)) {
            deployedAt = ground.getGameTime();
            var craft = pad.craft();
            check(craft != null && craft.computer().verifiedOrbit() && craft.transfers() == 1
                            && !L10Relays.loaded(craft) && craft.computer().snapshot().payloadMass() == HvVehicle.L10.payloadMass,
                    "actual orbit released the payload and registered one relay");
            checkReading(server, "active", 0);
        }
        var mission = HvProgramData.get(server).missions().stream().filter(m -> rocketId.equals(m.entity)).findFirst().orElse(null);
        if (mission == null || !mission.collected) return;
        check(deployedAt >= 0 && mission.orbit && mission.landed && mission.transfers == 2,
                "original vehicle deployed in orbit and returned for recovery");
        check(pad.energy().energyContainer.getEnergyStored() == 0, "LP-1 has no external power after the fueled-kit flight");
        var clock = server.getWorldData().overworldData();
        clock.setGameTime(deployedAt + PERIOD);
        checkReading(server, "active", 1);
        clock.setGameTime(deployedAt + LIFETIME - 1);
        checkReading(server, "active", 59);
        clock.setGameTime(deployedAt + LIFETIME);
        checkReading(server, "repair", 60);
        Files.write(checkpoint(server), List.of(rocketId.toString(), Long.toString(deployedAt)));
        pass(server, "ASTRA L10 DEPLOYMENT PASS");
    }

    private static void service(MinecraftServer server) throws Exception {
        var ids = Files.readAllLines(checkpoint(server));
        rocketId = UUID.fromString(ids.get(0));
        deployedAt = Long.parseLong(ids.get(1));
        var owner = player(server, OWNER, "RelayOperator");
        var outsider = player(server, OUTSIDER, "RelayStranger");
        check(server.overworld().getGameTime() >= deployedAt + LIFETIME, "elapsed time survived restart");
        checkReading(server, "repair", 60);
        String service = "ia satellite service " + rocketId;
        check(command(owner, service) == 0, "maintenance requires redstone");
        outsider.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.REDSTONE, 2));
        check(command(outsider, service) == 0 && outsider.getMainHandItem().getCount() == 2,
                "unrelated player cannot service or lose redstone");
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.REDSTONE, 2));
        owner.setPos(owner.getX() + 9, owner.getY(), owner.getZ());
        check(command(owner, service) == 0 && owner.getMainHandItem().getCount() == 2,
                "maintenance outside the original controller radius consumes nothing");
        owner.setPos(PAD.getX() + .5, PAD.getY() + 2, PAD.getZ() + .5);
        long servicedAt = server.overworld().getGameTime();
        check(command(owner, service) == 1 && owner.getMainHandItem().getCount() == 1,
                "original operator renewed the relay with exactly one redstone");
        check(command(owner, service) == 0 && owner.getMainHandItem().getCount() == 1,
                "duplicate maintenance of the active relay does not consume another item");
        checkReading(server, "active", 60);
        Files.write(checkpoint(server), List.of(rocketId.toString(), Long.toString(deployedAt), Long.toString(servicedAt)));
        pass(server, "ASTRA L10 SERVICE PASS");
    }

    private static void resume(MinecraftServer server) throws Exception {
        var ids = Files.readAllLines(checkpoint(server));
        rocketId = UUID.fromString(ids.get(0));
        long servicedAt = Long.parseLong(ids.get(2));
        var clock = server.getWorldData().overworldData();
        check(clock.getGameTime() >= servicedAt, "renewal time persisted");
        checkReading(server, "active", 60);
        clock.setGameTime(servicedAt + PERIOD);
        checkReading(server, "active", 61);
        clock.setGameTime(servicedAt + LIFETIME);
        checkReading(server, "repair", 120);
        pass(server, "ASTRA L10 RELAY RESTART PASS");
    }

    private static HvGroundMachine buildPad(ServerLevel ground) {
        var layout = HvLayout.pad(HvVehicle.L10);
        for (int x = -2; x < layout.width() + 2; x++) for (int z = -2; z < layout.depth() + 2; z++) {
            var base = PAD.offset(x - layout.controllerX(), -2, z - layout.controllerZ());
            ground.getChunk(base);
            ground.setChunkForced(base.getX() >> 4, base.getZ() >> 4, true);
            ground.setBlockAndUpdate(base, Blocks.STONE.defaultBlockState());
        }
        for (var cell : layout.cells()) {
            var pos = PAD.offset(cell.x() - layout.controllerX(), cell.y() - 1, cell.z() - layout.controllerZ());
            var block = switch (cell.symbol()) {
                case 'S' -> HvMachines.LP1.getBlock();
                case 'C', 'H' -> GTBlocks.CASING_STEEL_SOLID.get();
                case 'I' -> GTMachines.ITEM_IMPORT_BUS[GTValues.HV].getBlock();
                case 'O' -> GTMachines.ITEM_EXPORT_BUS[GTValues.HV].getBlock();
                case 'F' -> GTMachines.FLUID_IMPORT_HATCH[GTValues.HV].getBlock();
                case 'E' -> GTMachines.ENERGY_INPUT_HATCH[GTValues.HV].getBlock();
                default -> Blocks.AIR;
            };
            ground.setBlockAndUpdate(pos, block.defaultBlockState());
            var placed = MetaMachine.getMachine(ground, pos);
            if (placed != null) LoopFacility.facing(placed, Direction.NORTH);
        }
        var controller = (HvGroundMachine) MetaMachine.getMachine(ground, PAD);
        LoopFacility.form(controller);
        check(controller.isFormed(), "native LP-1 assembled as a multiblock");
        return controller;
    }

    private static ServerPlayer player(MinecraftServer server, UUID id, String name) {
        var player = AccessFixturePlayers.create(server, server.overworld(), id, name);
        server.overworld().getChunk(PAD);
        player.setPos(PAD.getX() + .5, PAD.getY() + 2, PAD.getZ() + .5);
        return player;
    }

    private static int command(ServerPlayer player, String command) {
        return player.serverLevel().getServer().getCommands().performPrefixedCommand(player.createCommandSourceStack(), command);
    }

    private static void checkReading(MinecraftServer server, String expectedStatus, long expectedSignals) {
        List<TelemetrySatellites.Reading> visible = L10Relays.readings(server, OWNER::equals);
        check(visible.size() == 1 && visible.get(0).id().equals(rocketId)
                        && visible.get(0).status().equals(expectedStatus) && visible.get(0).signals() == expectedSignals
                        && L10Relays.readings(server, OUTSIDER::equals).isEmpty(),
                "authorized reading expected " + expectedStatus + "/" + expectedSignals + " got " + visible);
    }

    private static Path checkpoint(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("astra-l10-relay-fixture.txt");
    }

    private static void pass(MinecraftServer server, String marker) {
        finished = true;
        LogUtils.getLogger().info(marker);
        server.halt(false);
    }

    private static void check(boolean passed, String reason) {
        if (!passed) throw new IllegalStateException(reason);
    }
}
