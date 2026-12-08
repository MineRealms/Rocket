package cn.minerealms.ImmersiveAstra.rocket;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import net.minecraft.world.entity.Entity;
import net.minecraftforge.event.entity.EntityMountEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Mod.EventBusSubscriber(modid=ExampleMod.MODID)
public final class RocketEvents {
    private static final ThreadLocal<Map<UUID, UUID>> INTERNAL_DISMOUNTS = ThreadLocal.withInitial(HashMap::new);
    private RocketEvents() {}
    public static void withAuthorizedDismount(RocketEntity rocket, Runnable operation) {
        Map<UUID,UUID> scopes = INTERNAL_DISMOUNTS.get();
        Map<UUID,UUID> previous=new HashMap<>();
        for(Entity passenger:rocket.getPassengers())previous.put(passenger.getUUID(),scopes.put(passenger.getUUID(),rocket.flightId()));
        try{operation.run();}finally{
            previous.forEach((rider,flight)->{if(flight==null)scopes.remove(rider);else scopes.put(rider,flight);});
            if(scopes.isEmpty())INTERNAL_DISMOUNTS.remove();
        }
    }
    @SubscribeEvent public static void mount(EntityMountEvent event) {
        if(event.isDismounting()&&(event.getEntityBeingMounted() instanceof cn.minerealms.ImmersiveAstra.lunar.LunarCraftEntity||event.getEntityBeingMounted() instanceof cn.minerealms.ImmersiveAstra.hv.HvRocketEntity h&&h.vehicle()==cn.minerealms.ImmersiveAstra.hv.HvVehicle.C20)){
            if(!event.getEntityMounting().level().isClientSide&&event.getEntityMounting().isAlive()&&!event.getEntityBeingMounted().isRemoved()&&!cn.minerealms.ImmersiveAstra.lunar.SpaceTransit.internal())event.setCanceled(true);return;
        }
        if(!event.isDismounting() || !(event.getEntityBeingMounted() instanceof RocketEntity rocket) || !rocket.isPrimaryCraft())return;
        Entity rider=event.getEntityMounting();
        if(!rider.isAlive() || rider.isRemoved() || rocket.isRemoved())return;
        if(rocket.flightId().equals(INTERNAL_DISMOUNTS.get().get(rider.getUUID())))return;
        event.setCanceled(true);
    }
}
