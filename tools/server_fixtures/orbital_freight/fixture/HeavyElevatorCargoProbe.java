package cn.minerealms.ImmersiveAstra.freight;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.capabilities.ForgeCapabilities;

import java.util.UUID;

/** Checks actual public warehouse contents on the native elevator freight route. */
public final class HeavyElevatorCargoProbe {
    private final FreightData ledger;
    private final FreightPortBlockEntity receiver;
    private final UUID operator;
    private final UUID operation = UUID.randomUUID();

    public HeavyElevatorCargoProbe(ServerLevel sourceWorld, BlockPos sourcePos, ServerLevel destinationWorld,
                                  BlockPos destinationPos, BlockPos terminal, UUID operator) {
        this.operator = operator;
        var source = port(sourceWorld, sourcePos, operator, true);
        receiver = port(destinationWorld, destinationPos, operator, false);
        var server = sourceWorld.getServer();
        ledger = FreightData.get(server);
        source.port().filter = FreightFilter.parse("minecraft:iron_ingot");
        var carrier = new FreightAddress(server.overworld(), terminal);
        check(ledger.compatible(server, source.port(), receiver.port(), operator, carrier, FreightData.Transport.ELEVATOR),
                "both warehouses belong to the elevator route");
        check(ledger.link(source.port(), receiver.port(), operator, carrier, FreightData.Transport.ELEVATOR), "link working route");
        var input = source.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.NORTH).orElseThrow(IllegalStateException::new);
        check(input.insertItem(0, new ItemStack(Items.IRON_INGOT, 8), false).isEmpty(), "physical iron inserted");
        check(ledger.requestShipment(server, receiver.port().id, operator, operation, 8, 4800), "request eight routed items");
    }

    public boolean arrived() {
        var receipt = ledger.shipment(operation, operator);
        if (!receipt.closed()) return false;
        check(receipt.succeeded() && receipt.amount() == 8, "exact shipment signed: " + receipt);
        var output = receiver.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.NORTH).orElseThrow(IllegalStateException::new);
        var items = output.extractItem(0, 64, false);
        check(items.is(Items.IRON_INGOT) && items.getCount() == 8 && output.extractItem(0, 64, false).isEmpty(),
                "exactly eight native iron items available once in receiver");
        return true;
    }

    public String status() {
        return ledger.shipment(operation, operator).status()
                + " / " + ledger.views(operator::equals).stream()
                .filter(view -> view.id().equals(receiver.port().id)).map(FreightData.View::status).findFirst().orElse("missing route");
    }

    public static boolean signedUpbound(ServerLevel orbit, BlockPos position, UUID operator) {
        if (!(orbit.getBlockEntity(position) instanceof FreightPortBlockEntity receiver) || receiver.port() == null) return false;
        var ledger = FreightData.get(orbit.getServer());
        return ledger.views(operator::equals).stream().anyMatch(view -> view.id().equals(receiver.port().id)
                && view.trips() == 1 && view.delivered() == 8 && view.pending() == 0);
    }

    private static FreightPortBlockEntity port(ServerLevel level, BlockPos position, UUID owner, boolean sending) {
        level.getChunk(position);
        level.setBlockAndUpdate(position, (sending ? FreightBlocks.SEND : FreightBlocks.RECEIVE).get().defaultBlockState());
        var port = (FreightPortBlockEntity) level.getBlockEntity(position);
        port.claim(owner);
        return port;
    }

    private static void check(boolean ok, String reason) {
        if (!ok) throw new IllegalStateException(reason);
    }
}
