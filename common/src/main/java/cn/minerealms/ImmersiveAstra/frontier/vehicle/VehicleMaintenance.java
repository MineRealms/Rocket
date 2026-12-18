package cn.minerealms.ImmersiveAstra.frontier.vehicle;

import cn.minerealms.ImmersiveAstra.frontier.biology.BioResources;
import cn.minerealms.ImmersiveAstra.propulsion.OrbitalDriveParts;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

final class VehicleMaintenance {
    private static final String OWNER="AstraVehicleOwner";
    private VehicleMaintenance() {}

    static void claim(Entity craft,Player player){
        if(!craft.getPersistentData().hasUUID(OWNER))craft.getPersistentData().putUUID(OWNER,player.getUUID());
    }

    static boolean allowed(Entity craft,Player player){
        var data=craft.getPersistentData();
        return !data.hasUUID(OWNER) || data.getUUID(OWNER).equals(player.getUUID());
    }

    // Zero means the interaction was handled without spending an item. Negative passes through to boarding.
    static float repair(Entity craft,Player player,float current,float maximum,boolean parked){
        var stack=player.getMainHandItem();
        if(!player.isShiftKeyDown())return -1;
        float fraction=stack.is(OrbitalDriveParts.HULL_PATCH.get())?.25f:stack.is(BioResources.COMPOUND.get())?.1f:0;
        if(fraction==0)return -1;
        if(craft.level().isClientSide || craft.isRemoved() || craft.isVehicle() || player.isSpectator()
                || !player.isAlive() || !player.mayBuild() || player.level()!=craft.level() || player.distanceToSqr(craft)>36
                || !craft.level().mayInteract(player,craft.blockPosition()) || !player.hasLineOfSight(craft))return 0;
        if(!allowed(craft,player) || !parked || current>=maximum){
            String key=!allowed(craft,player)?"owner_only":!parked?"park":"intact";
            player.displayClientMessage(Component.translatable("vehicle.immersiveastra."+key),true);
            return 0;
        }
        claim(craft,player);
        float result=Math.min(maximum,current+maximum*fraction);
        if(!player.getAbilities().instabuild)stack.shrink(1);
        player.displayClientMessage(Component.translatable("vehicle.immersiveastra.repaired",
                (int)Math.ceil(result),(int)maximum),true);
        return result;
    }
}
