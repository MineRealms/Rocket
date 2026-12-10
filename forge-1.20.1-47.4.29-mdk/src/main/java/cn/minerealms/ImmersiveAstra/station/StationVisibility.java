package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.core.station.StationRegions;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.EntityItemPickupEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;

/** Immutable reservations are published on the server thread before outbound packet filtering. */
@Mod.EventBusSubscriber(modid=ExampleMod.MODID)
public final class StationVisibility {
    private record Reservations(ResourceKey<Level> host,int version,Map<Integer,Set<UUID>> access){}
    private static final Reservations EMPTY=new Reservations(null,-1,Map.of());
    private static volatile Reservations reservations=EMPTY;
    private static Map<UUID, StationParty> parties = Map.of();
    private static List<StationData.Station> sharedStations = List.of();
    private StationVisibility(){}
    public static boolean isStationHost(Level level) { return level.dimension().equals(reservations.host()); }
    public static void publish(MinecraftServer server){
        var host=StationService.host(server);
        var data=StationData.get(server);
        boolean changed = !host.equals(reservations.host()) || data.reservationVersion() != reservations.version();
        if (changed) sharedStations = data.all().stream().filter(s -> s.sharedTeam() != null).toList();
        if (!changed && sharedStations.isEmpty()) return;
        var current = new HashMap<UUID, StationParty>();
        for (var station : sharedStations) current.computeIfAbsent(station.owner, StationParty::of);
        if (!changed && current.equals(parties)) return;
        parties = Map.copyOf(current);
        Map<Integer,Set<UUID>> next=new HashMap<>();
        for(var station:data.all()){
            var access = station.visitors();
            var party = parties.get(station.owner);
            if (station.sharedTeam() != null && party != null && station.sharedTeam().equals(party.id())) {
                access.addAll(party.members());
            }
            next.put(station.slot,Set.copyOf(access));
        }
        reservations=new Reservations(host,data.reservationVersion(),Map.copyOf(next));
    }
    public static boolean visible(ServerPlayer player,double x,double z){
        var snapshot=reservations;
        if(!player.level().dimension().equals(snapshot.host()))return true;
        int slot=StationRegions.slotAt(player.getX(),player.getZ());
        return slot>=0&&slot==StationRegions.slotAt(x,z)&&snapshot.access().getOrDefault(slot,Set.of()).contains(player.getUUID());
    }
    private static boolean visible(ServerPlayer player,BlockPos pos){
        return visible(player,pos.getX(),pos.getZ());
    }
    public static boolean tracks(ServerPlayer player,Entity entity){
        return entity==player||entity!=null&&entity.level()==player.level()&&visible(player,entity.getX(),entity.getZ());
    }
    private static boolean visibleEntity(ServerPlayer player,int id){
        return id==player.getId()||tracks(player,player.level().getEntity(id));
    }
    public static boolean packet(ServerPlayer player,Packet<?> packet){
        if(!player.level().dimension().equals(reservations.host()))return true;
        if(packet instanceof ClientboundLevelChunkWithLightPacket p)return visible(player,p.getX()*16d+8,p.getZ()*16d+8);
        if(packet instanceof ClientboundLightUpdatePacket p)return visible(player,p.getX()*16d+8,p.getZ()*16d+8);
        if(packet instanceof ClientboundBlockUpdatePacket p)return visible(player,p.getPos());
        if(packet instanceof ClientboundBlockEntityDataPacket p)return visible(player,p.getPos());
        if(packet instanceof ClientboundBlockEventPacket p)return visible(player,p.getPos());
        if(packet instanceof ClientboundBlockDestructionPacket p)return visible(player,p.getPos());
        if(packet instanceof ClientboundLevelEventPacket p)return visible(player,p.getPos());
        if(packet instanceof ClientboundSectionBlocksUpdatePacket p){
            boolean[] allowed={true};
            p.runUpdates((pos,state)->{if(allowed[0]&&!visible(player,pos))allowed[0]=false;});
            return allowed[0];
        }
        if(packet instanceof ClientboundAddEntityPacket p)return visible(player,p.getX(),p.getZ());
        if(packet instanceof ClientboundAddPlayerPacket p)return visible(player,p.getX(),p.getZ());
        if(packet instanceof ClientboundSoundPacket p)return visible(player,p.getX(),p.getZ());
        if(packet instanceof ClientboundSoundEntityPacket p)return visibleEntity(player,p.getId());
        if(packet instanceof ClientboundLevelParticlesPacket p)return visible(player,p.getX(),p.getZ());
        if(packet instanceof ClientboundExplodePacket p)
            return visible(player,p.getX(),p.getZ())&&p.getToBlow().stream().allMatch(pos->visible(player,pos));
        if(packet instanceof ClientboundMoveEntityPacket p)return tracks(player,p.getEntity(player.level()));
        if(packet instanceof ClientboundTeleportEntityPacket p)return visible(player,p.getX(),p.getZ());
        if(packet instanceof ClientboundSetEntityDataPacket p)return visibleEntity(player,p.id());
        if(packet instanceof ClientboundSetEntityMotionPacket p)return visibleEntity(player,p.getId());
        if(packet instanceof ClientboundSetEquipmentPacket p)return visibleEntity(player,p.getEntity());
        if(packet instanceof ClientboundEntityEventPacket p)return tracks(player,p.getEntity(player.level()));
        if(packet instanceof ClientboundRotateHeadPacket p)return tracks(player,p.getEntity(player.level()));
        if(packet instanceof ClientboundTakeItemEntityPacket p)return visibleEntity(player,p.getItemId())&&visibleEntity(player,p.getPlayerId());
        if(packet instanceof ClientboundSetPassengersPacket p)
            return visibleEntity(player,p.getVehicle())&&Arrays.stream(p.getPassengers()).allMatch(id->visibleEntity(player,id));
        if(packet instanceof ClientboundBundlePacket p){for(Packet<?> sub:p.subPackets())if(!packet(player,sub))return false;}
        return true;
    }

