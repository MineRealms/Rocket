package cn.minerealms.ImmersiveAstra.showcase;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.freight.LoopFacility;
import cn.minerealms.ImmersiveAstra.hv.*;
import cn.minerealms.ImmersiveAstra.hv.gt.*;
import cn.minerealms.ImmersiveAstra.elevator.ShowcaseElevators;
import cn.minerealms.ImmersiveAstra.station.*;
import cn.minerealms.ImmersiveAstra.telemetry.TelemetryAssets;
import com.google.gson.*;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.*;
import com.gregtechceu.gtceu.api.machine.multiblock.MultiblockControllerMachine;
import com.gregtechceu.gtceu.api.registry.GTRegistries;
import com.gregtechceu.gtceu.common.data.GTMachines;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.*;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Opt-in world construction only; never included in a normal distributable build. */
@Mod.EventBusSubscriber(modid=IA.MODID)
public final class ShowcaseWorld {
    public static final UUID OWNER=UUID.nameUUIDFromBytes("OfflinePlayer:RocketTest".getBytes(StandardCharsets.UTF_8));
    public static final BlockPos NORMAL=new BlockPos(-500,81,0), HEAVY=new BlockPos(1700,81,0);
    private record Exhibit(String id, BlockPos pos, MultiblockMachineDefinition definition) {}
    private static final List<Exhibit> machines=new ArrayList<>();
    private static final Deque<Runnable> jobs=new ArrayDeque<>();
    private static final JsonArray failures=new JsonArray(), vessels=new JsonArray();
    private static final Map<String,BlockPos> stops=new LinkedHashMap<>();
    private static JsonObject catalog=new JsonObject();
    private static MinecraftServer server;
    private static ServerPlayer actor;
    private static boolean started, prepared, complete, stoppedOnError;
    private static StationData.Station station;
    private static int lastJob, productionAt;

    public static JsonObject start(MinecraftServer value) {
        if(started)return status();
        started=true; server=value;
        var level=server.overworld();
        actor=FakePlayerFactory.get(level,new GameProfile(OWNER,"RocketTest")); actor.setGameMode(GameType.CREATIVE);
        server.setDefaultGameType(GameType.CREATIVE);
        level.setDefaultSpawnPos(new BlockPos(0,81,8),180); level.setDayTime(2000);
        for(var rule:List.of(GameRules.RULE_DAYLIGHT,GameRules.RULE_WEATHER_CYCLE,GameRules.RULE_DOMOBSPAWNING,GameRules.RULE_DOFIRETICK)) level.getGameRules().getRule(rule).set(false,server);
        level.getGameRules().getRule(GameRules.RULE_KEEPINVENTORY).set(true,server);
        level.getGameRules().getRule(GameRules.RULE_RANDOMTICKING).set(0,server);
        level.setWeatherParameters(0,600000,false,false);
        var history=HvProgramData.get(server); history.certifyGround(OWNER); history.certifyVacuum(OWNER);
        var progress=history.progress(OWNER); progress.crewProof=UUID.randomUUID(); progress.guidance=true;progress.orbital=true;history.setDirty();
        enqueue("arrival",()->arrival(level));
        enqueue("registry_catalog",()->{for(int x=-15;x<=4;x++)for(int z=-10;z<=8;z++){level.getChunk(x,z);level.setChunkForced(x,z,true);}catalog=CatalogHall.build(level);});
        var all=GTRegistries.MACHINES.values().stream().filter(d->d.getId().getNamespace().equals(IA.MODID))
                .filter(d->d instanceof MultiblockMachineDefinition).map(d->(MultiblockMachineDefinition)d)
                .sorted(Comparator.comparing(d->d.getId().toString())).toList();
        int general=0;
        for(var definition:all){
            var id=definition.getId().getPath();
            BlockPos site=switch(id){
                case "proto_launch_pad" -> new BlockPos(0,81,190);
                case "light_launch_pad" -> new BlockPos(90,81,190);
                case "medium_launch_pad" -> new BlockPos(180,81,190);
                case "heavy_launch_pad" -> new BlockPos(280,81,190);
                case "launch_complex" -> new BlockPos(300,87,650);
                case "space_elevator_ground_terminal" -> NORMAL;
                case "heavy_space_elevator_ground_terminal" -> HEAVY;
                default -> new BlockPos(480+75*(general%8),81,280+75*(general++/8));
            };
            var exhibit=new Exhibit(definition.getId().toString(),site,definition); machines.add(exhibit);
            enqueue(exhibit.id,()->build(level,exhibit));
        }
        enqueue("magic_launch_pads",()->magicPads(level));
        enqueue("rockets",()->spawnRockets(level));
        enqueue("elevators",()->{try{ShowcaseElevators.begin(server,OWNER,NORMAL,HEAVY);}catch(Exception e){throw new RuntimeException(e);}});
        enqueue("basic_gt_lines",()->basicLines(level));
        enqueue("orbital_headquarters",()->{
            try {
                station=StationData.get(server).reserve(OWNER,"Showcase Orbital Headquarters");
                var orbit=server.getLevel(StationService.host(server));
                var builder=Class.forName("cn.minerealms.ImmersiveAstra.station.StationModuleVerification").getDeclaredMethod("build",ServerLevel.class,StationData.Station.class);
                builder.setAccessible(true);builder.invoke(null,orbit,station);
            } catch(Exception error){throw new RuntimeException(error);}
        });
        enqueue("workshop",()->{System.setProperty("astra.loop.stage","showcase-production");productionAt=server.getTickCount();});
        return status();
    }

