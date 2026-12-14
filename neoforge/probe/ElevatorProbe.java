package test;

import cn.minerealms.ImmersiveAstra.elevator.*;
import cn.minerealms.ImmersiveAstra.space.SpaceRuntime;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.machine.multiblock.part.EnergyHatchPartMachine;
import com.gregtechceu.gtceu.data.block.GTBlocks;
import com.gregtechceu.gtceu.data.machine.GTMachines;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.server.network.*;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.*;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.UUID;

/** Isolated dev server only. Real formed terminals, drive, energy hatch and vanilla ServerPlayer.
 * The inspection starts with an already commissioned orbital deck, without rebuilding its entire tower. */
@EventBusSubscriber(modid="gcyr")
public final class ElevatorProbe {
    private static boolean complete, heavy, down;
    private static ServerPlayer rider, companion;
    private static ServerLevel earth, space;
    private static ElevatorTerminalMachine base, upper;
    private static EnergyHatchPartMachine power;
    private static long departed;
    private static int ticks, started, crossings, moving;
    private static double last, peak;
    private static final long ENERGY=16_777_216;
    private static final int HEAVY_TIER=2;
    private static final int BOARDING=60;
    private static boolean previousGround;
    private static UUID cabinId;
    private static int failureCase;

    private static Method method(Class<?> type, String key, Class<?>... params) throws Exception {
        var m=type.getDeclaredMethod(key,params);
        m.setAccessible(true);
        return m;
    }
    private static void check(boolean value,String message) {
        if(!value) throw new AssertionError("Lift "+(heavy?"UHV":"UV")+" "+(down?"down":"up")+" "+message);
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        if(complete || !Boolean.getBoolean("astra.elevatorProbe")) return;
        try {
            var server=event.getServer();
            if(++ticks>5200) throw new AssertionError("Elevator probe timeout");
            if (rider==null) {
                server.tickRateManager().setTickRate(60F);
                earth=server.overworld();
                space=server.getLevel(SpaceRuntime.SPACE);
                rider=passenger("X60Test");
                companion=passenger("X60Companion");
                setup();
                return;
            }
            if (departed==0) {
                if (ticks-started>180) throw new AssertionError("GT formation timeout");
                if (!form(base) || !form(upper)) return;
                if (heavy) {
                    if (power==null) throw new AssertionError("No energy input hatch");
                    var controller=HeavyElevatorModules.driveController(ElevatorTerminalLayout.heavyGroundDatum(base.getPos()).offset(58,8,58));
                    var drive=(com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine)MetaMachine.getMachine(earth,controller);
                    if (!drive.isFormed() && drive.checkPatternWithTryLock()) drive.onStructureFormed();
                    if (!drive.isFormed()) return;
                    if (power.energyContainer.getEnergyStored()==0) {
                        operate(base);
                        check(!rider.isPassenger(),"unpowered departure");
                    }
                    check(power.energyContainer.addEnergy(ENERGY)==ENERGY,"charge");
                }
                begin();
                return;
            }
            long elapsed=earth.getGameTime()-departed;
            if (failureCase!=0) {
                if (elapsed<65) return;
                if (failureCase==1) {
                    var logout=new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(rider);
                    method(ElevatorRoutes.class,"logout",logout.getClass()).invoke(null,logout);
                    check(!rider.isPassenger() && ElevatorRoutes.passengerTrip(rider)==null,"logout did not release cabin");
                    var login=new net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent(rider);
                    method(ElevatorRoutes.class,"login",login.getClass()).invoke(null,login);
                    checkGroundRecovery();
                    System.out.println("ASTRA_CABIN_RECONNECT_OK");
                    begin();
                    failureCase++;
                } else if(failureCase==2) {
                    rider.getVehicle().discard();
                    failureCase++;
                } else if(elapsed>69) {
                    checkGroundRecovery();
                    System.out.println("ASTRA_CABIN_LOST_OK");
                    failureCase=0;
                    heavy=true;
                    setup();
                }
                return;
            }
            if (rider.getVehicle() instanceof ElevatorCabinEntity cabin) {
                var trip=ElevatorRoutes.passengerTrip(rider);
                check(trip!=null && trip.cabin().equals(cabinId) && trip.up()!=down && trip.heavy()==heavy,
                        "lost cabin identity or passenger manifest");
                check(cabin.heavy()==heavy && !cabin.cargo() && cabin.lane()%2==0,"passenger lane");
                check(cabin.getPassengers().contains(rider) && rider.level()==cabin.level(), "detached passenger");
                var other = ElevatorRoutes.passengerTrip(companion);
                check(other != null && other.cabin().equals(cabinId) && companion.getVehicle() == cabin
                        && companion.level() == cabin.level() && trip.occupants() == 2 && other.occupants() == 2
                        && trip.seat() != other.seat(),"companion did not remain in its separate seat");
                check(rider.position().distanceTo(cabin.position().add(cabin.riderOffset(trip.seat(),cabin.getYRot())))<.15,
                        "pilot seat drift");
                check(companion.position().distanceTo(cabin.position().add(cabin.riderOffset(other.seat(),cabin.getYRot())))<.15,
                        "companion seat drift");
                double distance=cabin.distanceUp(cabin.getY());
                double step=(down?-1:1)*(distance-last);
                check(step>=-.001 && step<26,"motion discontinuity "+last+" -> "+distance);
                peak=Math.max(peak,step*20);
                last=distance;
                if(step>.001) {
                    check(elapsed>=BOARDING && cabin.countdown()==0,"departed before shared countdown");
                    moving++;
                }
                if(cabin.ground()!=previousGround) {
                    crossings++;
                    previousGround=cabin.ground();
                    check(cabin.ground()==down && Math.abs(distance-8128)<15,"unexpected seam "+distance);
                }
                check(elapsed<=rideTicks()+BOARDING+10,"stalled");
                return;
            }
            int expected=rideTicks()+BOARDING;
            check(crossings==1 && elapsed>=expected && elapsed<=expected+5 && moving>=rideTicks()-3,
                    "early exit or skipped motion ticks="+elapsed+" samples="+moving+" at="+rider.position());
            var end=down?base:upper;
            check(rider.serverLevel()==(down?earth:space) && rider.isAlive() && !rider.isPassenger()
                    && rider.blockPosition().closerThan(end.getPos(),5),"exit must allow immediate return "+rider.position()+" "+end.getPos());
            check(rider.level().getBlockState(rider.blockPosition().below()).isFaceSturdy(rider.level(),rider.blockPosition().below(),Direction.UP),"unsupported exit");
            check(rider.fallDistance<1 && rider.level().noCollision(rider,rider.getBoundingBox()),"unsafe exit");
            check(companion.serverLevel()==rider.serverLevel() && !companion.isPassenger() && companion.isAlive()
                    && companion.blockPosition().closerThan(end.getPos(),5) && !companion.blockPosition().equals(rider.blockPosition()),
                    "companions did not receive distinct, usable exits");
            if(heavy) check(power.energyContainer.getEnergyStored()==(down?ENERGY*15/100:0),"drive billing or recovery");
            System.out.printf(java.util.Locale.ROOT,"ASTRA_CABIN_OK %s %s ticks=%d moving=%d changes=%d peak=%.2f%n",
                    heavy?"UHV":"UV",down?"down":"up",elapsed,moving,crossings,peak);
            if(!down) {
                down=true;
                if(heavy) check(power.energyContainer.addEnergy(ENERGY)==ENERGY,"down charge");
                begin(); // No repositioning between up and down.
            } else if(!heavy) {
                down=false;
                failureCase=1;
                begin();
            } else {
                complete=true;
                System.out.println("ASTRA_PROBE_PASS two-player UV and UHV passenger round trips, reservations and Mk2 energy recovery");
            }
        } catch(Throwable failure) {
            complete=true;
            failure.printStackTrace();
            System.out.println("ASTRA_PROBE_FAIL");
        }
    }

