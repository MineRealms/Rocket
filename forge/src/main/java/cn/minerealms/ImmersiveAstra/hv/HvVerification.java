package cn.minerealms.ImmersiveAstra.hv;

import cn.minerealms.ImmersiveAstra.command.IaCommands;
import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.hv.gt.*;
import cn.minerealms.ImmersiveAstra.platform.forge.UniverseClockSavedData;
import com.google.gson.*;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.MultiblockMachineDefinition;
import com.gregtechceu.gtceu.common.data.*;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import com.gregtechceu.gtceu.common.machine.multiblock.part.ItemBusPartMachine;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;

/** Opt-in isolated server fixture. Actions exercise production machines and entities without phase injection. */
public final class HvVerification extends SavedData {
    private static final UUID OWNER=UUID.nameUUIDFromBytes("astra-hv-server-fixture".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
    private static final BlockPos[] SITES={new BlockPos(0,81,0),new BlockPos(40,81,0),new BlockPos(80,81,0),new BlockPos(112,81,0),new BlockPos(144,81,0)};
    private String result="RUNNING",stage="NOT_STARTED",checkpoint="";
    private boolean built;
    private long ticks,stageTicks;
    private final JsonArray checks=new JsonArray();
    private UUID p01,l10;
    private HvManufacturingFixture manufacturing;
    private final JsonArray manufacturingRuns=new JsonArray();
    private HvVerification(){}
    private static HvVerification get(MinecraftServer server){return server.overworld().getDataStorage().computeIfAbsent(HvVerification::load,HvVerification::new,"immersiveastra_hv_verification");}
    private static boolean enabled(){return Boolean.getBoolean("astra.hv.fixture");}
    public static int flightSteps(HvRocketEntity rocket){
        if(!enabled()||rocket.isDebris()||!OWNER.equals(rocket.owner())||!(rocket.level() instanceof ServerLevel server))return 1;
        var test=get(server.getServer());
        if(test.result.equals("CHECKPOINT"))return 0;
        if(!test.result.equals("RUNNING"))return 1;
        if(rocket.vehicle()==HvVehicle.P01&&test.stage.equals("P01_FLIGHT")&&rocket.computer().snapshot().elapsed()>=100){
            test.result="CHECKPOINT";test.checkpoint="P01_ASCENT";test.setDirty();return 0;
        }
        return 20;
    }
    private HvGroundMachine machine(MinecraftServer server,int index){return MetaMachine.getMachine(server.overworld(),SITES[index]) instanceof HvGroundMachine m?m:null;}
    private void check(String name,boolean passed,Object detail){
        JsonObject item=new JsonObject();item.addProperty("name",name);item.addProperty("passed",passed);item.add("detail",new Gson().toJsonTree(detail));checks.add(item);setDirty();
        if(!passed)throw new IllegalStateException(name+": "+detail);
    }
    private static void requireFixture(MinecraftServer server){if(!enabled()||!server.isDedicatedServer())throw new IllegalStateException("Requires isolated dedicated server -Dastra.hv.fixture=true");}
    public void fixture(MinecraftServer server){
        requireFixture(server);if(built)return;
        var definitions=List.of(HvMachines.TEST_STAND,HvMachines.LP0,HvMachines.LP1,HvMachines.TELEMETRY,HvMachines.PHOTOVOLTAIC);
        var layouts=List.of(HvLayout.testStand(),HvLayout.pad(HvVehicle.P01),HvLayout.pad(HvVehicle.L10),HvLayout.telemetry(),HvLayout.photovoltaic());
        ServerLevel level=server.overworld();
        for(int index=0;index<definitions.size();index++){
            HvLayout layout=layouts.get(index);BlockPos controller=SITES[index];
            for(int x=-2;x<layout.width()+2;x++)for(int z=-2;z<layout.depth()+2;z++){
                BlockPos p=controller.offset(x-layout.controllerX(),-2,z-layout.controllerZ());level.getChunk(p);level.setChunkForced(p.getX()>>4,p.getZ()>>4,true);level.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
                for(int y=0;y<42;y++)level.setBlockAndUpdate(p.above(y+1),Blocks.AIR.defaultBlockState());
            }
            for(var cell:layout.cells()){
                BlockPos pos=controller.offset(cell.x()-layout.controllerX(),cell.y()-1,cell.z()-layout.controllerZ());
                var block=switch(cell.symbol()){
                    case 'S'->definitions.get(index).getBlock();case 'C','H'->GTBlocks.CASING_STEEL_SOLID.get();
                    case 'I'->GTMachines.ITEM_IMPORT_BUS[GTValues.HV].getBlock();case 'O'->GTMachines.ITEM_EXPORT_BUS[GTValues.HV].getBlock();
                    case 'F'->GTMachines.FLUID_IMPORT_HATCH[GTValues.HV].getBlock();case 'P'->HvBlocks.PHOTOVOLTAIC_PANEL.get();
                    case 'E'->(index==4?GTMachines.ENERGY_OUTPUT_HATCH:GTMachines.ENERGY_INPUT_HATCH)[GTValues.HV].getBlock();default->Blocks.AIR;};
                level.setBlockAndUpdate(pos,block.defaultBlockState());MetaMachine placed=MetaMachine.getMachine(level,pos);if(placed!=null)placed.setFrontFacing(Direction.NORTH);
            }
            HvGroundMachine machine=machine(server,index);if(machine==null)throw new IllegalStateException("Missing fixture controller "+index);machine.checkPatternWithLock();
        }
        built=true;stage="FIXTURE_READY";setDirty();
    }
    private void start(MinecraftServer server){requireFixture(server);if(!built||!stage.equals("FIXTURE_READY"))throw new IllegalStateException("Build a fresh fixture first");stage="FORMING";stageTicks=0;result="RUNNING";setDirty();}
    private void resume(MinecraftServer server){requireFixture(server);if(!result.equals("CHECKPOINT"))throw new IllegalStateException("No checkpoint pending");result="RUNNING";checkpoint="";stage="P01_RESUMED";stageTicks=0;setDirty();}
    private void next(String value){stage=value;stageTicks=0;setDirty();}
    @SubscribeEvent public static void joined(EntityJoinLevelEvent event){if(!event.getLevel().isClientSide&&event.getEntity() instanceof HvRocketEntity rocket)rocket.keepTickets();}
    @SubscribeEvent public static void started(ServerStartedEvent event){
        if(!enabled())return;var state=get(event.getServer());if(state.built)for(BlockPos pos:SITES){event.getServer().overworld().getChunk(pos);}
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END||!enabled())return;
        HvVerification test=get(event.getServer());
        if(!test.result.equals("RUNNING")||test.stage.equals("NOT_STARTED")||test.stage.equals("FIXTURE_READY"))return;
        try{test.tickProgram(event.getServer());}catch(Exception error){test.result="FAIL";JsonObject failure=new JsonObject();failure.addProperty("name","exception");failure.addProperty("passed",false);failure.addProperty("detail",error.getClass().getSimpleName()+": "+error.getMessage());test.checks.add(failure);test.setDirty();com.mojang.logging.LogUtils.getLogger().error("HV server verification failed",error);}
    }
    private void tickProgram(MinecraftServer server){
        ticks++;stageTicks++;if(stageTicks>6000)throw new IllegalStateException("Fixture stage timeout "+stage);
        var ledger=HvProgramData.get(server);var test=machine(server,0);var proto=machine(server,1);var light=machine(server,2);var telemetry=machine(server,3);var solar=machine(server,4);
        for(int index=0;index<4;index++){var machine=machine(server,index);if(machine!=null&&machine.energy()!=null)machine.energy().energyContainer.addEnergy(512);}
        // Only this opt-in fixture accelerates physical flight; production remains one .05 s step/tick.
        if(stage.contains("FLIGHT")||stage.equals("P01_RESUMED"))for(int i=0;i<19;i++)UniverseClockSavedData.get(server).advanceTick();
        switch(stage){
            case "FORMING": {
                if(stageTicks<40)return;
                check("native Assimp present",cn.minerealms.ImmersiveAstra.launch.LaunchMeshes.available(),"dedicated distribution");
                int collisionParts=0;
                for(HvVehicle vehicle:HvVehicle.values())for(var part:HvMeshData.parts(vehicle))if(part.collision()){
                    var boxes=cn.minerealms.ImmersiveAstra.launch.LaunchMeshes.boxes(server.overworld(),part.id());
                    check("native fit "+part.id(),!boxes.isEmpty()&&boxes.size()<=4096,boxes.size());collisionParts++;
                }
                check("P01 through H40 collision parts fitted",collisionParts==44,collisionParts);
                for(int i=0;i<5;i++){var m=machine(server,i);if(!m.isFormed())m.checkPatternWithLock();check("GT structure "+i+" formed",m.isFormed(),m.status());}
                var catalog=cn.minerealms.ImmersiveAstra.core.progression.ProgressionCatalog.STANDARD;
                check("LV no aerospace",catalog.families().stream().noneMatch(f->catalog.isVoltageEligible(f.id(),cn.minerealms.ImmersiveAstra.core.progression.Tier.LV)),"catalog");
                check("MV no vehicle",catalog.families().stream().noneMatch(f->catalog.isVoltageEligible(f.id(),cn.minerealms.ImmersiveAstra.core.progression.Tier.MV)),"catalog");
                check("L10 research rejected",!light.action("assemble",OWNER),light.status());
                manufacture(server,"ground_article",ItemStack.EMPTY);next("MANUFACTURE_GROUND");break;
            }
            case "MANUFACTURE_GROUND": {
                ItemStack article=manufactured();if(article.isEmpty())return;
                supply(test,article,300,600,1_000_000);
                check("ground test starts",test.action("test",OWNER),test.status());next("GROUND_TEST");break;
            }
            case "GROUND_TEST": {
                if(!test.status().equals("ground_certified"))return;
                check("ground certified from real work",ledger.progress(OWNER).groundProof!=null,test.spentEu());
                check("static fire consumed fluids",test.spentFuel()==200&&test.spentOxygen()==400,List.of(test.spentFuel(),test.spentOxygen()));
                check("ground article consumed",!contains(test.input(),HvContent.GROUND_ARTICLE.get()),"input bus");
                check("ground certificate exported",contains(test.output(),HvContent.GROUND_CERTIFICATE.get()),"output bus");
                check("ground energy consumed",test.spentEu()==100_000,test.spentEu());
                manufacture(server,"p01_kit",extract(test.output(),HvContent.GROUND_CERTIFICATE.get()));next("MANUFACTURE_P01");break;
            }
            case "MANUFACTURE_P01": {
                ItemStack kit=manufactured();if(kit.isEmpty())return;
                supply(proto,kit,HvVehicle.P01.fuelMb,HvVehicle.P01.oxygenMb,1_000_000);
                check("P01 assembled",proto.action("assemble",OWNER),proto.status());
                check("P01 kit consumed",!contains(proto.input(),HvContent.P01_KIT.get()),"input bus");
                check("P01 missing fuel launch rejected",!proto.action("launch",OWNER),proto.status());
                check("P01 load begins",proto.action("load",OWNER),proto.status());next("P01_LOADING");break;
            }
            case "P01_LOADING": {
                if(proto.craft()==null||!proto.craft().loaded())return;
                check("P01 resource debit",proto.spentFuel()==HvVehicle.P01.fuelMb&&proto.spentOxygen()==HvVehicle.P01.oxygenMb&&proto.spentEu()==HvVehicle.P01.batteryEu,List.of(proto.spentFuel(),proto.spentOxygen(),proto.spentEu()));
                check("P01 launch starts",proto.action("launch",OWNER),proto.status());next("P01_PENDING");break;
            }
            case "P01_PENDING": {
                if(proto.craft()==null||proto.craft().missionId()==null)return;p01=proto.craft().missionId();check("P01 duplicate launch rejected",!proto.action("launch",OWNER),proto.status());next("P01_FLIGHT");break;
            }
            case "P01_FLIGHT", "P01_RESUMED": {
                var m=ledger.mission(p01);if(m==null)return;if(!m.active&&!m.landed)throw new IllegalStateException("P01 failed: "+m.failure);
                if(!m.collected)return;
                check("P01 crossed 100km",m.peak>=100_000,m.peak);check("P01 is ballistic not orbit",!m.orbit,m.orbit);check("P01 recovered and collected",m.landed&&m.flight&&m.collected,m.phase);
                check("P01 real two-dimension roundtrip",m.transfers==2,m.transfers);check("P01 thermal sample exported",contains(proto.output(),HvContent.THERMAL_SAMPLE.get()),"output bus");
                moveProof(proto,telemetry,HvContent.FLIGHT_DATA.get());
                check("telemetry forged proof rejected",ledger.validProof(HvContent.FLIGHT_DATA.get().getDefaultInstance())==null,"blank data item");
                telemetry.energy().energyContainer.addEnergy(1_000_000);check("P01 analysis starts",telemetry.action("analyze",OWNER),telemetry.status());next("P01_ANALYSIS");break;
            }
            case "P01_ANALYSIS": {
                if(!ledger.progress(OWNER).guidance)return;check("P01 server guidance granted",ledger.mission(p01).analyzed,"ledger");check("guidance manufactured",contains(telemetry.output(),HvContent.GUIDANCE_DATA.get()),"output bus");
                check("same proof cannot analyze twice",!ledger.analyze(ledger.flightProof(ledger.mission(p01)),OWNER),"replay rejected");
                manufacture(server,"l10_kit",extract(telemetry.output(),HvContent.GUIDANCE_DATA.get()));next("MANUFACTURE_L10");break;
            }
            case "MANUFACTURE_L10": {
                ItemStack kit=manufactured();if(kit.isEmpty())return;
                supply(light,kit,HvVehicle.L10.fuelMb,HvVehicle.L10.oxygenMb,1_000_000);
                check("L10 assembled after telemetry",light.action("assemble",OWNER),light.status());check("L10 load begins",light.action("load",OWNER),light.status());next("L10_LOADING");break;
            }
            case "L10_LOADING": {
                if(light.craft()==null||!light.craft().loaded())return;check("L10 resource debit",light.spentFuel()==HvVehicle.L10.fuelMb&&light.spentOxygen()==HvVehicle.L10.oxygenMb&&light.spentEu()==HvVehicle.L10.batteryEu,List.of(light.spentFuel(),light.spentOxygen(),light.spentEu()));
                check("L10 launch starts",light.action("launch",OWNER),light.status());next("L10_PENDING");break;
            }
            case "L10_PENDING": {if(light.craft()==null||light.craft().missionId()==null)return;l10=light.craft().missionId();next("L10_FLIGHT");break;}
            case "L10_FLIGHT": {
                var m=ledger.mission(l10);if(m==null)return;if(!m.active&&!m.landed)throw new IllegalStateException("L10 failed: "+m.failure);if(!m.collected)return;
                check("L10 stable orbit verified",m.orbit,m.peak);check("L10 recovered",m.landed&&m.collected,m.phase);check("L10 two-dimension roundtrip",m.transfers==2,m.transfers);
                check("L10 stage/fairing/payload separation",m.separations==4,m.separations);moveProof(light,telemetry,HvContent.ORBITAL_DATA.get());
                check("L10 analysis starts",telemetry.action("analyze",OWNER),telemetry.status());next("L10_ANALYSIS");break;
            }
            case "L10_ANALYSIS": {
                if(!ledger.progress(OWNER).orbital)return;
                check("orbital research persisted",ledger.mission(l10).analyzed,"ledger");check("only two recovered flights",ledger.progress(OWNER).recoveredFlights==2,ledger.progress(OWNER).recoveredFlights);
                check("telemetry paid HV power",telemetry.spentEu()==192_000,telemetry.spentEu());
                check("no duplicate mission records",ledger.missions().size()==2,ledger.missions().size());
                check("three production manufacturing runs",manufacturingRuns.size()==3,manufacturingRuns.size());
                for(var mission:ledger.missions())check(mission.vehicle+" finite resource accounting",mission.used>0&&Math.abs(mission.used+mission.jettisoned-mission.vehicle.propellantMass())<.001&&mission.energy>0&&mission.energy<mission.vehicle.batteryEu,List.of(mission.used,mission.jettisoned,mission.energy));
                // Exact production solar output also has independent day/night/occlusion assertions in verifyCelestial.
                check("solar formed with real HV dynamo",solar.isFormed()&&solar.energy()!=null,solar.status());
                check("solar produced real EU",solar.generatedEu()>0,solar.generatedEu());
                UniverseClockSavedData.get(server).pause(true);
                double before=cn.minerealms.ImmersiveAstra.platform.forge.CelestialService.photovoltaicPower(server.overworld().dimension().location(),49,.2);
                server.overworld().setDayTime(18000);
                double after=cn.minerealms.ImmersiveAstra.platform.forge.CelestialService.photovoltaicPower(server.overworld().dimension().location(),49,.2);
                check("solar independent from vanilla night",Double.compare(before,after)==0,List.of(before,after));
                server.overworld().setBlockAndUpdate(solar.world(1,4,1),Blocks.STONE.defaultBlockState());next("SOLAR_BLOCKED");break;
            }
            case "SOLAR_BLOCKED": {
                if(stageTicks<40)return;check("physical roof stops solar",solar.currentPower()==0&&solar.status().equals("solar_obstructed"),solar.status());
                server.overworld().setBlockAndUpdate(solar.world(1,4,1),Blocks.AIR.defaultBlockState());next("SOLAR_RESTORED");break;
            }
            case "SOLAR_RESTORED": {
                if(stageTicks<40)return;check("solar resumes after roof removal",solar.currentPower()>0,solar.currentPower());UniverseClockSavedData.get(server).pause(false);
                var broken=proto.world(0,0,1);server.overworld().setBlockAndUpdate(broken,Blocks.AIR.defaultBlockState());proto.checkPatternWithLock();next("STRUCTURE_BREAK");break;
            }
            case "STRUCTURE_BREAK": {
                if(stageTicks<20)return;check("broken pad invalidates GT",!proto.isFormed(),proto.status());check("invalid pad rejects actions",!proto.action("assemble",OWNER),proto.status());result="PASS";stage="COMPLETE";setDirty();break;
            }
            default:throw new IllegalStateException("Unknown fixture stage "+stage);
        }
        setDirty();
    }
    private static boolean contains(ItemBusPartMachine bus,net.minecraft.world.item.Item item){if(bus==null)return false;for(int slot=0;slot<bus.getInventory().getSlots();slot++)if(bus.getInventory().getStackInSlot(slot).is(item))return true;return false;}
    private void manufacture(MinecraftServer server,String logical,ItemStack proof){
        if(manufacturing==null)manufacturing=new HvManufacturingFixture(server);
        if(logical.equals("p01_kit"))manufacturing.injectCertificate(proof);
        if(logical.equals("l10_kit"))manufacturing.injectGuidance(proof);
        JsonObject audit=manufacturing.audit();
        check(logical+" registered HV recipe audit",audit.get("expectedOk").getAsBoolean()&&audit.get("protectedClean").getAsBoolean(),audit);
        check(logical+" production starts",manufacturing.begin(logical),manufacturing.audit());
    }
    private ItemStack manufactured(){
        if(manufacturing==null)throw new IllegalStateException("Missing manufacturing fixture");
        JsonObject audit=manufacturing.tick();
        if(audit.get("status").getAsString().equals("FAILED")||!audit.getAsJsonArray("errors").isEmpty())throw new IllegalStateException("Assembler: "+audit);
        if(!manufacturing.finished())return ItemStack.EMPTY;
        check(audit.get("target").getAsString()+" produced by real assembler",audit.get("overall").getAsBoolean(),audit.getAsJsonArray("executions"));
        manufacturingRuns.add(audit);setDirty();return manufacturing.takeResult();
    }
    private static ItemStack extract(ItemBusPartMachine bus,net.minecraft.world.item.Item item){
        for(int slot=0;slot<bus.getInventory().getSlots();slot++)if(bus.getInventory().getStackInSlot(slot).is(item))return bus.getInventory().extractItemInternal(slot,1,false);
        throw new IllegalStateException("Missing earned item "+item);
    }
    private static void supply(HvGroundMachine machine,ItemStack kit,int fuel,int oxygen,long energy){
        ItemStack rest=machine.input().getInventory().insertItemInternal(0,kit,false);if(!rest.isEmpty())throw new IllegalStateException("Fixture input full");
        var f=ForgeRegistries.FLUIDS.getValue(ResourceLocation.parse("gtceu:light_fuel"));var o=ForgeRegistries.FLUIDS.getValue(ResourceLocation.parse("gtceu:liquid_oxygen"));
        if(f==null||o==null)throw new IllegalStateException("Missing baseline GT propellant");
        if(machine.fluid(0).tank.fill(new FluidStack(f,fuel),IFluidHandler.FluidAction.EXECUTE)!=fuel||machine.fluid(1).tank.fill(new FluidStack(o,oxygen),IFluidHandler.FluidAction.EXECUTE)!=oxygen)throw new IllegalStateException("Fixture hatch capacity");
        machine.energy().energyContainer.addEnergy(energy);
    }
    private static void moveProof(HvGroundMachine source,HvGroundMachine target,net.minecraft.world.item.Item item){
        for(int slot=0;slot<source.output().getInventory().getSlots();slot++)if(source.output().getInventory().getStackInSlot(slot).is(item)){
            ItemStack proof=source.output().getInventory().extractItemInternal(slot,1,false);ItemStack left=target.input().getInventory().insertItemInternal(0,proof,false);if(!left.isEmpty())throw new IllegalStateException("Telemetry input full");return;
        }throw new IllegalStateException("Missing recovered data");
    }
    private JsonObject summary(MinecraftServer server,UUID id){
        JsonObject out=new JsonObject();var mission=id==null?null:HvProgramData.get(server).mission(id);if(mission==null)return out;
        out.addProperty("mission",id.toString());out.addProperty("phase",mission.phase);out.addProperty("elapsed",mission.elapsed);out.addProperty("peak",mission.peak);out.addProperty("used",mission.used);out.addProperty("jettisoned",mission.jettisoned);out.addProperty("energy",mission.energy);out.addProperty("orbit",mission.orbit);out.addProperty("flight",mission.flight);out.addProperty("active",mission.active);out.addProperty("collected",mission.collected);out.addProperty("analyzed",mission.analyzed);return out;
    }
    private JsonObject status(MinecraftServer server){
        JsonObject out=new JsonObject();var ledger=HvProgramData.get(server);out.addProperty("result",result);out.addProperty("stage",stage);out.addProperty("checkpoint",checkpoint);out.addProperty("owner",OWNER.toString());out.add("checks",checks.deepCopy());out.add("p01",summary(server,p01));out.add("l10",summary(server,l10));out.addProperty("guidance",ledger.progress(OWNER).guidance);out.addProperty("orbital",ledger.progress(OWNER).orbital);out.addProperty("missionCount",ledger.missions().size());out.addProperty("recoveredFlights",ledger.progress(OWNER).recoveredFlights);
        out.add("manufacturing",manufacturingRuns.deepCopy());if(manufacturing!=null&&stage.startsWith("MANUFACTURE"))out.add("assembler",manufacturing.audit());
        JsonArray machines=new JsonArray();for(int i=0;i<5;i++){var m=machine(server,i);JsonObject value=new JsonObject();value.addProperty("kind",i);if(m!=null){value.addProperty("status",m.status());value.addProperty("spentEu",m.spentEu());value.addProperty("spentFuel",m.spentFuel());value.addProperty("storedEu",m.energy()==null?0:m.energy().energyContainer.getEnergyStored());}machines.add(value);}out.add("machines",machines);return out;
    }
    @SubscribeEvent public static void commands(RegisterCommandsEvent event){
        IaCommands.mount(event.getDispatcher(), IaCommands.admin().then(Commands.literal("hv").requires(s->s.hasPermission(2))
            .then(Commands.literal("fixture").executes(c->{try{get(c.getSource().getServer()).fixture(c.getSource().getServer());c.getSource().sendSuccess(()->Component.literal("ASTRA_HV_FIXTURE READY"),false);return 1;}catch(Exception e){c.getSource().sendFailure(Component.literal(e.getMessage()));return 0;}}))
            .then(Commands.literal("verify").then(Commands.literal("start").executes(c->{get(c.getSource().getServer()).start(c.getSource().getServer());c.getSource().sendSuccess(()->Component.literal("ASTRA_HV_VERIFY STARTED"),false);return 1;}))
                .then(Commands.literal("resume").executes(c->{get(c.getSource().getServer()).resume(c.getSource().getServer());c.getSource().sendSuccess(()->Component.literal("ASTRA_HV_VERIFY RESUMED"),false);return 1;})))
            .then(Commands.literal("status").executes(c->{c.getSource().sendSuccess(()->Component.literal("ASTRA_HV_STATUS "+get(c.getSource().getServer()).status(c.getSource().getServer())),false);return 1;}))
            .then(Commands.literal("action").then(Commands.argument("pos",BlockPosArgument.blockPos()).then(Commands.argument("action",StringArgumentType.word())
                    .suggests((ctx,builder) -> net.minecraft.commands.SharedSuggestionProvider.suggest(java.util.List.of(
                            "hold","assemble","assemble_thaumic_ev","assemble_starlight_ev","assemble_thaumic_iv","assemble_starlight_iv",
                            "load","unload","new_station","next_station","launch","cancel_cargo","test","vacuum_test",
                            "crew_certify","analyze_sample","analyze","recover"),builder))
                    .executes(c->{var source=c.getSource();var pos=BlockPosArgument.getLoadedBlockPos(c,"pos");if(source.getPlayer()==null||source.getPlayer().distanceToSqr(Vec3.atCenterOf(pos))>64)return 0;if(!(MetaMachine.getMachine(source.getLevel(),pos) instanceof HvGroundMachine m))return 0;return m.action(StringArgumentType.getString(c,"action"),source.getPlayer().getUUID())?1:0;}))))));
    }
    private static HvVerification load(CompoundTag tag){
        HvVerification loaded=loadBase(tag);if(tag.contains("Manufacturing"))for(JsonElement e:JsonParser.parseString(tag.getString("Manufacturing")).getAsJsonArray())loaded.manufacturingRuns.add(e);return loaded;
    }
    private static HvVerification loadBase(CompoundTag tag){
        HvVerification value=new HvVerification();if(tag.getInt("Schema")!=1)throw new IllegalStateException("Invalid HV fixture schema");value.result=tag.getString("Result");value.stage=tag.getString("Stage");value.checkpoint=tag.getString("Checkpoint");value.built=tag.getBoolean("Built");value.ticks=tag.getLong("Ticks");value.stageTicks=tag.getLong("StageTicks");if(tag.hasUUID("P01"))value.p01=tag.getUUID("P01");if(tag.hasUUID("L10"))value.l10=tag.getUUID("L10");for(JsonElement e:JsonParser.parseString(tag.getString("Checks")).getAsJsonArray())value.checks.add(e);return value;
    }
    @Override public CompoundTag save(CompoundTag tag){tag.putInt("Schema",1);tag.putString("Result",result);tag.putString("Stage",stage);tag.putString("Checkpoint",checkpoint);tag.putBoolean("Built",built);tag.putLong("Ticks",ticks);tag.putLong("StageTicks",stageTicks);if(p01!=null)tag.putUUID("P01",p01);if(l10!=null)tag.putUUID("L10",l10);tag.putString("Checks",checks.toString());tag.putString("Manufacturing",manufacturingRuns.toString());return tag;}
}
