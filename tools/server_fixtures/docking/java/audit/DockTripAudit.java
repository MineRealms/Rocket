package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.belt.salvage.SalvageAudit;
import cn.minerealms.ImmersiveAstra.docking.DockContent;
import cn.minerealms.ImmersiveAstra.docking.DockLayout;
import cn.minerealms.ImmersiveAstra.docking.gt.DockMachines;
import cn.minerealms.ImmersiveAstra.expedition.Expeditions;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.WorkableTieredMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.Objects;
import java.util.UUID;

/** Actual server ticks, station claim, GT port and GT machine in the unchanged interior. */
public final class DockTripAudit {
    private static final int TIER=5;
    private static final long LEG_EU=500_000L*TIER;
    private static final BlockPos FURNACE=new BlockPos(1,-2,2);
    private static ServerLevel home,belt,inside;
    private static ServerPlayer pilot;
    private static BlockPos controller,shoreInput,obstacle,plot;
    private static VesselLedger.Ship ship;
    private static UUID id;
    private static Vec3 stopped;
    private static int step,since,waited,processed;
    private static long initialEU;
    private static Processing processing;

    private static void require(boolean ok,String detail){
        if(!ok)throw new AssertionError("DOCK_TRIP "+detail);
    }

    private static void checkpoint(String detail){
        System.out.println("DOCK_TRIP PASS "+detail);
    }

    private static void pulse(MinecraftServer server){
        // Tick through the real Vessels event. This fixture only observes the single projection.
        var view=ship.view;
        require(view!=null&&view.getUUID().equals(id),"projection vanished or changed identity");
        require(home.getEntity(id)!=null ^ belt.getEntity(id)!=null,"expected exactly one exterior");
        require(view.level()==(belt.getEntity(id)!=null?belt:home),"ledger and exterior disagree");
        require(plot.equals(Vessels.plot(server,id))&&pilot.serverLevel()==inside,"plot or passenger migrated");
        if(processing!=null&&!VesselNavigation.locked(ship))
            require(processing.delivered()==0,"shore received cargo before hard lock");
    }

    private static WorkableTieredMachine furnace(){
        var machine=MetaMachine.getMachine(inside,plot.offset(FURNACE));
        require(machine instanceof WorkableTieredMachine,"missing live GT furnace");
        return (WorkableTieredMachine)machine;
    }