    private static boolean canBuild(ServerPlayer player, BlockPos pos) {
        if (!isStationHost(player.level())) return true;
        var station = StationService.current(player);
        return station != null && station.contains(pos.getX(), pos.getZ())
                && (station.isElevator() ? station.accessible(player.getUUID()) : station.canBuild(player.getUUID()));
    }

    private record OpenMenu(UUID station, int menu, int rights) {}
    private static final Map<ServerPlayer, OpenMenu> openMenus = new WeakHashMap<>();

    private static int menuRights(StationData.Station station, UUID player) {
        return (station.accessible(player) ? 1 : 0) | (station.canBuild(player) ? 2 : 0)
                | (station.canDock(player) ? 4 : 0) | (station.canAccessCargo(player) ? 8 : 0);
    }

    @SubscribeEvent public static void menuOpened(net.minecraftforge.event.entity.player.PlayerContainerEvent.Open event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var station = StationService.current(player);
        if (station != null && !station.isElevator() && !station.owns(player.getUUID())) {
            openMenus.put(player, new OpenMenu(station.id, event.getContainer().containerId, menuRights(station, player.getUUID())));
        }
    }

    static void validateMenu(ServerPlayer player) {
        var opening = openMenus.get(player);
        if (opening == null) return;
        if (player.containerMenu.containerId != opening.menu) {
            openMenus.remove(player);
            return;
        }
        var station = StationService.current(player);
        if (station == null || !station.id.equals(opening.station)
                || (menuRights(station, player.getUUID()) & opening.rights) != opening.rights) {
            openMenus.remove(player);
            player.closeContainer();
        }
    }

