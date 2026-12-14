package cn.minerealms.ImmersiveAstra.freight;

import cn.minerealms.ImmersiveAstra.elevator.ElevatorRoutes;
import cn.minerealms.ImmersiveAstra.elevator.ElevatorTerminalMachine;
import cn.minerealms.ImmersiveAstra.launch.LaunchComplexMachine;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import java.util.UUID;

final class FreightLinkItem extends Item {
    FreightLinkItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResult onItemUseFirst(net.minecraft.world.item.ItemStack stack, UseOnContext context) {
        if (context.getLevel().isClientSide) return InteractionResult.SUCCESS;
        if (!(context.getPlayer() instanceof ServerPlayer player) || !(context.getLevel() instanceof ServerLevel level))
            return InteractionResult.PASS;
        var tag = stack.getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA,
                net.minecraft.world.item.component.CustomData.EMPTY).copyTag();
        var address = new FreightAddress(level, context.getClickedPos());
        var ledger = FreightData.get(level.getServer());
        var port = ledger.port(address);
        if (port != null && player.isShiftKeyDown() && OrbitalFreight.at(level.getServer(), address) != null
                && (!port.sending || tag.hasUUID("ShuttleTarget"))) {
            return shuttle(stack, player, ledger, port, tag);
        }
        if (port != null) {
            if (port.sending ? !port.authorizes(player.getUUID()) : !port.owner.equals(player.getUUID()))
                return reply(player, "denied", false);
            if (port.sending) {
                tag.putUUID("Source", port.id);
                stack.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(tag));
                return reply(player, "source_saved", true);
            }
            var source = tag.hasUUID("Source") ? ledger.port(tag.getUUID("Source")) : null;
            if (tag.hasUUID("Freighter")) {
                boolean linked = ledger.linkFreighter(level.getServer(), source, port, player.getUUID(), tag.getUUID("Freighter"));
                if (linked) {
                    tag.remove("Freighter");
                    stack.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(tag));
                }
                return reply(player, linked ? "freighter_linked" : "freighter_link_rejected", linked);
            }
            var carrier = tag.contains("Carrier") ? FreightAddress.read(tag.getCompound("Carrier")) : null;
            if (source == null || carrier == null) return reply(player, "select_both", false);
            var type = tag.getBoolean("Elevator") ? FreightData.Transport.ELEVATOR : FreightData.Transport.ROCKET;
            var ground = carrier.level(level.getServer());
            if (ground == null || !ground.dimension().equals(Level.OVERWORLD)) return reply(player, "denied", false);
            if (type == FreightData.Transport.ROCKET && !TelemetryAssets.controls(ground, carrier.pos(), player.getUUID()))
                return reply(player, "denied", false);
            if (type == FreightData.Transport.ELEVATOR && !ElevatorRoutes.owned(ground, carrier.pos(), player.getUUID()))
                return reply(player, "denied", false);
            if (!ledger.compatible(level.getServer(), source, port, player.getUUID(), carrier, type))
                return reply(player, "link_incompatible", false);
            if (!ledger.link(source, port, player.getUUID(), carrier, type, tag.getBoolean("Backup"))) return reply(player, "link_rejected", false);
            return reply(player, "linked", true);
        }
        if (MetaMachine.getMachine(level, address.pos()) instanceof cn.minerealms.ImmersiveAstra.shipyard.OrbitalShipyardMachine yard
                && yard.yard() == cn.minerealms.ImmersiveAstra.shipyard.OrbitalShipyardTier.DRY_DOCK && yard.isFormed()) {
            var ship = ledger.availableFreighter(level, address, player.getUUID());
            if (ship == null) return reply(player, "freighter_unavailable", false);
            tag.putUUID("Freighter", ship);
            tag.remove("Carrier");
            tag.remove("ShuttleTarget");
            tag.remove("ShuttleToken");
            tag.remove("ShuttleSigned");
            stack.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(tag));
            player.displayClientMessage(Component.translatable("immersiveastra.freight.freighter_selected",
                    ship.toString().substring(0, 8)), true);
            return InteractionResult.CONSUME;
        }
        if (!level.dimension().equals(Level.OVERWORLD)) return InteractionResult.PASS;
        var machine = MetaMachine.getMachine(level, address.pos());
        if (machine instanceof LaunchComplexMachine pad && pad.freightCarrier() && pad.isFormed()) {
            if (!TelemetryAssets.controls(level, address.pos(), player.getUUID())) return reply(player, "denied", false);
            tag.remove("Freighter");
            tag.put("Carrier", address.save());
            tag.putBoolean("Elevator", false);
            tag.putBoolean("Backup", player.isShiftKeyDown());
            stack.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(tag));
            return reply(player, player.isShiftKeyDown() ? "backup_saved" : "carrier_saved", true);
        }
        if (machine instanceof ElevatorTerminalMachine && ElevatorRoutes.owned(level, address.pos(), player.getUUID())) {
            tag.remove("Freighter");
            tag.put("Carrier", address.save());
            tag.putBoolean("Elevator", true);
            tag.putBoolean("Backup", false);
            stack.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(tag));
            return reply(player, "carrier_saved", true);
        }
        return InteractionResult.PASS;
    }

    private static InteractionResult shuttle(net.minecraft.world.item.ItemStack stack, ServerPlayer player,
                                             FreightData ledger, FreightPort port, net.minecraft.nbt.CompoundTag tag) {
        var actor = player.getUUID();
        if (!port.owner.equals(actor)) return reply(player, "denied", false);
        UUID receiver = tag.hasUUID("ShuttleTarget") ? tag.getUUID("ShuttleTarget") : null;
        UUID token = tag.hasUUID("ShuttleToken") ? tag.getUUID("ShuttleToken") : null;
        if (port.sending) {
            if (receiver == null || token == null) return reply(player, "shuttle_start", false);
            if (tag.getBoolean("ShuttleSigned")) {
                if (!ledger.revokeShuttle(port, receiver, actor, token)) return reply(player, "denied", false);
                tag.remove("ShuttleSigned");
                tag.remove("ShuttleTarget");
                tag.remove("ShuttleToken");
                stack.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,
                    net.minecraft.world.item.component.CustomData.of(tag));
                return reply(player, "shuttle_revoked", true);
            }
            if (!ledger.approveShuttle(player.server, port, receiver, actor, token, tag.getBoolean("HeavyShuttle")))
                return reply(player, "shuttle_link_rejected", false);
            tag.putBoolean("ShuttleSigned", true);
            stack.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,
                    net.minecraft.world.item.component.CustomData.of(tag));
            return reply(player, "shuttle_source_signed", true);
        }
        if (port.id.equals(receiver) && tag.getBoolean("ShuttleSigned") && token != null) {
            boolean accepted = ledger.activateShuttle(player.server, port, actor, token);
            return reply(player, accepted ? "shuttle_linked" : "shuttle_link_rejected", accepted);
        }
        boolean heavy = port.id.equals(receiver) && !tag.getBoolean("HeavyShuttle");
        tag.putUUID("ShuttleTarget", port.id);
        tag.putUUID("ShuttleToken", UUID.randomUUID());
        tag.putBoolean("HeavyShuttle", heavy);
        tag.remove("ShuttleSigned");
        stack.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,
                    net.minecraft.world.item.component.CustomData.of(tag));
        return reply(player, heavy ? "shuttle_destination_heavy" : "shuttle_destination", true);
    }

    private static InteractionResult reply(ServerPlayer player, String key, boolean ok) {
        player.displayClientMessage(Component.translatable("immersiveastra.freight." + key), true);
        return ok ? InteractionResult.CONSUME : InteractionResult.FAIL;
    }
}
