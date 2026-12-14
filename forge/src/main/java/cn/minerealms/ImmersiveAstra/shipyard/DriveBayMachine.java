package cn.minerealms.ImmersiveAstra.shipyard;

import cn.minerealms.ImmersiveAstra.shipyard.OrbitalShipyardTier.Hull;
import com.gregtechceu.gtceu.api.capability.recipe.IO;
import com.gregtechceu.gtceu.api.machine.IMachineBlockEntity;
import com.gregtechceu.gtceu.api.machine.TickableSubscription;
import com.gregtechceu.gtceu.api.machine.multiblock.WorkableElectricMultiblockMachine;
import com.gregtechceu.gtceu.api.machine.trait.RecipeLogic;
import com.gregtechceu.gtceu.api.recipe.RecipeHelper;
import com.lowdragmc.lowdraglib.syncdata.annotation.DescSynced;
import com.lowdragmc.lowdraglib.syncdata.annotation.Persisted;
import com.lowdragmc.lowdraglib.syncdata.field.ManagedFieldHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import cn.minerealms.ImmersiveAstra.core.celestial.TransitPlan;
import cn.minerealms.ImmersiveAstra.propulsion.OrbitalDriveParts;
import cn.minerealms.ImmersiveAstra.station.StationBerths;
import cn.minerealms.ImmersiveAstra.station.StationRisk;
import cn.minerealms.ImmersiveAstra.freight.FreightData;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** One horizontal thrust point. A service job is pinned to its target until the spent cell clears. */
public final class DriveBayMachine extends WorkableElectricMultiblockMachine {
    private static final ManagedFieldHolder FIELDS = new ManagedFieldHolder(DriveBayMachine.class,
            WorkableElectricMultiblockMachine.MANAGED_FIELD_HOLDER);
    private static final java.util.Set<DriveBayMachine> ACTIVE =
            java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private TickableSubscription operation;
    @Persisted @DescSynced private int installed, reserve, progress;
    @Persisted private UUID selected;
    @Persisted private int batchGrade;
    @DescSynced private int grade, charge, jets;
    @DescSynced private boolean modelFormed;
    @DescSynced private String target = "";
    @DescSynced private String state = "idle";
    DriveBayMachine(IMachineBlockEntity holder) { super(holder); }
    @Override public ManagedFieldHolder getFieldHolder(){return FIELDS;}
    @Override protected RecipeLogic createRecipeLogic(Object... args){
        return new RecipeLogic(this){ @Override public void findAndHandleRecipe() {} };
    }
    @Override public void onLoad(){
        super.onLoad();
        if (isRemote()) DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                () -> () -> cn.minerealms.ImmersiveAstra.client.rocket.ShipyardRenderer.track(this));
        if(getLevel() instanceof ServerLevel && operation==null){
            ACTIVE.add(this);
            operation=subscribeServerTick(this::operate);
        }
    }
    @Override public void onUnload(){
        if(operation!=null){ ACTIVE.remove(this); operation.unsubscribe(); operation=null; }
        super.onUnload();
    }
    @Override public void onStructureFormed(){super.onStructureFormed(); modelFormed=true;}
    @Override public void onStructureInvalid(){super.onStructureInvalid(); modelFormed=false;}
    private int visual=-1;
    private int lastModel=-1;
    void preview(int model){visual=Math.max(0,Math.min(5,model));}
    public boolean renderFormed(){return visual>=0 ? visual>0 : modelFormed || isFormed();}
    public int model(){return visual>=0 ? visual : grade;}
    private static List<DriveBayMachine> bays(ServerLevel level, UUID station){
        return ACTIVE.stream().filter(b->b.getLevel()==level && b.isFormed() && b.recipeLogic.isWorkingEnabled()
                && level.hasChunkAt(b.getPos()) && MetaMachine.getMachine(level,b.getPos())==b)
                .filter(b->{var site=ShipyardAccess.site(level,b.getPos()); return site!=null && station.equals(site.id());})
                .sorted(java.util.Comparator.comparing(DriveBayMachine::getPos)).toList();
    }
    public static int rcs(ServerLevel level,UUID station){
        if(bays(level,station).stream().anyMatch(b->b.installed>=3)) return 3;
        var positions=OrbitalVessels.nozzles(level,station);
        if(positions==null)return 0;
        int mode=2;
        for(var pos:positions){
            if(pos==null || !level.hasChunkAt(pos))return 0;
            var block=level.getBlockState(pos);
            if(block.is(OrbitalDriveParts.RCS_CHEMICAL.get()))mode=1;
            else if(!block.is(OrbitalDriveParts.RCS_ELECTRIC.get()))return 0;
        }
        return mode;
    }
    public static boolean useRcs(ServerLevel level,UUID station){
        int mode=rcs(level,station);
        if(mode==3)return true;
        if(mode==0)return false;
        for(var bay:bays(level,station)){
            if(mode==2){
                var power=bay.getEnergyContainer();
                if(power.getEnergyStored()>=8192 && power.removeEnergy(8192)==8192)return true;
            }else{
                var r=OrbitalShipyards.service(0);
                if(RecipeHelper.handleRecipe(bay,r,IO.IN,r.inputs,Map.of(),false,true).isSuccess()
                    && RecipeHelper.handleRecipeIO(bay,r,IO.IN,Map.of()).isSuccess())return true;
            }
        }
        return false;
    }
    /** Called only once the legacy propellant and docking checks pass. Never ticket sleeping stations. */
    public static int boost(ServerLevel level, UUID station, String from, String to){
        if(!StationRisk.aligned(level,station))return 0;
        DriveBayMachine best=null;
        for(var b:bays(level,station)){
            if(b.installed>0 && (best==null || b.installed>best.installed)
                    && b.reserve>=TransitPlan.charge(b.installed,from,to,level.getGameTime(),false))best=b;
        }
        if(best==null)return 0;
        best.reserve-=TransitPlan.charge(best.installed,from,to,level.getGameTime(),false);
        best.markDirty();
        return best.installed;
    }
    private static Component msg(String key,Object...args){return Component.translatable("ia.drive."+key,args);}
    private static boolean tell(ServerPlayer player,String key,Object...args){
        player.displayClientMessage(msg(key,args),true); return true;
    }
    private static ItemStack item(String path){
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("immersiveastra",path)));
    }
    public static Component name(int g){return g==0?msg("stock"):item(TransitPlan.ENGINES[g]).getHoverName();}
    static boolean interact(ServerPlayer player,BlockPos pos){
        var level=player.serverLevel();
        var hand=player.getMainHandItem();
        var id=BuiltInRegistries.ITEM.getKey(hand.getItem());
        int g=id.getNamespace().equals("immersiveastra")?TransitPlan.engine(id.getPath()):0;
        boolean cycle=player.isShiftKeyDown() && hand.isEmpty();
        if(g==0 && !cycle)return false;
        var block=level.getBlockState(pos);
        boolean jet=cycle && (block.is(OrbitalDriveParts.RCS_CHEMICAL.get()) || block.is(OrbitalDriveParts.RCS_ELECTRIC.get()));
        var machine=MetaMachine.getMachine(level,pos);
        if(!jet && !(machine instanceof DriveBayMachine))return false;
        var site=ShipyardAccess.site(level,pos);
        if(site==null || !site.ready() || !ShipyardAccess.engineer(site,player))return tell(player,"denied");
        if(jet){
            var d=pos.subtract(site.station().anchor());
            int x=d.getX(),z=d.getZ();
            if(Math.max(Math.abs(x),Math.abs(z))<2 || Math.abs(x)==Math.abs(z))return tell(player,"offset");
            int side=Math.abs(x)>Math.abs(z)?(x>0?0:1):(z>0?2:3);
            OrbitalVessels.nozzle(level,site.id(),side,pos);
            return tell(player,"bound",new String[]{"X+","X-","Z+","Z-"}[side],rcs(level,site.id()));
        }
        var b=(DriveBayMachine)machine;
        if(!b.isFormed() || b.progress>0)return tell(player,"busy");
        var fleet=OrbitalVessels.inService(level).stream().filter(v->v.station().equals(site.id())
                && v.owner().equals(site.owner()) && (v.hull()==Hull.SHUTTLE || v.hull()==Hull.FREIGHTER))
                .map(OrbitalVessels.Vessel::id).sorted().toList();
        if(cycle){
            int next=b.selected==null?0:fleet.indexOf(b.selected)+1;
            b.selected=next>=fleet.size()?null:fleet.get(next);
        }else{
            if(b.selected==null && g>3)return tell(player,"limit");
            if(b.selected!=null && !fleet.contains(b.selected))return tell(player,"denied");
            if(StationBerths.get(level.getServer()).blocksTransfer(site.id())
                    || FreightData.get(level.getServer()).stationBusy(level.getServer(),site.id()))return tell(player,"busy");
            if(!StationRisk.aligned(level,site.id()))return tell(player,"align");
            for(var other:ACTIVE)if(b.selected!=null && b.selected.equals(other.selected) && other.progress>0)
                return tell(player,"busy");
            int old=b.selected==null?b.installed:OrbitalVessels.drive(level,b.selected);
            if(g<=old)return tell(player,"higher");
            if(b.selected==null){b.installed=g;b.reserve=0;}else OrbitalVessels.fit(level,b.selected,g);
            hand.shrink(1);
            if(old>0)player.getInventory().placeItemBackInInventory(item(TransitPlan.ENGINES[old]));
        }
        b.refresh(level);
        b.markDirty();
        return tell(player,"panel",b.label(),name(b.grade),b.charge);
    }
    private Component label(){return target.isEmpty()?msg("station"):Component.literal(target);}
    private void refresh(ServerLevel level){
        var v=selected==null?null:OrbitalVessels.find(level,selected);
        grade=selected==null?installed:OrbitalVessels.drive(level,selected);
        charge=selected==null?reserve:OrbitalVessels.bank(level,selected);
        target=selected==null?"":(v==null?"?":v.hull().key())+" "+selected.toString().substring(0,8);
    }
    private void operate(){
        if(!(getLevel() instanceof ServerLevel level))return;
        int display=isFormed()?grade:0;
        if(lastModel!=display || display!=0 && Math.floorMod(level.getGameTime()+getPos().asLong(),40)==0){
            YardVisuals.publish(level,getPos(),display);
            lastModel=display;
        }
        if(!isFormed())return;
        if(progress==0 && level.getGameTime()%20!=0)return;
        var site=ShipyardAccess.site(level,getPos());
        if(site==null || !site.ready() || !recipeLogic.isWorkingEnabled()){state="offline";return;}
        if(level.getGameTime()%20==0)jets=rcs(level,site.id());
        refresh(level);
        if(selected!=null){
            var v=OrbitalVessels.find(level,selected);
            if(v==null || !v.station().equals(site.id()) || !v.owner().equals(site.owner())
                    || v.phase()!=OrbitalVessels.Phase.IN_SERVICE){state="offline";return;}
        }
        if(progress>0 && batchGrade!=grade){
            // A refit at another, previously loaded bay invalidates the old service batch.
            progress=0;batchGrade=0;markDirty();
        }
        if(grade==0 || charge>3000){state="idle";return;}
        if(selected!=null && progress==0){
            for(var other:ACTIVE)if(other!=this && selected.equals(other.selected) && other.progress>0){
                state="busy";return;
            }
        }
        int draw=TransitPlan.power(grade),ticks=TransitPlan.serviceTicks(grade);
        if(progress<=ticks){
            var power=getEnergyContainer();
            if(power.getEnergyStored()<draw || getMaxVoltage()<draw){state="energy";return;}
            if(progress==0){
                var r=OrbitalShipyards.service(grade);
                if(!RecipeHelper.handleRecipe(this,r,IO.IN,r.inputs,Map.of(),false,true).isSuccess()
                        || !RecipeHelper.handleRecipeIO(this,r,IO.IN,Map.of()).isSuccess()){state="inputs";return;}
                batchGrade=grade;
                progress=1;markDirty();
            }
            if(power.removeEnergy(draw)!=draw){state="energy";return;}
            progress++;state="running";markDirty();
            if(progress<=ticks)return;
        }
        var r=OrbitalShipyards.service(grade);
        if(!RecipeHelper.handleRecipe(this,r,IO.OUT,r.outputs,Map.of(),false,true).isSuccess()
                || !RecipeHelper.handleRecipeIO(this,r,IO.OUT,Map.of()).isSuccess()){state="output";return;}
        if(selected==null)reserve+=1000;else OrbitalVessels.supply(level,selected,grade);
        progress=0;batchGrade=0;refresh(level);markDirty();
    }
    @Override public void addDisplayText(List<Component> text){
        if(!modelFormed && !isFormed()){text.add(msg("structure"));return;}
        text.add(msg("panel",label(),name(grade),charge));
        text.add(msg("rcs",jets,name(installed),reserve));
        if(grade>0){
            text.add(msg("fuel",item(TransitPlan.cartridge(grade)).getHoverName(), TransitPlan.fluid(grade),
                    msg(grade==5?"helium":"hydrogen")));
            text.add(msg("power",TransitPlan.power(grade),Math.max(0,progress-1),TransitPlan.serviceTicks(grade)));
            text.add(msg("spent",item("spent_cartridge").getHoverName()));
        }
        text.add(msg(state));
        text.add(msg("help"));
    }
}