    private static boolean dimmer(PlayerInteractEvent event) {
        return event.getItemStack().is(cn.minerealms.ImmersiveAstra.station.lighting.StationLighting.DIMMER.get());
    }

    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.HIGHEST)
    public static void rightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !isStationHost(player.level())) return;
        var station = StationService.current(player);
        var pos = event.getPos();
        UUID actor = player.getUUID();
        if (station == null || !station.contains(pos.getX(), pos.getZ()) || !station.accessible(actor)) {
            event.setCanceled(true);
            return;
        }
        if (station.isElevator()) return;
        if (dimmer(event) && station.canAdjustLighting(actor)) {
            event.setUseBlock(net.minecraftforge.eventbus.api.Event.Result.DENY);
            return;
        }
        if (station.canBuild(actor)) return;
        var state = player.level().getBlockState(pos);
        boolean door = state.is(net.minecraft.world.level.block.Blocks.IRON_DOOR)
                || state.is(StationBlocks.BULKHEAD.get())
                || state.is(cn.minerealms.ImmersiveAstra.station.airlock.AirlockBlocks.CONTROLLER.get())
                || state.is(cn.minerealms.ImmersiveAstra.station.airlock.AirlockBlocks.PANEL.get())
                || state.is(cn.minerealms.ImmersiveAstra.station.airlock.AirlockBlocks.FRAME.get());
        boolean core = pos.equals(station.core())
                && net.minecraftforge.fml.ModList.get().isLoaded("gtceu")
                && com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(player.level(), pos) instanceof StationMachine;
        if ((door || core) && event.getItemStack().isEmpty()) {
            event.setUseItem(net.minecraftforge.eventbus.api.Event.Result.DENY);
        } else {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.HIGHEST)
    public static void leftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || canBuild(player, event.getPos())) return;
        var station = StationService.current(player);
        if (station != null && station.contains(event.getPos().getX(), event.getPos().getZ())
                && dimmer(event) && station.canAdjustLighting(player.getUUID())) return;
        event.setCanceled(true);
    }

    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.HIGHEST)
    public static void rightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !isStationHost(player.level())) return;
        var station = StationService.current(player);
        if (station == null || !station.accessible(player.getUUID())) { event.setCanceled(true); return; }
        if (station.isElevator() || station.canBuild(player.getUUID())) return;
        var item = event.getItemStack();
        if (item.isEdible() || item.is(StationEquipment.EVA_THRUSTER.get()) || item.is(StationEquipment.DIAGNOSTIC.get())
                || dimmer(event) && station.canAdjustLighting(player.getUUID())) return;
        event.setCanceled(true);
    }

    @SubscribeEvent public static void breakBlock(BlockEvent.BreakEvent event) {
        if (event.getPlayer() instanceof ServerPlayer player && !canBuild(player, event.getPos())) event.setCanceled(true);
    }

    @SubscribeEvent public static void placeBlock(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        if (!canBuild(player, event.getPos()) || event instanceof BlockEvent.EntityMultiPlaceEvent multi
                && multi.getReplacedBlockSnapshots().stream().anyMatch(snapshot -> !canBuild(player, snapshot.getPos()))) {
            event.setCanceled(true);
        }
    }

    private static boolean mayInteract(ServerPlayer player, Entity target) {
        if (!tracks(player, target)) return false;
        if (!isStationHost(player.level())) return true;
        var station = StationService.current(player);
        if (station == null || !station.accessible(player.getUUID())) return false;
        if (station.isElevator() || station.owns(player.getUUID())) return true;
        // The vehicle checks the flight's own crew list, pilot and freight permissions.
        return target instanceof cn.minerealms.ImmersiveAstra.hv.HvRocketEntity
                || target instanceof cn.minerealms.ImmersiveAstra.hv.HvControlEntity controls && controls.role() == 3;
    }

    @SubscribeEvent public static void interact(PlayerInteractEvent.EntityInteract event) {
        if (event.getEntity() instanceof ServerPlayer player && !mayInteract(player, event.getTarget())) event.setCanceled(true);
    }

    @SubscribeEvent public static void interactSpecific(PlayerInteractEvent.EntityInteractSpecific event) {
        if (event.getEntity() instanceof ServerPlayer player && !mayInteract(player, event.getTarget())) event.setCanceled(true);
    }

    @SubscribeEvent public static void attack(AttackEntityEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var target = event.getTarget();
        var station = StationService.current(player);
        boolean protectedVehicle = station != null && !station.isElevator() && !station.owns(player.getUUID())
                && (target instanceof cn.minerealms.ImmersiveAstra.hv.HvRocketEntity
                || target instanceof cn.minerealms.ImmersiveAstra.hv.HvControlEntity
                || target instanceof cn.minerealms.ImmersiveAstra.lunar.LunarCraftEntity
                || target instanceof net.minecraft.world.entity.player.Player);
        if (protectedVehicle || !tracks(player, target) || !canBuild(player, target.blockPosition())) event.setCanceled(true);
    }

    @SubscribeEvent public static void pickup(EntityItemPickupEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var station = StationService.current(player);
        if (!tracks(player, event.getItem()) || station != null && !station.isElevator() && !station.canBuild(player.getUUID())
                && !station.canAccessCargo(player.getUUID()) && event.getItem().getOwner() != player) event.setCanceled(true);
    }

    public static void clear() {
        openMenus.clear();
        reservations = EMPTY;
        sharedStations = List.of();
        parties = Map.of();
    }
}