    public static boolean tick(MinecraftServer server,int tick,String mode) throws Exception {
        if(tick<24||!mode.equals("dockTrip")&&!mode.equals("vesselProcessing"))return false;
        require(server.isSameThread(),"off server thread");
        if(shoreInput!=null&&MetaMachine.getMachine(home,shoreInput) instanceof EnergyHatchPartMachine hatch)
            hatch.energyContainer.addEnergy(hatch.energyContainer.getEnergyCanBeInserted());
        require(step==0||tick-since<1600,"timeout step="+step+" status="+
                (ship==null?"construction":VesselNavigation.status(ship))+" pose="+(ship==null?"":ship.origin));
        switch(step){
            case 0 -> {
                home=DockTripSite.level(server);
                belt=Objects.requireNonNull(server.getLevel(Expeditions.BELT));
                inside=Objects.requireNonNull(Vessels.interior(server));
                pilot=SalvageAudit.make(home,"AutoDockPilot");
                pilot.setGameMode(GameType.CREATIVE);
                pilot.getAbilities().flying=true;
                controller=DockTripSite.setup(home,pilot).east(96);
                for(int x=-2;x<=2;x++)for(int z=-2;z<=2;z++)
                    home.getChunkAt(controller.offset(x*16,0,z*16));
                home.setChunkForced(controller.getX()>>4,controller.getZ()>>4,true);
                pilot.setPos(Vec3.atBottomCenterOf(controller).add(0,0,-3));
                pilot.setOldPosAndRot();
                DockRig.build(home,controller,TIER,Direction.SOUTH);
                var socket=DockLayout.station().entrySet().stream().filter(entry->entry.getValue().equals("energy"))
                        .findFirst().orElseThrow().getKey();
                shoreInput=DockLayout.origin(controller,Direction.SOUTH).offset(socket);
                step=1;
            }
            case 1 -> {
                if(!DockMachines.ready(home,controller,TIER)
                        ||VesselHooks.station(home,controller,pilot.getUUID(),true,false)==null)return false;
                var anchor=DockLayout.origin(controller,Direction.SOUTH);
                for(var at:BlockPos.betweenClosed(anchor.offset(-4,-4,-7),anchor.offset(4,4,4)))
                    require(Vessels.build(pilot,at)&&home.getBlockState(at).isAir(),
                            "initial hull cell unavailable at "+at.toShortString()+": "+home.getBlockState(at));
                require(VesselDocks.initialize(pilot,controller,TIER),"commission failed after the port and all hull cells cleared");
                ship=Vessels.log(server).ships.values().stream()
                        .filter(s->controller.equals(s.portPos)&&s.phase==VesselLedger.Phase.LIVE).findFirst().orElse(null);
                require(ship!=null,"could not initialize the formed UHV port");
                plot=ship.plot;id=ship.id;
                checkpoint("real formed UHV port commissioned at "+controller);
                step=2;
            }
            case 2 -> {
                if(ship.view==null||Vessels.navigationDrive(inside,ship)<TIER)return false;
                require(Vessels.enter(pilot,id),"could not board the new ship");
                pilot.setGameMode(GameType.SURVIVAL);
                pilot.setPos(Vec3.atBottomCenterOf(plot.offset(0,0,2)));
                pilot.setOldPosAndRot();
                boolean factory=mode.equals("vesselProcessing");
                var block=BuiltInRegistries.BLOCK.get(ResourceLocation.parse(factory
                        ? "gtceu:iv_electric_furnace" : "gtceu:lv_electric_furnace"));
                require(block!=Blocks.AIR&&inside.getBlockState(plot.offset(FURNACE)).isAir(),"missing cargo fixture space");
                inside.setBlockAndUpdate(plot.offset(FURNACE),block.defaultBlockState());
                var furnace=furnace();
                furnace.setOwnerUUID(pilot.getUUID());
                furnace.energyContainer.setEnergyStored(furnace.energyContainer.getEnergyCapacity());
                if(factory)processing=new Processing();
                else furnace.importItems.setStackInSlot(0,new ItemStack(Items.POTATO,6));
                step=3;
            }
            case 3 -> {
                var furnace=furnace();
                if(!ship.cells.containsKey(FURNACE))return false;
                if(processing==null ? furnace.getRecipeLogic().getProgress()<2 : !processing.loaded())return false;
                require(VesselNavigation.locked(ship),"initial lock missing");
                initialEU=ship.energy;
                require(initialEU>=2*LEG_EU,"insufficient initial EU for round trip");
                require(!pilot.isCreative()&&VesselNavigation.request(pilot,ship,VesselNavigation.Action.BELT),
                        "authorized survival pilot denied departure: "+VesselNavigation.label(ship)
                                +" aboard="+(Vessels.aboard(pilot)==ship)+" helm="+ship.systems.helmNear(ship,pilot)
                                +" drive="+Vessels.navigationDrive(inside,ship)+" EU="+ship.energy+" pilot="+pilot.position());
                require(!VesselNavigation.request(pilot,ship,VesselNavigation.Action.BELT),"double departure accepted");
                step=4;
            }
            case 4 -> {
                pulse(server);
                if(VesselNavigation.status(ship).stage()!=VesselNavigation.Stage.ASCEND_LOW)return false;
                require(!Vessels.exit(pilot)&&!Vessels.control(pilot,id,new Vec3(1,0,0),Vec3.ZERO,false),
                        "automatic launch accepted an unsafe exit or manual thrust");
                var top=ship.body.bounds(ship.origin,ship.body.attitude).maxY;
                obstacle=BlockPos.containing(ship.origin.x,top+2,ship.origin.z);
                require(home.getBlockState(obstacle).isAir(),"launch pillar already blocked");
                home.setBlockAndUpdate(obstacle,Blocks.OBSIDIAN.defaultBlockState());
                step=5;
            }
            case 5 -> {
                pulse(server);
                if(!VesselNavigation.status(ship).reason().equals("path_obstructed"))return false;
                if(stopped==null)stopped=ship.origin;
                require(ship.origin.equals(stopped)&&home.getBlockState(obstacle).is(Blocks.OBSIDIAN),"ship did not stop at the obstruction");
                if(++waited<8)return false;
                home.removeBlock(obstacle,false);
                checkpoint("continuous ascent protected an unexpected obstacle and correctly waited");
                step=6;
            }
            case 6 -> {
                pulse(server);
                if(processing!=null)processing.inFlight();
                if(VesselNavigation.engaged(ship)||ship.view.level()!=belt)return false;
                require(ship.origin.y==176&&VesselNavigation.reserve(ship)==LEG_EU,"bad belt arrival position or return reserve");
                require(ship.energy<=initialEU&&ship.energy>=LEG_EU,"bad energy after handoff");
                var restored=VesselLedger.Ship.from(ship.data());
                require(restored.id.equals(id)&&restored.plot.equals(plot)&&restored.world.equals(ship.world)
                        &&restored.energy==ship.energy&&VesselNavigation.reserve(restored)==LEG_EU,"belt checkpoint changed owner, pose or energy");
                require(furnace().getOwnerUUID().equals(pilot.getUUID()),"lost GT owner");
                if(processing!=null)processing.queueDelivery();
                else {
                    processed=furnace().exportItems.getStackInSlot(0).getCount();
                    require(processed>0&&furnace().exportItems.getStackInSlot(0).is(Items.BAKED_POTATO),"GT did not work in flight");
                }
                checkpoint("outbound handoff kept the UUID, GT machine, pilot, and return EU");
                require(VesselNavigation.request(pilot,ship,VesselNavigation.Action.RETURN),"return refused");
                step=7;
            }
            case 7 -> {
                pulse(server);
                if(VesselNavigation.status(ship).stage()!=VesselNavigation.Stage.QUEUE||ship.view.level()!=home)return false;
                require(!VesselNavigation.locked(ship)&&VesselNavigation.reserve(ship)==0,"return committed an early lock or charged twice");
                require(ship.origin.distanceTo(Vec3.atCenterOf(ship.source))>=10,"return skipped the queue point");
                obstacle=DockLayout.origin(controller,Direction.SOUTH).offset(0,4,3);
                require(home.getBlockState(obstacle).isAir(),"return corridor already blocked");
                home.setBlockAndUpdate(obstacle,Blocks.OBSIDIAN.defaultBlockState());
                stopped=null;waited=0;
                step=8;
            }
            case 8 -> {
                pulse(server);
                if(!VesselNavigation.status(ship).reason().equals("path_obstructed"))return false;
                if(stopped==null)stopped=ship.origin;
                require(!VesselNavigation.locked(ship)&&ship.origin.equals(stopped)
                        &&home.getBlockState(obstacle).is(Blocks.OBSIDIAN),"blocked approach advanced or committed a lock at "
                        +ship.origin+" after stopping at "+stopped+" with obstacle "+home.getBlockState(obstacle));
                if(++waited<8)return false;
                home.removeBlock(obstacle,false);
                checkpoint("reverse approach waited without removing the obstruction");
                step=9;
            }
            case 9 -> {
                pulse(server);
                if(!VesselNavigation.locked(ship))return false;
                require(VesselNavigation.coupling(ship)==1&&ship.origin.equals(Vec3.atCenterOf(ship.source)),"hard lock pose changed");
                if(processing==null)
                    require(furnace().exportItems.getStackInSlot(0).getCount()>=processed,"round-trip GT output decreased");
                require(home.getEntity(id)==ship.view&&belt.getEntity(id)==null,"duplicate or missing returned exterior");
                require(!Vessels.control(pilot,id,new Vec3(1,0,0),Vec3.ZERO,false),"locked thrust permitted");
                var same=VesselLedger.Ship.from(ship.data());
                require(VesselNavigation.locked(same)&&same.id.equals(id)&&same.plot.equals(plot),"lost saved hard lock");
                if(processing==null){
                    checkpoint("same ship hard locked at its home port with live GT output");
                    System.out.println("DOCK_TRIP COMPLETE");
                    return true;
                }
                step=10;
            }
            case 10 -> {
                pulse(server);
                require(VesselNavigation.locked(ship),"processing ship lost hard lock");
                if(!processing.settled())return false;
                step=11;
            }
            case 11 -> {
                pulse(server);
                require(VesselNavigation.locked(ship)&&processing.settled(),"repeated dock service changed the settled load");
                if(tick-since<40)return false;
                System.out.println("VESSEL_PROCESSING PASS one shore delivery after eight more cargo cycles");
                return true;
            }
            default -> throw new AssertionError("bad dock fixture state "+step);
        }
        since=tick;
        return false;
    }

