package cn.minerealms.ImmersiveAstra.station;

import cn.minerealms.ImmersiveAstra.station.interior.*;
import cn.minerealms.ImmersiveAstra.station.lighting.*;
import cn.minerealms.ImmersiveAstra.station.airlock.StationPressure;
import cn.minerealms.ImmersiveAstra.lunar.LunarContent;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.capability.GTCapabilityHelper;
import com.gregtechceu.gtceu.common.data.GTItems;
import net.minecraft.core.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import net.minecraft.network.chat.Component;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import java.util.*;

@Mod.EventBusSubscriber(modid="immersiveastra")
public final class Horizon {
    private static StationData.Station station;
    private static BlockPos root, furnace;
    private static int tick;
    private static volatile boolean photo,done;
    private static void log(String msg){System.out.println("HORIZON "+msg);}
    private static final List<BlockPos> monitors=new ArrayList<>();
    private static void put(ServerLevel l,BlockPos p,BlockState st){l.setBlock(root.offset(p),st,2);}
    private static void build(ServerLevel l,ServerPlayer p){
        var data=StationData.get(l.getServer());
        if(!data.all().isEmpty())throw new IllegalStateException("Refusing to edit an occupied save");
        station=data.reserve(p.getUUID(),"地平线 · 远望一号");
        root=station.anchor();
        log("anchor="+root+" owner="+p.getUUID());
        var list=new ArrayList<StationAnnex>();
        for(var start:CabinYard.STARTER) {
            var port=start;
            for(int i=0;i<4;i++){
                int type=i<3?1:start.outward()==Direction.WEST?0:2;
                var design=new CabinDesign(4,i==1?13:11,false,0,type,4);
                var annex=StationAnnex.custom(port,design,0,UUID.randomUUID());
                list.add(annex);
                if(i<3)port=annex.exits().get(0);
            }
        }
        station.annexes.addAll(list);
        StationService.keep(l.getServer(),station,true);
        StationService.stationChunks(station).forEach(c->l.getChunk(c.x,c.z));
        for(var cell:StationTemplate.cells(station))put(l,cell.local(),cell.state());
        station.cursor=StationTemplate.cells(station).size();
        station.energy=7800000;station.oxygen=station.absorber=16500;
        station.status=StationData.Status.READY;
        var core=(StationMachine)MetaMachine.getMachine(l,station.core());
        core.setFrontFacing(Direction.NORTH);
        for(var start:CabinYard.STARTER)CabinDesign.starterAdapter(start).forEach((pos,role)->put(l,pos,CabinPlatform.state(role,start.outward())));
        for(var a:list) {
            for(var cell:a.blocks())put(l,cell.local(),cell.state());
            a.design.fittings(a.parent(),0,3).forEach((pos,role)->put(l,pos,CabinPlatform.state(role,a.parent().outward())));
        }
        if(core.checkPatternWithLock() && (!core.isFormed() || core.getParts().isEmpty()))core.onStructureFormed();
        log("initial core="+core.isFormed()+" intact="+StationTemplate.structureIntact(l,station));
        for(var a:list) {
            var gate=StationTopology.gate(station,root.offset(a.parent().lower()));
            boolean opened=gate!=null && StationTopology.cycle(l,station,gate,true);
            log("gate "+a.parent().lower()+" open="+opened+" defects="+StationTopology.pressure(l,station).breaches().stream().limit(4).toList());
        }
        StationPressure.invalidate(l,station);
        for(var a:list) {
            int center=a.entrance().lower().relative(a.parent().outward(),a.design.depth()/2).getX();
            int kind=switch(center){case -54->0;case -40->1;case -25,-10->2;case 14->3;case 29->0;case 44->4;default->5;};
            int rail=center<0?1:-1;
            int width=a.design.depth()/2-1;
            for(int i=-width;i<=width;i++){
                if(i==0 || i==-1 || i==1 || i==2 || i==-2 || Math.abs(i)==width) {
                    int k=i==0 ? kind : Math.abs(i)==1 && center!=-10 && center!=44 ?
                        (i<0 ? (kind==0?1:kind) : (kind==3?4:5)) : 6;
                    unit(l,center+i,2,rail,k);
                }
                if(Math.abs(i)<=width-1 && center!=44)unit(l,center+i,3,rail,6);
                if(center!=44 && (Math.abs(i)==width || Math.abs(i)==width-1))unit(l,center+i,1,-rail,6);
            }
            if(center!=-10&&center!=44)unit(l,center+3,2,-rail,kind==2?2:1);
            if(center==-54 || center==-40 || center==14 || center==29 || center==58){
                for(int i=-2;i<=2;i++){
                    var p1=new BlockPos(center+i,1,15+rail*3);
                    if(l.isEmptyBlock(root.offset(p1)))put(l,p1,StationBlocks.RIB.get().defaultBlockState());
                }
            }
            if(center==-25 || center==-10) {
                put(l,new BlockPos(center-2,1,18),StationEquipment.OBSERVATORY.get().defaultBlockState());
                if(center==-25)put(l,new BlockPos(center+2,1,18),StationEquipment.ESSENTIA_LAB.get().defaultBlockState());
            }
            for(int sign:new int[]{-1,1}){
                var pos=new BlockPos(center,sign==1?5:-1,15);
                if(l.isEmptyBlock(root.offset(pos)))put(l,pos,StationLighting.PANEL.get().facing(sign==1?Direction.DOWN:Direction.UP));
            }
        }
        furnace=root.offset(27,2,18);
        var machine=ForgeRegistries.BLOCKS.getValue(ResourceLocation.parse("gtceu:mv_electric_furnace"));
        if(machine!=null && machine!=Blocks.AIR){
            l.setBlock(furnace,machine.defaultBlockState(),2);
            var gt=MetaMachine.getMachine(l,furnace);
            if(gt!=null)gt.setFrontFacing(Direction.NORTH);
            log("MV outlet "+StationWallPower.install(l,station,furnace.south(),Direction.NORTH));
        } else log("missing furnace");
        station.revision++;
        data.setDirty();
        StationVisibility.publish(l.getServer());
        StationService.allowSiteTransition(p);
        p.setGameMode(GameType.CREATIVE);
        p.teleportTo(l,root.getX()-56.5,root.getY()+1.05,root.getZ()+15.5,-69f,1.5f);
        p.setDeltaMovement(Vec3.ZERO);
        p.getAbilities().flying=false;p.onUpdateAbilities();
        p.getInventory().add(new ItemStack(StationEquipment.DIAGNOSTIC.get()));
        p.getInventory().add(new ItemStack(StationLighting.DIMMER.get()));
        p.getInventory().add(GTItems.TOOL_DATA_STICK.asStack());
        p.getInventory().add(new ItemStack(LunarContent.SUPPLY_CARTRIDGE.get(),8));
        p.getInventory().add(new ItemStack(LunarContent.EVA_KIT.get()));
        for(var item:StationInteriors.PARTS)p.getInventory().add(new ItemStack(item.get(),12));
        p.getInventory().add(new ItemStack(Items.RAW_IRON,12));
        p.getInventory().add(new ItemStack(StationBlocks.CASING.get(),64));
        p.getInventory().add(new ItemStack(StationLighting.PANEL.get(),24));
        p.getInventory().selected=8; p.getInventory().setItem(18,p.getInventory().removeItemNoUpdate(8));log("built "+monitors.size()+" monitors");
    }
    private static void unit(ServerLevel l,int x,int y,int rail,int k){
        var local=new BlockPos(x,y,15+3*rail);
        var face=rail>0?Direction.NORTH:Direction.SOUTH;
        var wall=root.offset(local).relative(face.getOpposite());
        if(l.getBlockState(wall).is(StationBlocks.WINDOW.get()) || !l.isEmptyBlock(root.offset(local)))return;
        var state=StationInteriors.TERMINAL.get().defaultBlockState().setValue(InteriorTerminal.FACING,face).setValue(InteriorTerminal.KIND,k);
        if(!state.canSurvive(l,root.offset(local)))return;
        put(l,local,state);
        if(k!=6)monitors.add(root.offset(local));
    }
    @SubscribeEvent public static void tick(TickEvent.ServerTickEvent e) {
        if(done || e.phase!=TickEvent.Phase.END || !e.getServer().isSingleplayer() || !"build".equals(System.getProperty("longhall.mode")))return;
        var server=e.getServer();
        var players=server.getPlayerList().getPlayers();
        if(players.size()!=1 || !server.getWorldData().getLevelName().contains("地平线"))return;
        var p=players.get(0);
        var l=server.getLevel(StationService.host(server));
        if(l==null)return;
        try {
            if(++tick==35)build(l,p);
            if(tick==75){
                HallHatches.install(l,station,p);
                var at=root.offset(41,1,12);
                l.getBlockEntity(at).getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER,Direction.WEST)
                    .ifPresent(bus->log("ore remainder "+bus.insertItem(0,new ItemStack(Items.RAW_IRON,4),false)));
                l.getBlockEntity(root.offset(45,1,12)).getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.FLUID_HANDLER,Direction.WEST)
                    .ifPresent(tank->log("water fill "+tank.fill(new net.minecraftforge.fluids.FluidStack(net.minecraft.world.level.material.Fluids.WATER,1000),net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.EXECUTE)));
                l.getBlockEntity(furnace).getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER,Direction.NORTH)
                    .ifPresent(inv->log("furnace remainder "+inv.insertItem(0,new ItemStack(Items.RAW_IRON,3),false)));
            }
            if(tick==135)TerminalService.open(p,root.offset(-54,2,18));
            if(tick==185)net.minecraft.client.Minecraft.getInstance().execute(()->{
                var mc=net.minecraft.client.Minecraft.getInstance();
                if(mc.screen instanceof TerminalScreen) mc.setScreen(null);
            });
            if(tick==165 || tick==240) {
                var core=(StationMachine)MetaMachine.getMachine(l,station.core());
                var pressure=StationTopology.pressure(l,station);
                var ec=GTCapabilityHelper.getEnergyContainer(l,furnace,Direction.SOUTH);
                int online=0,ports=0,clear=0,air=0;
                for(var pos:monitors)if(l.getBlockEntity(pos) instanceof TerminalEntity t && t.online())online++;else log("offline "+pos.subtract(root));
                for(int x:new int[]{41,45}){
                    var be=l.getBlockEntity(root.offset(x,3,12));
                    if(be!=null){
                        be.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER,Direction.WEST)
                            .ifPresent(bus->log("item output "+bus.getStackInSlot(0)));
                        be.getCapability(net.minecraftforge.common.capabilities.ForgeCapabilities.FLUID_HANDLER,Direction.WEST)
                            .ifPresent(tank->log("fluid output "+tank.getFluidInTank(0).getAmount()));
                    }
                }
                for(int x:new int[]{41,45})for(int y:new int[]{1,3})if(MetaMachine.getMachine(l,root.offset(x,y,12))!=null)ports++;
                for(int x=-58;x<=62;x++) {
                    var pos=root.offset(x,2,15);
                    if(l.noCollision(AABB.ofSize(Vec3.atCenterOf(pos),.99,1.49,1.49)))clear++;
                    else log("obstruction "+x+" "+l.getBlockState(pos));
                    if(pressure.habitable().contains(new BlockPos(x,2,15)))air++;
                }
                log("CHECK core="+core.isFormed()+" status="+station.status+" clear="+clear+"/121 air="+air+"/121 leaks="+pressure.breaches().stream().limit(4).toList()+" monitors="+online+"/"+monitors.size()+" ports="+ports+" furnaceEU="+(ec==null?-1:ec.getEnergyStored())+" player="+p.position());
                server.saveEverything(false,true,true);
                photo=true;
                if(tick==240)done=true;
            }
        } catch(Throwable ex){ex.printStackTrace();log("FAIL "+ex);done=true;}
    }
    @SubscribeEvent public static void render(TickEvent.RenderTickEvent e) {
        if(photo&&e.phase==TickEvent.Phase.END) {
            photo=false;
            var mc=net.minecraft.client.Minecraft.getInstance();
            net.minecraft.client.Screenshot.grab(mc.gameDirectory,"hall-"+tick+".png",mc.getMainRenderTarget(),v->{});
        }
    }
}