    private static void operate(ElevatorTerminalMachine machine) throws Exception {
        method(ElevatorRoutes.class,"operate",ServerPlayer.class,ElevatorTerminalMachine.class,boolean.class)
                .invoke(null,rider,machine,false);
    }
    private static void checkGroundRecovery() {
        check(rider.isAlive() && !rider.isPassenger() && rider.serverLevel()==earth
                && rider.blockPosition().closerThan(base.getPos(),6)
                && !earth.isEmptyBlock(rider.blockPosition().below())
                && ElevatorRoutes.passengerTrip(rider)==null,"unsafe recovery "+rider.position());
    }

    private static void begin() throws Exception {
        previousGround=!down;
        last=down?8192:0;
        crossings=moving=0;
        peak=0;
        departed=earth.getGameTime();
        var origin=down?upper:base;
        if (failureCase==0 && !heavy && !down) {
            int lane=0;
            var first=ElevatorRoutes.schedule(rider,origin).get(lane);
            check(first.seats()==2 && first.up() && first.occupied()==0,"empty schedule");
            ElevatorRoutes.scheduleAction(companion,origin,lane,0);
            check(ElevatorRoutes.schedule(rider,origin).get(lane).reserved()==1 && !companion.isPassenger(),"seat reservation");
            ElevatorRoutes.scheduleAction(companion,origin,lane,1);
            check(ElevatorRoutes.schedule(rider,origin).get(lane).reserved()==0,"reservation cancellation");
            ElevatorRoutes.scheduleAction(rider,origin,lane,2);
            check(ElevatorRoutes.schedule(rider,origin).get(lane).automatic(),"automatic switch");
            ElevatorRoutes.scheduleAction(companion,origin,lane,0);
            check(companion.isPassenger(),"automatic boarding on reservation");
            ElevatorRoutes.scheduleAction(rider,origin,lane,3);
        } else {
            operate(origin);
            if (failureCase==0 && rider.getVehicle() instanceof ElevatorCabinEntity cabin) {
                ElevatorRoutes.scheduleAction(companion,origin,cabin.lane(),3);
            }
        }
        check(rider.getVehicle() instanceof ElevatorCabinEntity,"failed boarding "+rider.position());
        cabinId=rider.getVehicle().getUUID();
        var cabin=(ElevatorCabinEntity)rider.getVehicle();
        check(cabin.countdown()==BOARDING && cabin.duration()==rideTicks(),"shared boarding timer or drive-tier duration");
        if (failureCase==0) check(companion.getVehicle()==cabin && cabin.capacity()==(heavy?4:2),"same cabin and capacity");
    }

