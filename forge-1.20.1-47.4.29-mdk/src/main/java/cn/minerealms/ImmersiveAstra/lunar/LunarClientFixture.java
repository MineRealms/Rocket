package cn.minerealms.ImmersiveAstra.lunar;

import cn.minerealms.ImmersiveAstra.ExampleMod;
import cn.minerealms.ImmersiveAstra.hv.HvProgramData;
import cn.minerealms.ImmersiveAstra.hv.HvVehicle;
import cn.minerealms.ImmersiveAstra.hv.gt.*;
import cn.minerealms.ImmersiveAstra.station.*;
import com.gregtechceu.gtceu.api.GTValues;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.common.data.*;
import com.gregtechceu.gtceu.common.machine.multiblock.part.*;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.UuidArgument;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import net.minecraftforge.items.ItemStackHandler;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;

/** Opt-in, finite test supplies for missions operated by an online client. */
@Mod.EventBusSubscriber(modid=ExampleMod.MODID)
public final class LunarClientFixture extends SavedData {
    private static final BlockPos[] PADS={new BlockPos(0,81,80),new BlockPos(64,81,80)};
    private static final String KEY="immersiveastra_lunar_client_fixture";
    private UUID owner,stationSource;
    private boolean started,ready;
    private final long[][] reserves=new long[3][3];

    private static boolean enabled(){return Boolean.getBoolean("astra.lunar.clientFixture");}
    private static LunarClientFixture get(MinecraftServer server){return server.overworld().getDataStorage().computeIfAbsent(LunarClientFixture::load,LunarClientFixture::new,KEY);}
    private static void require(){if(!enabled())throw new IllegalStateException("Requires -Dastra.lunar.clientFixture=true on the server JVM (integrated or dedicated)");}
    private HvGroundMachine pad(MinecraftServer server,int index){return MetaMachine.getMachine(server.overworld(),PADS[index]) instanceof HvGroundMachine p?p:null;}

    private void setup(MinecraftServer server,ServerPlayer player){
        require();
        if(server.getPlayerList().getPlayer(player.getUUID())!=player)throw new IllegalStateException("Target must be an online client player");
        if(started){
            if(!player.getUUID().equals(owner))throw new IllegalStateException("Fixture already belongs to "+owner);
            if(!ready)throw new IllegalStateException("Previous setup incomplete; use a fresh test world, never repeat provisioning");
            return;
        }
        if(!StationData.get(server).all().isEmpty()||!HvProgramData.get(server).missions().isEmpty())throw new IllegalStateException("Use a fresh test world without stations or missions");
        int empty=0;for(int i=0;i<36;i++)if(player.getInventory().getItem(i).isEmpty())empty++;
        if(empty<4)throw new IllegalStateException("Player needs four empty main inventory slots");
        var level=server.overworld();var layout=HvLayout.pad(HvVehicle.C20);
        // Refuse to erase existing machines, inventories, or other block entities.
        for(BlockPos site:PADS)for(int x=-4;x<layout.width()+4;x++)for(int z=-4;z<layout.depth()+4;z++)for(int y=-2;y<63;y++){
            BlockPos pos=site.offset(x-layout.controllerX(),y,z-layout.controllerZ());
            if(level.getBlockEntity(pos)!=null)throw new IllegalStateException("Existing block entity in fixture area: "+pos);
        }
        owner=player.getUUID();started=true;setDirty();
        // Mark provisioning before mutations: a repeated command cannot mint replacement hardware.
        for(BlockPos site:PADS){
            for(int x=-4;x<layout.width()+4;x++)for(int z=-4;z<layout.depth()+4;z++){
                BlockPos floor=site.offset(x-layout.controllerX(),-2,z-layout.controllerZ());level.getChunk(floor);level.setChunkForced(floor.getX()>>4,floor.getZ()>>4,true);
                level.setBlockAndUpdate(floor,Blocks.STONE.defaultBlockState());
                for(int y=1;y<65;y++)level.setBlockAndUpdate(floor.above(y),Blocks.AIR.defaultBlockState());
            }
            for(var c:layout.cells()){
                var block=switch(c.symbol()){
                    case 'S'->HvMachines.LP2.getBlock();case 'C','H'->GTBlocks.CASING_STEEL_SOLID.get();
                    case 'I'->GTMachines.ITEM_IMPORT_BUS[GTValues.HV].getBlock();case 'O'->GTMachines.ITEM_EXPORT_BUS[GTValues.HV].getBlock();
                    case 'F'->GTMachines.FLUID_IMPORT_HATCH[GTValues.HV].getBlock();case 'E'->GTMachines.ENERGY_INPUT_HATCH[GTValues.HV].getBlock();default->Blocks.AIR;
                };
                BlockPos pos=site.offset(c.x()-layout.controllerX(),c.y()-1,c.z()-layout.controllerZ());level.setBlockAndUpdate(pos,block.defaultBlockState());
                var machine=MetaMachine.getMachine(level,pos);if(machine!=null)machine.setFrontFacing(Direction.NORTH);
            }
        }
        for(int i=0;i<2;i++){
            var p=pad(server,i);if(p==null||p.input()==null)throw new IllegalStateException("LP2 or input bus missing");
            p.checkPatternWithLock();
            var cargo=new ArrayList<ItemStack>();cargo.add(new ItemStack(LunarContent.C20_KIT.get()));
            if(i==0){for(var entry:StationTemplate.bill().entrySet()){
                int left=entry.getValue();while(left>0){int count=Math.min(left,entry.getKey().getMaxStackSize());cargo.add(new ItemStack(entry.getKey(),count));left-=count;}
            }cargo.add(new ItemStack(LunarContent.STATION_KIT.get()));}
            var inventory=p.input().getInventory();var plan=new ItemStackHandler(inventory.getSlots());
            for(int slot=0;slot<inventory.getSlots();slot++)plan.setStackInSlot(slot,inventory.getStackInSlot(slot).copy());
            for(ItemStack stack:cargo){ItemStack left=stack.copy();for(int slot=0;slot<plan.getSlots()&&!left.isEmpty();slot++)left=plan.insertItem(slot,left,false);if(!left.isEmpty())throw new IllegalStateException("Station bill exceeds pad input capacity");}
            for(ItemStack stack:cargo){ItemStack left=stack.copy();for(int slot=0;slot<inventory.getSlots()&&!left.isEmpty();slot++)left=inventory.insertItemInternal(slot,left,false);if(!left.isEmpty())throw new IllegalStateException("Pad input changed during provisioning");}
            reserves[i]=new long[]{60000,108000,8000000};
        }
        for(Item item:List.of(LunarContent.TRANSFER_STAGE.get(),LunarContent.LANDER.get(),LunarContent.LIFE_SUPPORT.get(),LunarContent.EVA_KIT.get()))
            if(!player.getInventory().add(new ItemStack(item)))throw new IllegalStateException("Player inventory changed during provisioning");
        var hv=HvProgramData.get(server);hv.certifyGround(owner);hv.progress(owner).guidance=true;hv.progress(owner).orbital=true;hv.setDirty();
        ready=true;setDirty();ground(server,player,0);
    }

