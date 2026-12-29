package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.hv.HvEntities;
import cn.minerealms.ImmersiveAstra.hv.HvMissionPurpose;
import cn.minerealms.ImmersiveAstra.hv.HvProgramData;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import cn.minerealms.ImmersiveAstra.hv.gt.HvGroundMachine;
import cn.minerealms.ImmersiveAstra.lunar.LunarContent;
import cn.minerealms.ImmersiveAstra.station.LoopStation;
import cn.minerealms.ImmersiveAstra.station.StationBerths;
import cn.minerealms.ImmersiveAstra.station.StationData;
import cn.minerealms.ImmersiveAstra.station.StationService;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/** Three dedicated-server processes share one disposable world and one real C-20 shipment. */
@Mod.EventBusSubscriber(modid = IA.MODID)
public final class UplinkAccessFixture {
    private static final UUID CAPTAIN = UUID.fromString("0446267a-6557-46ce-84fc-6075d66d2d71");
    private static final UUID OPERATOR = UUID.fromString("78f81833-167a-47df-8ea0-d75b1aa7848f");
    private static final UUID VISITOR = UUID.fromString("9c38fe3b-418d-4986-a0f7-e9a469d38c3c");
    private static final UUID ORIGINAL = UUID.fromString("1e480024-309d-4694-92de-7bc0f7a9736a");
    private static final UUID CANCELLED = UUID.fromString("2504ada8-5bf8-4a44-9db7-c88d1aaa9099");
    private static final UUID REROUTED = UUID.fromString("8a722f3f-eefb-4bac-8d4a-94275e699f46");
    private static final BlockPos PAD = new BlockPos(128, 81, 128);
    private static final BlockPos SEND = PAD.west(9).north(8);
    private static final String LABEL = "Uplink access test";
    private static final FreightFilter PAPER = FreightFilter.parse("minecraft:paper");
    private static final int AMOUNT = 4;
    private static boolean finished;
    private static int step;
    private static ServerLevel ground, orbit;
    private static StationData data;
    private static StationData.Station station;
    private static BlockPos receiverPos;
    private static FreightPort sender, receiver, alternate;
    private static ServerPlayer operator, visitor;
    private static HvGroundMachine pad;
    private static UUID expectedShip, expectedReceiver;

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        String stage = System.getProperty("astra.access.stage", "");
        if (finished || event.phase != TickEvent.Phase.END || !stage.startsWith("access")
                || stage.equals("accessparty")) return;
        var server = event.getServer();
        int tick = server.getTickCount();
        if (tick < 45 || tick % 5 != 0) return;
        try {
            check(tick < 18_000, stage + " timeout at step " + step);
            if (ground == null) initialize(server, stage);
            LoopFacility.form(pad);
            check(pad.isFormed(), "the native C-20 pad reformed");
            var ledger = FreightData.get(server);
            if (stage.equals("accesscoast")) coast(server, ledger);
            else if (stage.equals("accessdock")) dock(server, ledger);
            else if (stage.equals("accessresume")) resume(server, ledger);
        } catch (Throwable error) {
            finished = true;
            LogUtils.getLogger().error("ASTRA UPLINK ACCESS FAIL " + stage, error);
            server.halt(false);
        }
    }

    private static void initialize(MinecraftServer server, String stage) throws Exception {
        ground = server.overworld();
        orbit = server.getLevel(StationService.host(server));
        check(orbit != null, "orbit dimension present");
        ground.getChunk(PAD);
        ground.getChunk(SEND);
        operator = AccessFixturePlayers.create(server, ground, OPERATOR, "AstraUplink");
        visitor = AccessFixturePlayers.create(server, orbit, VISITOR, "AstraVisitor");
        data = StationData.get(server);
        HvEntities.flightSteps = craft -> craft.missionPurpose() == HvMissionPurpose.FREIGHT ? 72 : 1;
        if (stage.equals("accesscoast")) {
            pad = LoopPad.setupPad(ground, PAD, HvVehicle.C20, true);
            LoopFacility.form(pad);
            LoopFacility.claim(ground, PAD, operator);
            var progress = HvProgramData.get(server);
            progress.certifyGround(OPERATOR);
            progress.progress(OPERATOR).guidance = true;
            progress.progress(OPERATOR).orbital = true;
            progress.setDirty();
            station = data.reserve(CAPTAIN, LABEL);
            check(data.setRole(station, CAPTAIN, OPERATOR, StationData.Role.CARGO, true), "station explicitly grants cargo only");
            var installation = LoopStation.build(orbit, station);
            receiverPos = installation.receive();
            orbit.removeBlock(receiverPos.below(), false);
            sender = place(ground, SEND, true, operator);
            sender.filter = PAPER;
            sender.stock.setStackInSlot(0, parcel("Original load"));
            receiver = place(orbit, receiverPos, false, operator);
            link(receiver);
            for (int slot = 0; slot < 3; slot++) {
                check(pad.input().getInventory().insertItemInternal(slot, new ItemStack(LunarContent.C20_KIT.get()), false).isEmpty(),
                        "stocked native C-20 kit");
            }
            check(FreightData.get(server).requestShipment(server, receiver.id, OPERATOR, ORIGINAL, AMOUNT, 36_000),
                    "dispatch the original fixed uplink");
            return;
        }
        station = data.owned(CAPTAIN).stream().filter(site -> LABEL.equals(site.name)).findFirst().orElseThrow();
        receiverPos = LoopStation.existing(station).receive();
        LoopStation.loadChunks(orbit, station);
        StationService.keepForWorkflow(server, station);
        var ids = Files.readAllLines(checkpoint(server));
        expectedShip = UUID.fromString(ids.get(0));
        expectedReceiver = UUID.fromString(ids.get(1));
        pad = (HvGroundMachine) MetaMachine.getMachine(ground, PAD);
        var ledger = FreightData.get(server);
        sender = ledger.port(new FreightAddress(ground, SEND));
        var request = ledger.shipment(ORIGINAL, OPERATOR);
        check(request != null && !request.closed(), "original shipment closed before restart recovery: " + request);
        check(sender != null && request != null && expectedShip.equals(request.vehicle()) && !request.received()
                        && sender.count(PAPER) == 0, "restart preserved order, authentic ship and sole cargo custody");
        if (stage.equals("accessdock")) {
            receiver = ledger.port(new FreightAddress(orbit, receiverPos));
            check(receiver != null && expectedReceiver.equals(receiver.id), "restored the original full receiver");
        } else {
            check(ledger.port(new FreightAddress(orbit, receiverPos)) == null, "removed receiver stayed offline through restart");
            var pending = order(ledger, ORIGINAL);
            check("FLYING".equals(pending.getString("Phase")) && pending.contains("UnloadDeadline"),
                    "offline receiver must retain the unsigned uplink during its unload window: " + pending);
            receiver = place(orbit, receiverPos, false, operator);
            check(expectedReceiver.equals(receiver.id) && receiver.count(PAPER) == 0,
                    "same owner and address restore the exact receiver without signing");
            alternate = ledger.port(new FreightAddress(orbit, newAddress()));
            check(alternate != null && !alternate.id.equals(expectedReceiver) && alternate.count(PAPER) == 0,
                    "separate alternate receiver persisted");
        }
    }

    private static void coast(MinecraftServer server, FreightData ledger) throws Exception {
        LoopPad.power(pad);
        var craft = pad.craft();
        var receipt = ledger.shipment(ORIGINAL, OPERATOR);
        if (craft == null || receipt == null || !craft.computer().verifiedFlight() || craft.docked()
                || receipt.vehicle() == null) return;
        check(receipt.vehicle().equals(craft.getUUID()) && !receipt.received() && sender.count(PAPER) == 0,
                "real C-20 lifted with an unsigned on-board order");
        for (int slot = 0; slot < receiver.stock.getSlots(); slot++)
            receiver.stock.setStackInSlot(slot, new ItemStack(Blocks.DIRT, 64));
        Files.write(checkpoint(server), java.util.List.of(craft.getUUID().toString(), receiver.id.toString()));
        pass(server, "ASTRA UPLINK COAST PASS", "unsigned cargo saved before docking");
    }

    private static void dock(MinecraftServer server, FreightData ledger) {
        var craft = pad.craft();
        var order = order(ledger, ORIGINAL);
        if (craft == null || !craft.docked() || !order.contains("UnloadDeadline")) return;
        check(expectedShip.equals(craft.getUUID()) && !ledger.shipment(ORIGINAL, OPERATOR).received()
                        && "destination_full".equals(ledger.route(expectedReceiver).status),
                "same C-20 moored after restart with full receiver and unsigned cargo");
        check(!ledger.cancelShipment(server, ORIGINAL, OPERATOR), "cannot cancel already airborne cargo");
        check(!ledger.link(sender, receiver, OPERATOR, new FreightAddress(ground, PAD), FreightData.Transport.ROCKET),
                "active receiver route cannot be edited");
        alternate = place(orbit, newAddress(), false, operator);
        link(alternate);
        check(!alternate.id.equals(expectedReceiver) && alternate.count(PAPER) == 0,
                "new route does not take custody of an existing order");
        orbit.removeBlock(receiverPos, false);
        var foreign = place(orbit, receiverPos, false, visitor);
        check(!foreign.id.equals(expectedReceiver) && foreign.count(PAPER) == 0,
                "wrong owner cannot revive the old receiver at the same position");
        orbit.removeBlock(receiverPos, false);
        check(ledger.port(new FreightAddress(orbit, receiverPos)) == null
                        && !ledger.shipment(ORIGINAL, OPERATOR).received() && sender.count(PAPER) == 0,
                "receiver removed while its outstanding cargo remains unsigned");
        pass(server, "ASTRA UPLINK DOCK PASS", "docked order saved across receiver removal");
    }

    private static void resume(MinecraftServer server, FreightData ledger) {
        var original = ledger.shipment(ORIGINAL, OPERATOR);
        check(original != null && (!original.closed() || original.received()),
                "original uplink closed without signing: " + original);
        switch (step) {
            case 0 -> {
                if (!original.received()) return;
                check(expectedShip.equals(original.vehicle()) && original.signedAmount() == AMOUNT
                                && contents(receiver, "Original load") == AMOUNT && alternate.count(PAPER) == 0,
                        "same ship signed the exact NBT-bearing cargo only at the restored destination");
                check(data.setRole(station, CAPTAIN, OPERATOR, StationData.Role.CARGO, false), "station captain revokes cargo immediately after signing");
                check(!station.canAccessCargo(OPERATOR)
                                && ledger.workflowStock(server, station, OPERATOR, "minecraft:paper") == null
                                && ledger.shipment(ORIGINAL, VISITOR) == null,
                        "revoked operator loses station stock reads and foreign actor cannot read private receipt");
                check(ledger.signedShipment(expectedShip, OPERATOR)
                                && !ledger.cancelShipment(server, ORIGINAL, OPERATOR) && sender.count(PAPER) == 0,
                        "revocation and stale cancellation leave the signed cargo and receipt intact");
                step++;
            }
            case 1 -> {
                if (!original.closed() || pad.craft() != null) return;
                check(original.succeeded() && ledger.route(expectedReceiver).trips == 1
                                && StationBerths.get(server).port(station.id, expectedShip) == null,
                        "signed flight returned and released the original berth once");
                check(data.setRole(station, CAPTAIN, OPERATOR, StationData.Role.CARGO, true), "restore the explicit cargo grant");
                pad.energy().energyContainer.removeEnergy(pad.energy().energyContainer.getEnergyStored());
                for (int hatch = 0; hatch < 2; hatch++) {
                    var tank = pad.fluid(hatch).tank;
                    tank.drainInternal(tank.getFluidInTank(0).copy(), net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE);
                }
                sender.stock.setStackInSlot(0, parcel("New destination"));
                check(ledger.requestShipment(server, alternate.id, OPERATOR, CANCELLED, AMOUNT, 7200),
                        "submit a fixed order for the new address");
                step++;
            }
            case 2 -> {
                var pending = order(ledger, CANCELLED);
                if (!"RESERVED".equals(pending.getString("Phase"))) return;
                check(sender.count(PAPER) == 0 && !ledger.cancelShipment(server, CANCELLED, VISITOR),
                        "withdrawal is held in escrow and a different player cannot cancel it");
                check(ledger.cancelShipment(server, CANCELLED, OPERATOR)
                                && !ledger.cancelShipment(server, CANCELLED, OPERATOR),
                        "only the route owner can cancel the unlaunched uplink, once");
                step++;
            }
            case 3 -> {
                var cancelled = ledger.shipment(CANCELLED, OPERATOR);
                if (!cancelled.closed() || !order(ledger, CANCELLED).isEmpty()) return;
                check("request_cancelled".equals(cancelled.status()) && !cancelled.received() && sender.count(PAPER) == AMOUNT
                                && alternate.count(PAPER) == 0 && contents(receiver, "Original load") == AMOUNT,
                        "prelaunch cancellation refunded the exact load without touching either receiver");
                check(ledger.requestShipment(server, alternate.id, OPERATOR, REROUTED, AMOUNT, 36_000),
                        "same goods can be dispatched to the new address after refund");
                step++;
            }
            case 4 -> {
                LoopPad.power(pad);
                var routed = ledger.shipment(REROUTED, OPERATOR);
                if (!routed.closed()) return;
                check(routed.succeeded() && routed.signedAmount() == AMOUNT && !expectedShip.equals(routed.vehicle())
                                && contents(alternate, "New destination") == AMOUNT && sender.count(PAPER) == 0
                                && contents(receiver, "Original load") == AMOUNT
                                && ledger.route(alternate.id).trips == 1 && ledger.route(expectedReceiver).trips == 1,
                        "fresh flight signed once at the new address without replaying the previous receipt");
                pass(server, "ASTRA UPLINK ACCESS PASS", "both restart boundaries, same-address rebuild, signed revocation, cancellation and rerouting");
            }
            default -> throw new IllegalStateException("Unknown access resume step");
        }
    }

    private static BlockPos newAddress() { return station.anchor().offset(28, 6, 4); }

    private static Path checkpoint(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("astra-uplink-fixture.txt");
    }

    private static FreightPort place(ServerLevel level, BlockPos pos, boolean sending, ServerPlayer actor) {
        level.getChunk(pos);
        var block = (sending ? FreightBlocks.SEND : FreightBlocks.RECEIVE).get();
        var state = block.defaultBlockState();
        level.setBlockAndUpdate(pos, state);
        block.setPlacedBy(level, pos, state, actor, ItemStack.EMPTY);
        var tile = (FreightPortBlockEntity) level.getBlockEntity(pos);
        check(tile != null && tile.port() != null && actor.getUUID().equals(tile.port().owner), "physically placed and claimed freight bus");
        return tile.port();
    }

    private static void link(FreightPort port) {
        var ledger = FreightData.get(ground.getServer());
        check(ledger.link(sender, port, OPERATOR, new FreightAddress(ground, PAD), FreightData.Transport.ROCKET),
                "link the native rocket route");
        var route = ledger.route(port.id);
        route.maxBatch = AMOUNT;
        route.waitSeconds = 3;
        ledger.setDirty();
    }

    private static CompoundTag order(FreightData ledger, UUID id) {
        for (Tag entry : ledger.save(new CompoundTag()).getList("Orders", Tag.TAG_COMPOUND)) {
            var row = (CompoundTag) entry;
            if (row.hasUUID("Id") && id.equals(row.getUUID("Id"))) return row;
        }
        return new CompoundTag();
    }

    private static ItemStack parcel(String label) {
        var stack = new ItemStack(Items.PAPER, AMOUNT);
        stack.setHoverName(Component.literal(label));
        return stack;
    }

    private static int contents(FreightPort port, String label) {
        int matched = 0;
        for (int slot = 0; slot < port.stock.getSlots(); slot++) {
            var stack = port.stock.getStackInSlot(slot);
            if (stack.is(Items.PAPER) && stack.hasCustomHoverName() && label.equals(stack.getHoverName().getString())) {
                matched += stack.getCount();
            }
        }
        return matched;
    }

    private static void pass(MinecraftServer server, String marker, String message) {
        finished = true;
        LogUtils.getLogger().info("{} {}", marker, message);
        server.halt(false);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }
}
