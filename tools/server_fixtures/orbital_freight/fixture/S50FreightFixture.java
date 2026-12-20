package cn.minerealms.ImmersiveAstra.rocket;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.elevator.HeavyElevatorConstruction;
import cn.minerealms.ImmersiveAstra.freight.LoopFacility;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import cn.minerealms.ImmersiveAstra.workflow.OrbitalLoopProgram;
import com.mojang.authlib.GameProfile;
import cn.minerealms.ImmersiveAstra.station.*;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.*;

/** Restores real staged coast vehicles and drives their actual entity ticks. Build only in scratch server. */
@Mod.EventBusSubscriber(modid=IA.MODID)
public class S50FreightFixture {
    static final UUID OWNER=UUID.fromString("ae235553-c135-4a28-8056-fc954db4a4fc");
    static final BlockPos PAD=new BlockPos(48,68,32);
    static final List<UUID> flights=new ArrayList<>();
    static final String STAGE=System.getProperty("astra.loop.stage","");
    static boolean done,started;
    static int ticks;
    static void check(boolean yes,String message){if(!yes)throw new AssertionError(message);}
    static RocketEntity create(ServerLevel ground, StationData.Station station, UUID actor,boolean authorized){
        var craft=RocketRegistry.ROCKET.get().create(ground);
        craft.setPos(Vec3.atCenterOf(PAD));craft.initializePad(PAD.getY()+3);
        check(!craft.launchCrewReady(),"empty uncrewed craft unexpectedly eligible");
        craft.testState("coast");
        craft.configureGround(PAD,UUID.randomUUID());craft.cargo().setStackInSlot(0,new ItemStack(HeavyElevatorConstruction.casingItem(),40));
        craft.cargo().setStackInSlot(1,new ItemStack(Items.APPLE,3));
        var t=new CompoundTag();craft.saveWithoutId(t);
        if(authorized){t.putUUID("FreightOwner",actor);t.putUUID("FreightStation",station.id);
            t.putLong("FreightBerth",BlockPos.containing(station.berth()).asLong());
            t.putString("FreightHome",ground.dimension().location().toString());}
        craft.load(t);
        check(ground.addFreshEntity(craft),"could not create staged flight");
        if(authorized)S50FreightLeases.begin(ground,craft.getUUID(),PAD,craft.blockPosition(),BlockPos.containing(station.berth()));
        return craft;
    }
    private static void verifyStationHistory() throws Exception {
        var root = new CompoundTag();
        root.putInt("Schema", 1);
        var rows = new net.minecraft.nbt.ListTag();
        var archivedSite = UUID.randomUUID();
        for (int index = 0; index < 4100; index++) {
            var row = new CompoundTag();
            row.putUUID("Ship", UUID.randomUUID());
            row.putUUID("Owner", OWNER);
            row.putUUID("Station", archivedSite);
            row.putString("Purpose", "SUPPLY");
            row.putString("Phase", "RECOVERED");
            row.put("Cargo", new net.minecraftforge.items.ItemStackHandler(64).serializeNBT());
            rows.add(row);
        }
        root.put("Shipments", rows);
        var load = StationLogistics.class.getDeclaredMethod("load", CompoundTag.class);
        load.setAccessible(true);
        var history = (StationLogistics) load.invoke(null, root);
        check(!history.incoming(archivedSite), "terminal history occupied station incoming slot");
        var saved = history.save(new CompoundTag()).getList("Shipments", net.minecraft.nbt.Tag.TAG_COMPOUND);
        check(saved.size() == 4100 && !saved.getCompound(0).contains("Cargo"), "terminal station records retained without empty inventories");
        LogUtils.getLogger().info("ASTRA_STATION_HISTORY_REGRESSION PASS 4100 old station receipts migrated");
    }