    private static void enqueue(String name,Runnable action){jobs.add(()->{try{action.run();}catch(Throwable e){failure(name,e);}write();});}
    private static void failure(String name,Throwable error){
        var out=new JsonObject();out.addProperty("site",name);out.addProperty("error",error.toString());failures.add(out);
        com.mojang.logging.LogUtils.getLogger().error("SHOWCASE {}",name,error);
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event){
        if(!Boolean.getBoolean("astra.showcase")||!started||complete||stoppedOnError||event.phase!=TickEvent.Phase.END)return;
        try{
            ShowcaseElevators.tick(server);
            if(!jobs.isEmpty()&&server.getTickCount()-lastJob>=8){lastJob=server.getTickCount();jobs.remove().run();return;}
            if(!jobs.isEmpty())return;
            if(!prepared){navigation(server.overworld());prepared=true;write();}
            if(server.getTickCount()%100==0){
                var elevators=ShowcaseElevators.status(server); write();
                boolean factory=productionAt>0&&productionCount(new BlockPos(120,82,99))>=8&&productionCount(new BlockPos(110,82,106))>=8;
                boolean formed=machines.stream().allMatch(e->MetaMachine.getMachine(server.overworld(),e.pos) instanceof MultiblockControllerMachine c&&c.isFormed());
                boolean catalogReady=CatalogHall.verify(server.overworld()).getAsJsonObject("counts").get("failures").getAsInt()==0;
                if(elevators.has("ready")&&elevators.get("ready").getAsBoolean()&&factory&&formed&&catalogReady){complete=true;write();com.mojang.logging.LogUtils.getLogger().info("SHOWCASE READY {}",status());}
            }
        }catch(Throwable error){failure("tick",error);stoppedOnError=true;write();}
    }

