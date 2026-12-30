package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.station.*;
import cn.minerealms.ImmersiveAstra.expedition.Expeditions;
import net.minecraft.server.level.*;
import net.minecraft.core.*;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.chat.Component;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import java.util.UUID;

public final class VesselHooks {
    private VesselHooks() {}
    public static void register(IEventBus bus){
        IEventBus events=net.minecraftforge.common.MinecraftForge.EVENT_BUS;
        events.addListener((net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent event)->{
            if(event.getEntity() instanceof ServerPlayer p)VesselRescue.rejoin(p);
        });
        events.addListener((net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent event)->{
            if(event.getEntity() instanceof ServerPlayer p)VesselDocks.logout(p);
        });
        events.addListener((PlayerInteractEvent.RightClickBlock e)->{
            if(e.getHand()!=InteractionHand.MAIN_HAND||!(e.getEntity() instanceof ServerPlayer p))return;
            if(p.isShiftKeyDown()){
                if(!p.getMainHandItem().isEmpty()||!p.level().dimension().equals(Vessels.WORLD)
                        ||!CabinCargo.glass(p.level().getBlockState(e.getPos())))return;
                if(!CabinCargo.open(p,Vessels.aboard(p),e.getPos()))Vessels.tell(p,"denied");
                e.setCanceled(true);
                e.setCancellationResult(InteractionResult.SUCCESS);
            }else if(VesselDocks.interact(p,e.getPos())){
                e.setCanceled(true);
                e.setCancellationResult(InteractionResult.SUCCESS);
            }
        });
        events.addListener((BlockEvent.BreakEvent e)->{
            if(e.getLevel() instanceof ServerLevel l&&VesselDocks.occupied(l,e.getPos()))e.setCanceled(true);
        });
    }
    static cn.minerealms.ImmersiveAstra.core.celestial.PlanetEnvironment.Sample beltLight(){
        return cn.minerealms.ImmersiveAstra.platform.forge.CelestialService.environment(
                cn.minerealms.ImmersiveAstra.expedition.Expeditions.BELT.location());
    }
    // Distinct, unprivileged machine identity. Never put an offline owner's
    // profile in the protection event or insert the actor into the player list.
    static ServerPlayer shiftOperator(ServerLevel outside,UUID shipId){
        UUID id=UUID.nameUUIDFromBytes(("ia:drill:"+shipId).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return new net.minecraftforge.common.util.FakePlayer(outside,new com.mojang.authlib.GameProfile(id,"[IA-Drill]"));
    }
    static UUID station(ServerLevel l,BlockPos at,UUID actor,boolean build,boolean cargo){
        if(!l.dimension().equals(cn.minerealms.ImmersiveAstra.station.StationService.host(l.getServer()))||l.dimension().equals(Expeditions.BELT))return null;
        var site=StationData.get(l.getServer()).at(at.getX(),at.getZ());
        if(site==null||!(!site.isElevator()&&site.canVisit()&&site.travel==StationData.Travel.IDLE)||!site.orbiting("earth")
            ||!site.canDock(actor)||build&&!site.canBuild(actor)
            ||cargo&&!site.canAccessCargo(actor))return null;
        return site.id;
    }
    static ItemStack named(ItemStack item,Component label){
        item.setHoverName(label);
        return item;
    }
}