    private static void verifyRecoveryHistory(MinecraftServer server, ServerLevel ground) throws Exception {
        var pad = PAD.east(24);
        var center = PAD.west(16);
        var owner = new ServerPlayer(server, ground, new GameProfile(OWNER, "S50 verifier"));
        ground.getChunkAt(pad);
        ground.getChunkAt(center);
        var assets = TelemetryAssets.get(server);
        ground.setBlockAndUpdate(pad, LoopFacility.block("immersiveastra:launch_complex").defaultBlockState());
        ground.setBlockAndUpdate(center, LoopFacility.block("immersiveastra:telemetry_core").defaultBlockState());
        LoopFacility.claim(ground, pad, owner);
        LoopFacility.claim(ground, center, owner);
        var padRef = assets.registered(ground, pad);
        var centerRef = assets.registered(ground, center);
        for (var flight : flights) {
            var craft = (RocketEntity) ground.getEntity(flight);
            TelemetryAssets.heavyAssembled(ground, pad, flight);
            TelemetryAssets.heavyRecovered(ground, pad, craft);
            craft.discard();
        }
        var load = TelemetryAssets.class.getDeclaredMethod("load", CompoundTag.class);
        load.setAccessible(true);
        var restored = (TelemetryAssets) load.invoke(null, assets.save(new CompoundTag()));
        for (var flight : flights) check(restored.heavyWasRecovered(padRef, flight), "earlier recovery missing from the saved ledger");
        OrbitalLoopProgram.verifyHeavyRecoveries(server,centerRef.id(),OWNER,padRef.id(),flights);
        LogUtils.getLogger().info("ASTRA_S50_RECOVERY_REGRESSION PASS {} recovered flights queried after entity removal and NBT reload", flights.size());
    }

    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent e){
        if(done||e.phase!=TickEvent.Phase.END|| !STAGE.equals("s50first") && !STAGE.equals("s50resume"))return;
        var server=e.getServer();var ground=server.overworld();var host=server.getLevel(StationService.host(server));
        try{
            if(++ticks<12)return;
            check(ticks<10000,"timeout at "+flights.size()+" flights");check(host!=null,"no orbit world");
            var stations=StationData.get(server);
            var station=stations.reserveElevator(OWNER,PAD,true);
            var b=BlockPos.containing(station.berth());
            if(!started){
                started=true;
                ground.getChunk(PAD);host.getChunk(b);
                var terminal = cn.minerealms.ImmersiveAstra.freight.LoopFacility.block("immersiveastra:heavy_space_elevator_ground_terminal");
                ground.setBlockAndUpdate(PAD, terminal.defaultBlockState());
                var empty=create(ground,station,OWNER,false);
                check(!empty.freightFor(OWNER,station.id),"unmanifested craft allowed");
                HeavyElevatorConstruction.receive(ground,empty,station,OWNER);
                check(empty.cargo().getStackInSlot(0).getCount()==40,"ground cargo credited");
                empty.discard();
                int expected=STAGE.equals("s50first")?0:32;
                check(HeavyElevatorConstruction.delivered(ground,station)==expected,"wrong restart credit");
                check(HeavyElevatorConstruction.progress(ground,station)==0,"unfunded build already running");
                if (expected == 0) verifyStationHistory();
                int count=expected==0?1:3;
                for(int i=0;i<count;i++)flights.add(create(ground,station,OWNER,true).getUUID());
                LogUtils.getLogger().info("S50 STAGED stage={} credits={} flights={}",STAGE,expected,flights.size());
            }
            for(UUID id:flights){
                var entity=ground.getEntity(id);if(entity==null)entity=host.getEntity(id);
                if(entity instanceof RocketEntity craft && !craft.isRemoved() && craft.phase()!=MissionPhase.LANDED){
                    for(int j=0;j<12&&!craft.isRemoved()&&craft.phase()!=MissionPhase.LANDED;j++)craft.tick();
                }
            }
            int credit=HeavyElevatorConstruction.delivered(ground,station);
            if(STAGE.equals("s50first") && credit==32){
                var craft=(RocketEntity)host.getEntity(flights.get(0));
                check(craft!=null && craft.cargo().getStackInSlot(0).getCount()==8 && craft.cargo().getStackInSlot(1).getCount()==3,"manifest damaged");
                check(HeavyElevatorConstruction.progress(ground,station)==0,"premature construction");
                done=true;LogUtils.getLogger().info("S50 PASS s50first credits=32 cargoRemaining=8 apples=3 buildProgress=0");server.halt(false);
            }else if(STAGE.equals("s50resume") && credit==128 && HeavyElevatorConstruction.progress(ground,station)>0){
                int landed=0;
                for(UUID id:flights){
                    check(HeavyElevatorConstruction.signed(host,station.id,OWNER,id),"missing receipt for assigned ship");
                    check(!HeavyElevatorConstruction.signed(host,station.id,new UUID(0,0),id),"foreign receipt read");
                    check(!HeavyElevatorConstruction.signed(host,station.id,OWNER,new UUID(0,0)),"unrelated ship signed");
                }
                for(UUID id:flights)if(ground.getEntity(id) instanceof RocketEntity craft && craft.phase()==MissionPhase.LANDED){
                    check(craft.cargo().getStackInSlot(0).getCount()==8 && craft.cargo().getStackInSlot(1).getCount()==3,"return manifest damaged");
                    landed++;
                }
                if(landed==flights.size() && HeavyElevatorConstruction.complete(host, station)) {
                    verifyRecoveryHistory(server, ground);
                    done=true;LogUtils.getLogger().info("S50 PASS s50resume credits={} landed={} buildProgress={}",credit,landed,HeavyElevatorConstruction.progress(ground,station));server.halt(false);
                }
            }
        }catch(Throwable error){done=true;LogUtils.getLogger().error("S50 FAIL "+STAGE,error);server.halt(false);}
    }
}