    private static void arrival(ServerLevel level){
        floor(level,new BlockPos(0,80,24),32,48);
        stops.put("Arrival",new BlockPos(0,81,8));stops.put("All items - three-high frames",new BlockPos(0,81,-34));
        stops.put("All blocks",new BlockPos(-224,81,18));stops.put("EV live GT production",new BlockPos(107,81,105));
        stops.put("Standard space elevator",NORMAL.north(4));stops.put("Heavy space elevator",HEAVY.north(4));
        LoopFacility.sign(level,new BlockPos(-2,81,1),"IMMERSIVE ASTRA","1.20.1 SHOWCASE","Creative exhibition","GT / GCYR / Magic");
    }
    private static void floor(ServerLevel level,BlockPos center,int rx,int rz){
        for(int x=-rx;x<=rx;x++)for(int z=-rz;z<=rz;z++){
            var p=center.offset(x,0,z);level.getChunkAt(p);
            var block=Math.abs(x)==rx||Math.abs(z)==rz?Blocks.POLISHED_DEEPSLATE:(Math.floorMod(x,12)==0&&Math.floorMod(z,12)==0?Blocks.SEA_LANTERN:Blocks.SMOOTH_STONE);
            level.setBlock(p,block.defaultBlockState(),2);
        }
    }
    private static void build(ServerLevel level,Exhibit exhibit){
        var site=exhibit.pos; level.getChunkAt(site);
        for(int x=(site.getX()-48)>>4;x<=(site.getX()+48)>>4;x++)for(int z=(site.getZ()-16)>>4;z<=(site.getZ()+64)>>4;z++){level.getChunk(x,z);level.setChunkForced(x,z,true);}
        floor(level,site.below(),22,4);
        level.setBlockAndUpdate(site,exhibit.definition.getBlock().defaultBlockState());
        var machine=(MultiblockControllerMachine)MetaMachine.getMachine(level,site);
        LoopFacility.facing(machine,Direction.NORTH);
        actor.setPos(site.getX(),site.getY(),site.getZ()-3);
        clearPattern(level,machine);
        machine.getPattern().autoBuild(actor,machine.getMultiblockState());
        LoopFacility.form(machine);
        if(!machine.isFormed())throw new IllegalStateException("GT pattern not formed: "+exhibit.id);
        LoopFacility.claim(level,site,new ServerPlayer(server,level,new GameProfile(OWNER,"RocketTest")));
        LoopFacility.sign(level,site.north(2),exhibit.definition.getName(),exhibit.id.replace("immersiveastra:",""),"GT multiblock formed",site.toShortString());
        stops.put(exhibit.definition.getName(),site.north(5));
    }
    private static void clearPattern(ServerLevel level,MultiblockControllerMachine machine){
        try{
            var pattern=machine.getPattern();var type=com.gregtechceu.gtceu.api.pattern.BlockPattern.class;
            var centerField=type.getDeclaredField("centerOffset");centerField.setAccessible(true);
            var cellsField=type.getDeclaredField("blockMatches");cellsField.setAccessible(true);
            var offset=type.getDeclaredMethod("setActualRelativeOffset",int.class,int.class,int.class,Direction.class,Direction.class,boolean.class);offset.setAccessible(true);
            int[] center=(int[])centerField.get(pattern);Object[][][] cells=(Object[][][])cellsField.get(pattern);int along=-center[4];
            for(int z=0;z<cells.length;z++)for(int repeat=0;repeat<pattern.aisleRepetitions[z][0];repeat++,along++)
                for(int y=0;y<cells[z].length;y++)for(int x=0;x<cells[z][y].length;x++){
                    var pos=machine.getPos().offset((BlockPos)offset.invoke(pattern,x-center[0],y-center[1],along,machine.getFrontFacing(),machine.getUpwardsFacing(),machine.isFlipped()));
                    if(!pos.equals(machine.getPos()))level.setBlock(pos,Blocks.AIR.defaultBlockState(),2);
                }
        }catch(Exception error){throw new IllegalStateException("Cannot clear dedicated showcase construction footprint",error);}
    }
    private static void magicPads(ServerLevel level){
        int index=0;
        for(var propulsion:HvPropulsion.values())if(propulsion.arcane()){
            var site=new BlockPos(index++*90,81,330);var e=new Exhibit("magic/"+propulsion.name(),site,HvMachines.LP1);machines.add(e);build(level,e);
            spawn(level,(HvGroundMachine)MetaMachine.getMachine(level,site),propulsion);
        }
    }
    private static void spawnRockets(ServerLevel level){
        for(var e:List.copyOf(machines)){
            var m=MetaMachine.getMachine(level,e.pos);
            if(m instanceof HvGroundMachine pad&&pad.launchPad()&&pad.craft()==null)spawn(level,pad,HvPropulsion.CHEMICAL);
            if(m instanceof cn.minerealms.ImmersiveAstra.launch.gt.LaunchComplexMachine complex){
                try{
                    var rocket=cn.minerealms.ImmersiveAstra.rocket.RocketRegistry.ROCKET.get().create(level);
                    var originMethod=complex.getClass().getDeclaredMethod("origin");originMethod.setAccessible(true);
                    var origin=(Vec3)originMethod.invoke(complex);rocket.setPos(origin.add(0,121.1,0));rocket.initializePad(rocket.getY());
                    var siteField=complex.getClass().getDeclaredField("siteId");siteField.setAccessible(true);
                    rocket.configureGround(complex.getPos(),(UUID)siteField.get(complex));rocket.setGroundFacing(new org.joml.Quaternionf());
                    level.addFreshEntity(rocket);set(complex,"rocketId",rocket.getUUID());
                    record(rocket,"Saturn-class legacy",complex.getPos());
                }catch(Exception error){failure(e.id+"/rocket",error);}
            }
        }
    }
    private static void spawn(ServerLevel level,HvGroundMachine pad,HvPropulsion propulsion){
        var rocket=HvEntities.ROCKET.get().create(level);if(rocket==null)throw new IllegalStateException("No rocket entity");
        rocket.initialize(pad.vehicle(),OWNER,pad.getPos(),pad.padOrigin().add(0,pad.vehicle().padHeight,0),pad.getFrontFacing().toYRot(),propulsion);
        if(!level.addFreshEntity(rocket))throw new IllegalStateException("Rocket rejected");
        try{set(pad,"craftId",rocket.getUUID());set(pad,"actor",OWNER);}catch(Exception e){throw new RuntimeException(e);}
        pad.onChanged();record(rocket,pad.vehicle().display+" / "+propulsion.name(),pad.getPos());
    }
    private static void record(Entity entity,String name,BlockPos site){
        entity.addTag("ia_showcase_vehicle");entity.setCustomName(Component.literal(name));
        var row=new JsonObject();row.addProperty("name",name);row.addProperty("uuid",entity.getUUID().toString());row.addProperty("controller",site.toShortString());vessels.add(row);
    }
    private static void set(Object object,String name,Object value)throws Exception{var f=object.getClass().getDeclaredField(name);f.setAccessible(true);f.set(object,value);}