    private static int rideTicks() { return heavy?900-120*(HEAVY_TIER-1):500; }
    private static boolean form(ElevatorTerminalMachine terminal) {
        if(!terminal.isFormed() && terminal.checkPatternWithTryLock()) terminal.onStructureFormed();
        return terminal.isFormed();
    }

    @SuppressWarnings("unchecked")
    private static ServerPlayer passenger(String name) throws Exception {
        var server=earth.getServer();
        var profile=new GameProfile(UUID.randomUUID(),name);
        var p=new ServerPlayer(server,earth,profile,ClientInformation.createDefault()) {
            @Override public void displayClientMessage(net.minecraft.network.chat.Component msg,boolean overlay) {
                if(!msg.toString().contains("astra.lift.travel")) System.out.println("ASTRA_LIFT_MSG "+msg);
            }
        };
        p.connection=new ServerGamePacketListenerImpl(server,new Connection(PacketFlow.SERVERBOUND) {
            private final EmbeddedChannel local=new EmbeddedChannel();
            @Override public io.netty.channel.Channel channel() { return local; }
        },p,CommonListenerCookie.createInitial(profile,false)) {
            @Override public void send(Packet<?> packet) {}
        };
        var field=PlayerList.class.getDeclaredField("playersByUUID");
        field.setAccessible(true);
        ((Map<UUID,ServerPlayer>)field.get(server.getPlayerList())).put(p.getUUID(),p);
        earth.addNewPlayer(p);
        p.setGameMode(GameType.SURVIVAL);
        return p;
    }

    private static void setup() throws Exception {
        started=ticks;
        departed=0;
        var begin=new BlockPos(heavy?1296:16,115,16);
        base=terminal(earth,begin,true);
        rider.teleportTo(begin.getX()+.5,begin.getY(),begin.getZ()+1.5);
        companion.teleportTo(begin.getX()+1.5,begin.getY(),begin.getZ()+1.5);
        var data=(ElevatorRoutes)method(ElevatorRoutes.class,"get",ServerLevel.class).invoke(null,earth);
        method(ElevatorRoutes.class,"allocateIndependent",ServerPlayer.class,ServerLevel.class,BlockPos.class,
                ElevatorTerminalLayout.class).invoke(data,rider,space,begin,heavy?ElevatorTerminalLayout.HEAVY_GROUND:ElevatorTerminalLayout.GROUND);
        for(var record:data.save(new CompoundTag(),earth.registryAccess()).getList("Routes",Tag.TAG_COMPOUND)) {
            var route=(CompoundTag)record;
            if(route.getLong("Ground")!=begin.asLong()) continue;
            grantCompanion(data,route.getUUID("Id"));
            var pos=BlockPos.of(route.getLong("Orbit"));
            upper=terminal(space,pos,false);
            if(heavy) {
                var cls=Class.forName("cn.minerealms.ImmersiveAstra.elevator.ElevatorConstruction");
                var row=new CompoundTag();
                row.putUUID("Owner",rider.getUUID());
                row.putLong("Controller",pos.asLong());
                row.putBoolean("Orbit",true);
                row.putBoolean("Heavy",true);
                row.putBoolean("Done",true);
                var jobs=new ListTag();jobs.add(row);
                var root=new CompoundTag();root.put("Jobs",jobs);
                var saved=(net.minecraft.world.level.saveddata.SavedData)method(cls,"load",CompoundTag.class,HolderLookup.Provider.class)
                        .invoke(null,root,space.registryAccess());
                space.getDataStorage().set("immersiveastra_elevator_construction",saved);
                drive(begin);
            }
            return;
        }
        throw new AssertionError("Unallocated site");
    }