    private static final class Processing {
        private static final BlockPos CARGO_MODULE=new BlockPos(0,-3,1);
        private static final BlockPos HOLD=new BlockPos(-1,-2,2);
        private final ItemBusPartMachine shoreSupply, shoreDelivery, shipSupply, shipDelivery;
        private Vec3 lastPose;
        private long recipeEU;
        private boolean started, madeInFlight;

        Processing(){
            var station=DockLayout.origin(controller,Direction.SOUTH);
            shoreSupply=DockRig.bus(home,station,new BlockPos(2,0,-12),Direction.SOUTH);
            shoreDelivery=DockRig.bus(home,station,new BlockPos(-2,0,-12),Direction.SOUTH);
            shipSupply=DockRig.bus(inside,plot,new BlockPos(2,0,-4),Direction.SOUTH);
            shipDelivery=DockRig.bus(inside,plot,new BlockPos(-2,0,-4),Direction.SOUTH);
            require(inside.setBlockAndUpdate(plot.offset(CARGO_MODULE),
                    DockContent.block("vessel_cargo_module_mk"+TIER).defaultBlockState()),"install processing cargo module");
            require(inside.getBlockState(plot.offset(HOLD)).isAir()
                    &&inside.setBlockAndUpdate(plot.offset(HOLD),Blocks.BARREL.defaultBlockState()),"install cargo hold");
            DockRig.putItem(shoreSupply,Items.POTATO,1);
        }