    private static void basicLines(ServerLevel level){
        try{
            var site=new BlockPos(145,82,101);floor(level,site.below(2),12,8);
            level.setBlockAndUpdate(site,GTMachines.WIREMILL[GTValues.HV].getBlock().defaultBlockState());
            var mill=(SimpleTieredMachine)MetaMachine.getMachine(level,site);mill.setFrontFacing(Direction.NORTH);mill.setOutputFacingItems(Direction.EAST);mill.setAutoOutputItems(true);
            mill.getCircuitInventory().storage.setStackInSlot(0,com.gregtechceu.gtceu.common.item.IntCircuitBehaviour.stack(1));
            LoopFacility.energy(level,site.south(),Direction.NORTH,GTValues.HV,1);
            LoopFacility.hopper(level,site.above(),Direction.DOWN);level.setBlockAndUpdate(site.above(2),Blocks.CHEST.defaultBlockState());
            ((ChestBlockEntity)level.getBlockEntity(site.above(2))).setItem(0,new ItemStack(Items.COPPER_INGOT,64));
            level.setBlockAndUpdate(site.east(),Blocks.CHEST.defaultBlockState());
            LoopFacility.sign(level,site.north(2),"HV COPPER WIRE","Real GT recipe","Chest > hopper > mill","64 copper ingots");
            stops.put("HV copper wire line",site.north(4));
        }catch(Exception e){throw new RuntimeException(e);}
    }
    private static int productionCount(BlockPos pos){
        var be=server.overworld().getBlockEntity(pos);if(!(be instanceof ChestBlockEntity chest))return 0;
        int count=0;for(int slot=0;slot<chest.getContainerSize();slot++)if(ForgeRegistries.ITEMS.getKey(chest.getItem(slot).getItem()).toString().equals("immersiveastra:pressure_laminate"))count+=chest.getItem(slot).getCount();return count;
    }
    private static void navigation(ServerLevel level){
        int index=0;for(var stop:stops.entrySet()){
            int x=-28+4*(index%15),z=14+5*(index/15);var p=new BlockPos(x,80,z);index++;
            var cmd="tp @p "+(stop.getValue().getX()+.5)+" "+stop.getValue().getY()+" "+(stop.getValue().getZ()+.5);
            level.setBlockAndUpdate(p,Blocks.COMMAND_BLOCK.defaultBlockState());
            var command=(CommandBlockEntity)level.getBlockEntity(p);command.getCommandBlock().setCommand(cmd);command.setChanged();
            level.setBlockAndUpdate(p.above(),Blocks.STONE_PRESSURE_PLATE.defaultBlockState());
            LoopFacility.sign(level,p.north().above(),stop.getKey(),"Step on the plate","Teleport to exhibit");
            var back=stop.getValue().offset(3,-1,0);level.setBlockAndUpdate(back,Blocks.COMMAND_BLOCK.defaultBlockState());
            ((CommandBlockEntity)level.getBlockEntity(back)).getCommandBlock().setCommand("tp @p 0.5 81 8.5");
            level.setBlockAndUpdate(back.above(),Blocks.STONE_PRESSURE_PLATE.defaultBlockState());
            LoopFacility.sign(level,back.north().above(),"RETURN TO HUB");
        }
        if(station!=null){
            var p=new BlockPos(28,80,9);level.setBlockAndUpdate(p,Blocks.COMMAND_BLOCK.defaultBlockState());
            ((CommandBlockEntity)level.getBlockEntity(p)).getCommandBlock().setCommand("execute as @p in "+StationService.host(server).location()+" run tp @s "+(station.anchor().getX()+.5)+" "+(station.anchor().getY()+7)+" "+(station.anchor().getZ()+.5));
            level.setBlockAndUpdate(p.above(),Blocks.STONE_PRESSURE_PLATE.defaultBlockState());LoopFacility.sign(level,p.north().above(),"ORBITAL HEADQUARTERS","All station modules");
            var orbit=server.getLevel(StationService.host(server));var back=station.anchor().offset(0,1,2);
            orbit.setBlockAndUpdate(back,Blocks.COMMAND_BLOCK.defaultBlockState());((CommandBlockEntity)orbit.getBlockEntity(back)).getCommandBlock().setCommand("execute as @p in minecraft:overworld run tp @s 0.5 81 8.5");
            orbit.setBlockAndUpdate(back.above(),Blocks.STONE_PRESSURE_PLATE.defaultBlockState());LoopFacility.sign(orbit,back.north(),"RETURN TO SHOWCASE");
        }
        level.setDefaultSpawnPos(new BlockPos(0,81,8),180);
    }
    public static JsonObject status(){
        var out=new JsonObject();out.addProperty("started",started);out.addProperty("ready",complete);out.addProperty("stoppedOnError",stoppedOnError);out.addProperty("jobsRemaining",jobs.size());
        out.add("catalog",catalog);out.add("failures",failures);out.add("vessels",vessels);
        var structures=new JsonArray();for(var e:machines){var entry=new JsonObject();entry.addProperty("id",e.id);entry.addProperty("position",e.pos.toShortString());var m=server==null?null:MetaMachine.getMachine(server.overworld(),e.pos);entry.addProperty("formed",m instanceof MultiblockControllerMachine c&&c.isFormed());structures.add(entry);}out.add("machines",structures);
        if(server!=null){try{out.add("elevators",ShowcaseElevators.status(server));}catch(Exception e){out.addProperty("elevatorError",e.toString());}
            out.addProperty("factoryOutputA",productionCount(new BlockPos(120,82,99)));out.addProperty("factoryOutputB",productionCount(new BlockPos(110,82,106)));
        }return out;
    }
    public static JsonObject verify(){var out=status();out.add("catalogVerification",CatalogHall.verify(server.overworld()));return out;}
    private static void write(){try{Files.writeString(Path.of(System.getProperty("astra.showcase.root"),"showcase-manifest.json"),new GsonBuilder().setPrettyPrinting().create().toJson(status()),StandardCharsets.UTF_8);}catch(Exception e){com.mojang.logging.LogUtils.getLogger().error("SHOWCASE manifest",e);}}
}