    @SuppressWarnings("unchecked")
    private static void grantCompanion(ElevatorRoutes data,UUID id) throws Exception {
        var field=ElevatorRoutes.class.getDeclaredField("guests");
        field.setAccessible(true);
        var grants=(Map<UUID,java.util.Set<UUID>>)field.get(data);
        grants.computeIfAbsent(id,ignored -> new java.util.HashSet<>()).add(companion.getUUID());
    }

    private static Block block(String id) {
        return BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(id)).orElseThrow(()->new AssertionError("Missing "+id));
    }
    private static ElevatorTerminalMachine terminal(ServerLevel level,BlockPos core,boolean ground) throws Exception {
        var layout=heavy?(ground?ElevatorTerminalLayout.HEAVY_GROUND:ElevatorTerminalLayout.HEAVY_ORBIT)
                :(ground?ElevatorTerminalLayout.GROUND:ElevatorTerminalLayout.ORBIT);
        var slice=method(ElevatorTerminalLayout.class,"slice",int.class);
        for(int z=0;z<(heavy?11:ground?33:17);z++) {
            var rows=(String[])slice.invoke(layout,z);
            for(int y=0;y<rows.length;y++) for(int x=0;x<rows[y].length();x++) {
                Block part=switch(rows[y].charAt(x)) {
                    case 'C' -> heavy?ElevatorTerminals.heavyShell():GTBlocks.CASING_STEEL_SOLID.get();
                    case 'R','P' -> heavy?ElevatorTerminals.heavyFrame():GTBlocks.CASING_STAINLESS_CLEAN.get();
                    default -> null;
                };
                if(part!=null) level.setBlock(core.offset(x-(heavy?6:ground?13:10),y-1,z),part.defaultBlockState(),Block.UPDATE_CLIENTS);
            }
        }
        var machine=block("immersiveastra:"+(heavy?"heavy_":"")+"space_elevator_"+(ground?"ground":"orbit")+"_terminal");
        level.setBlockAndUpdate(core,machine.defaultBlockState());
        var end=(ElevatorTerminalMachine)MetaMachine.getMachine(level,core);
        end.setOwnerUUID(rider.getUUID());
        end.setFrontFacing(Direction.NORTH);
        return end;
    }

    private static void drive(BlockPos ground) throws Exception {
        var well=ElevatorTerminalLayout.heavyGroundDatum(ground).offset(58,8,58);
        var controller=HeavyElevatorModules.driveController(well);
        var cell=method(HeavyElevatorModules.class,"driveCell",int.class,int.class,int.class);
        var hatch=controller.offset(-6,1,0);
        for(int x=0;x<31;x++) for(int y=0;y<20;y++) for(int z=0;z<31;z++) {
            var pos=well.offset(x-15,y,z-15);
            Block part=switch((char)cell.invoke(null,x,y,z)) {
                case 'F' -> block("gtca:ultra_high_strength_concrete_floor");
                case 'P','C' -> pos.equals(hatch)?GTMachines.ENERGY_INPUT_HATCH[GTValues.UHV].getBlock():block("gtca:space_elevator_base_casing");
                case 'B' -> block("gtca:space_elevator_internal_structure");
                case 'M' -> block("gtca:space_elevator_motor_mk_"+HEAVY_TIER);
                default -> null;
            };
            if(part!=null) earth.setBlock(pos,part.defaultBlockState(),Block.UPDATE_CLIENTS);
        }
        earth.setBlockAndUpdate(controller,block("immersiveastra:heavy_elevator_drive_mk_"+HEAVY_TIER).defaultBlockState());
        var drive=MetaMachine.getMachine(earth,controller);
        drive.setFrontFacing(Direction.NORTH);
        power=(EnergyHatchPartMachine)MetaMachine.getMachine(earth,hatch);
        power.setFrontFacing(Direction.NORTH);
    }
}
