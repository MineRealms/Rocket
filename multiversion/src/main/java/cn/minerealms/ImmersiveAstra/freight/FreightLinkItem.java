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
        if (port != null) {
            if (port.sending ? !port.authorizes(player.getUUID()) : !port.owner.equals(player.getUUID()))
                return reply(player, "denied", false);
            if (port.sending) {
                tag.putUUID("Source", port.id);
                stack.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(tag));
                return reply(player, "source_saved", true);
            }
            var source = tag.hasUUID("Source") ? ledger.port(tag.getUUID("Source")) : null;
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
        if (!level.dimension().equals(Level.OVERWORLD)) return InteractionResult.PASS;
        var machine = MetaMachine.getMachine(level, address.pos());
        if (machine instanceof LaunchComplexMachine pad && pad.freightCarrier() && pad.isFormed()) {
            if (!TelemetryAssets.controls(level, address.pos(), player.getUUID())) return reply(player, "denied", false);
            tag.put("Carrier", address.save());
            tag.putBoolean("Elevator", false);
            tag.putBoolean("Backup", player.isShiftKeyDown());
            stack.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(tag));
            return reply(player, player.isShiftKeyDown() ? "backup_saved" : "carrier_saved", true);
        }
        if (machine instanceof ElevatorTerminalMachine && ElevatorRoutes.owned(level, address.pos(), player.getUUID())) {
            tag.put("Carrier", address.save());
            tag.putBoolean("Elevator", true);
            tag.putBoolean("Backup", false);
            stack.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(tag));
            return reply(player, "carrier_saved", true);
        }
        return InteractionResult.PASS;
    }

    private static InteractionResult reply(ServerPlayer player, String key, boolean ok) {
        player.displayClientMessage(Component.translatable("immersiveastra.freight." + key), true);
        return ok ? InteractionResult.CONSUME : InteractionResult.FAIL;
    }
}
