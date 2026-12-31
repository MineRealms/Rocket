package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/** Stored in ForgeData on the deployed entity; the next deployment establishes new ownership. */
final class VehicleRecovery {
    private static final String OWNER = "AstraVehicleOwner";
    private VehicleRecovery() {}

    static void claim(Entity craft, Player player) {
        var data = craft.getPersistentData();
        if (!data.hasUUID(OWNER)) data.putUUID(OWNER, player.getUUID());
    }

    static boolean recover(Entity craft, Player player) {
        if (!(craft instanceof Aircraft || craft instanceof ArmoredVehicle)
                || craft.isRemoved() || craft.level().isClientSide || craft.level() != player.level()
                || player.isSpectator() || !player.isAlive() || craft.distanceToSqr(player) > 36
                || !player.mayBuild() || !craft.level().mayInteract(player, craft.blockPosition())
                || craft.isVehicle() && (craft.getFirstPassenger() != player || craft.getPassengers().size() > 1)
                || !craft.hasPassenger(player) && (player.isPassenger() || !player.hasLineOfSight(craft))) return false;
        var data = craft.getPersistentData();
        if (!data.hasUUID(OWNER) || !data.getUUID(OWNER).equals(player.getUUID())) {
            player.displayClientMessage(Component.translatable("vehicle.immersiveastra.owner_only"), true);
            return false;
        }
        int slot = player.getInventory().getFreeSlot();
        if (slot < 0) {
            player.displayClientMessage(Component.translatable("vehicle.immersiveastra.pack_full"), true);
            return false;
        }
        var kit = craft.getPickResult();
        if (kit == null || kit.isEmpty()) return false;
        craft.ejectPassengers();
        craft.discard();
        player.getInventory().setItem(slot, kit);
        player.getInventory().setChanged();
        player.displayClientMessage(Component.translatable("vehicle.immersiveastra.recovered", kit.getHoverName()), true);
        return true;
    }
}