    private void ground(MinecraftServer server,ServerPlayer player,int index){
        require();if(!ready||!player.getUUID().equals(owner))throw new IllegalStateException("Setup this online player first");
        if(player.isPassenger())throw new IllegalStateException("Leave the vehicle normally before ground teleport");
        BlockPos site=PADS[index];player.teleportTo(server.overworld(),site.getX()+.5,site.getY()-1,site.getZ()-2.5,0,0);
    }
    private void stationSupply(MinecraftServer server,UUID id){
        require();if(!ready)throw new IllegalStateException("Setup required");
        var s=StationData.get(server).station(id);
        if(s==null||!s.owns(owner)||s.status!=StationData.Status.READY)throw new IllegalStateException("Owned READY station required");
        if(stationSource!=null){if(!stationSource.equals(id))throw new IllegalStateException("Finite station source already assigned to "+stationSource);return;}
        stationSource=id;reserves[2]=new long[]{200000,360000,8000000};setDirty();
    }
    private static int fill(FluidHatchPartMachine hatch,String id,long reserve){
        if(hatch==null||reserve<=0)return 0;var fluid=ForgeRegistries.FLUIDS.getValue(ResourceLocation.parse(id));
        if(fluid==null)return 0;return hatch.tank.fill(new FluidStack(fluid,(int)Math.min(2000,reserve)),IFluidHandler.FluidAction.EXECUTE);
    }
    private void supply(int index,FluidHatchPartMachine fuel,FluidHatchPartMachine lox,EnergyHatchPartMachine energy){
        long[] source=reserves[index];
        int f=fill(fuel,"gtceu:light_fuel",source[0]),o=fill(lox,"gtceu:liquid_oxygen",source[1]);
        long e=energy==null?0:Math.max(0,energy.energyContainer.addEnergy(Math.min(100000,source[2])));
        source[0]-=f;source[1]-=o;source[2]-=e;if(f+o+e>0)setDirty();
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent event){
        if(event.phase!=TickEvent.Phase.END||!enabled())return;var self=get(event.getServer());if(!self.ready)return;
        for(int i=0;i<2;i++){var p=self.pad(event.getServer(),i);if(p!=null&&p.isFormed())self.supply(i,p.fluid(0),p.fluid(1),p.energy());}
        if(self.stationSource==null)return;var s=StationData.get(event.getServer()).station(self.stationSource);
        var host=event.getServer().getLevel(StationService.host(event.getServer()));
        if(s==null||s.status!=StationData.Status.READY||host==null)return;
        host.getChunk(s.anchor());
        var fluid=MetaMachine.getMachine(host,s.anchor().offset(0,2,0));var energy=MetaMachine.getMachine(host,s.anchor().offset(4,2,0));
        self.supply(2,fluid instanceof FluidHatchPartMachine f?f:null,fluid instanceof FluidHatchPartMachine f?f:null,energy instanceof EnergyHatchPartMachine e?e:null);
    }
    private String status(MinecraftServer server){
        StringBuilder out=new StringBuilder("owner=").append(owner).append(" started=").append(started).append(" ready=").append(ready)
            .append("; TEST-SEEDED ground/guidance/orbital, manufactured hardware and finite sources; no mission automation");
        for(int i=0;i<3;i++)out.append("; source[").append(i).append("] fuel/LOX/EU=").append(Arrays.toString(reserves[i]));
        out.append(" stationSource=").append(stationSource);
        for(int i=0;i<2;i++){var p=pad(server,i);out.append("; pad[").append(i).append("] ").append(PADS[i]).append(" ").append(p==null?"missing":p.status()+" formed="+p.isFormed());if(p!=null&&p.craft()!=null)out.append(" craft=").append(p.craft().getUUID()).append(" phase=").append(p.craft().computer().phase());}
        if(owner!=null)for(var s:StationData.get(server).owned(owner))out.append("; station=").append(s.id).append(" status=").append(s.status).append(" body=").append(s.body).append(" travel=").append(s.travel).append(" commissioned=").append(s.commissioned).append(" fuel/LOX/EU=").append(s.fuel).append('/').append(s.oxidizer).append('/').append(s.energy).append(" failure=").append(s.failure);
        return out.toString();
    }
    @SubscribeEvent public static void commands(RegisterCommandsEvent event){
        event.getDispatcher().register(Commands.literal("astra").then(Commands.literal("lunar").then(Commands.literal("client").requires(c->c.hasPermission(2)&&enabled())
            .then(Commands.literal("setup").then(Commands.argument("player",EntityArgument.player()).executes(c->{var self=get(c.getSource().getServer());self.setup(c.getSource().getServer(),EntityArgument.getPlayer(c,"player"));c.getSource().sendSuccess(()->Component.literal("Client fixture ready; TEST-SEEDED HV prerequisites, manufactured hardware, finite supplies. Operate mission buttons and board manually. "+self.status(c.getSource().getServer())),false);return 1;})))
            .then(Commands.literal("status").executes(c->{c.getSource().sendSuccess(()->Component.literal(get(c.getSource().getServer()).status(c.getSource().getServer())),false);return 1;}))
            .then(Commands.literal("station_supply").then(Commands.argument("station",UuidArgument.uuid()).executes(c->{var self=get(c.getSource().getServer());self.stationSupply(c.getSource().getServer(),UuidArgument.getUuid(c,"station"));c.getSource().sendSuccess(()->Component.literal("Finite station source enabled (idempotent); resources enter the actual hatch. "+self.status(c.getSource().getServer())),false);return 1;})))
            .then(Commands.literal("ground").then(Commands.argument("pad",com.mojang.brigadier.arguments.IntegerArgumentType.integer(0,1)).executes(c->{get(c.getSource().getServer()).ground(c.getSource().getServer(),c.getSource().getPlayerOrException(),com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(c,"pad"));return 1;}))))));
    }
    private static LunarClientFixture load(CompoundTag tag){
        if(tag.getInt("Schema")!=1)throw new IllegalStateException("Unsupported client fixture save");var self=new LunarClientFixture();
        self.started=tag.getBoolean("Started");self.ready=tag.getBoolean("Ready");if(tag.hasUUID("Owner"))self.owner=tag.getUUID("Owner");if(tag.hasUUID("StationSource"))self.stationSource=tag.getUUID("StationSource");
        for(int i=0;i<3;i++){long[] values=tag.getLongArray("Source"+i);long[] maximum=i==2?new long[]{200000,360000,8000000}:new long[]{60000,108000,8000000};if(values.length!=3)throw new IllegalStateException("Invalid source budget");for(int j=0;j<3;j++)if(values[j]<0||values[j]>maximum[j])throw new IllegalStateException("Invalid source reserve");self.reserves[i]=values;}
        if((self.started&&self.owner==null)||(self.ready&&!self.started))throw new IllegalStateException("Invalid fixture owner/state");return self;
    }
    @Override public CompoundTag save(CompoundTag tag){tag.putInt("Schema",1);tag.putBoolean("Started",started);tag.putBoolean("Ready",ready);if(owner!=null)tag.putUUID("Owner",owner);if(stationSource!=null)tag.putUUID("StationSource",stationSource);for(int i=0;i<3;i++)tag.putLongArray("Source"+i,reserves[i]);return tag;}
}