        private boolean loaded(){
            if(ship.systems.cargo<=0||!ship.cells.containsKey(HOLD)||DockRig.count(shipSupply,Items.POTATO)==0)return false;
            require(DockRig.count(shoreSupply,Items.POTATO)==0&&DockRig.count(shipSupply,Items.POTATO)==1,
                    "raw potato was not transferred exactly once");
            require(furnace().exportItems.getStackInSlot(0).isEmpty()&&delivered()==0,"unexpected product before departure");
            System.out.println("VESSEL_PROCESSING PASS dock loaded one raw potato into its ship input");
            return true;
        }

        private Container hold(){
            var blockEntity=inside.getBlockEntity(plot.offset(HOLD));
            require(blockEntity instanceof Container,"missing loaded cargo hold");
            return (Container)blockEntity;
        }

        private void inFlight(){
            boolean moving=lastPose!=null&&VesselNavigation.engaged(ship)&&!ship.origin.equals(lastPose);
            lastPose=ship.origin;
            if(!moving||madeInFlight)return;

            var machine=furnace();
            if(!started){
                recipeEU=machine.energyContainer.getEnergyStored();
                require(recipeEU>0,"processing machine lost its charged GT buffer");
                // Simulate the crew moving input out of the ship's intake bus.
                var raw=shipSupply.getInventory().extractItemInternal(0,1,false);
                require(raw.is(Items.POTATO)&&raw.getCount()==1&&machine.importItems.insertItemInternal(0,raw,false).isEmpty(),
                        "could not move loaded raw cargo to the GT machine");
                started=true;
                return;
            }
            if(machine.exportItems.getStackInSlot(0).isEmpty())return;
            require(machine.energyContainer.getEnergyStored()<recipeEU,"GT processing consumed no onboard EU");
            var product=machine.exportItems.extractItemInternal(0,1,false);
            require(product.is(Items.BAKED_POTATO)&&product.getCount()==1&&hold().isEmpty(),"incorrect in-flight output");
            hold().setItem(0,product);
            madeInFlight=true;
            System.out.println("VESSEL_PROCESSING PASS GT consumed EU and produced one baked potato while moving");
        }

        private void queueDelivery(){
            var held=hold().getItem(0);
            require(madeInFlight&&held.is(Items.BAKED_POTATO)&&held.getCount()==1&&delivered()==0,
                    "belt handoff lost, duplicated, or prematurely unloaded the processed cargo");
            // Simulate the crew moving finished goods out of the hold into the ship's outbound bus.
            var cargo=hold().removeItem(0,1);
            require(shipDelivery.getInventory().insertItemInternal(0,cargo,false).isEmpty(),"could not stage the return cargo");
            require(DockRig.count(shipDelivery,Items.BAKED_POTATO)==1,"ship export buffer lost processed cargo");
        }

        private int delivered(){
            return DockRig.count(shoreDelivery,Items.BAKED_POTATO);
        }

        private boolean settled(){
            int shore=delivered();
            int aboard=DockRig.count(shipDelivery,Items.BAKED_POTATO);
            require(shore+aboard==1&&hold().isEmpty()&&furnace().importItems.getStackInSlot(0).isEmpty()
                    &&furnace().exportItems.getStackInSlot(0).isEmpty()&&DockRig.count(shipSupply,Items.POTATO)==0
                    &&DockRig.count(shoreSupply,Items.POTATO)==0,"cargo changed across hard-lock settlement");
            return shore==1;
        }
    }
}
