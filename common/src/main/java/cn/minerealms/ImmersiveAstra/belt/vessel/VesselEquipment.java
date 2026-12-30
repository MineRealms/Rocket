package cn.minerealms.ImmersiveAstra.belt.vessel;

import cn.minerealms.ImmersiveAstra.docking.gt.DockMachines;
import net.minecraft.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.*;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import static cn.minerealms.ImmersiveAstra.belt.vessel.VesselLedger.Ship;

/** Per-vessel structural and propulsion cache. Recompute only on geometry or payload changes. */
final class VesselEquipment {
    boolean ready,sealed,transferring,light,working;
    int engines,cargo,nozzles,frame;
    private int auxiliaries;
    final Set<BlockPos> drives = new HashSet<>();
    long revision=-1;
    final List<BlockPos> modules=new ArrayList<>(), drills=new ArrayList<>();
    final Map<BlockPos,VesselLasers.Sample> laserSamples=new LinkedHashMap<>();
    private final List<BlockPos> helms=new ArrayList<>(),fixtures=new ArrayList<>(),containers=new ArrayList<>();
    private final double[] axes=new double[12];
    private final Map<BlockPos,Double> loads=new HashMap<>();
    static String id(BlockState state){
        if(state==null)return "";
        var key=BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return key.getNamespace().equals("immersiveastra")?key.getPath():"";
    }
    static int tier(String key){
        if(key.isEmpty())return 0;
        int i=key.charAt(key.length()-1)-'0';return i>0&&i<=5?i:0;
    }
    boolean helmNear(Ship s,ServerPlayer p){
        for(var pos:helms)if(p.distanceToSqr(Vec3.atCenterOf(s.plot.offset(pos)))<=36)return true;
        return false;
    }
    int grade(Ship s){
        if(!ready||!sealed||!s.connected||helms.isEmpty()||s.body.mass>budget(s))return 0;
        for(double f:axes)if(f<.12)return 0;
        return Math.min(frame,s.tier);
    }
    int budget(Ship s){return Math.min(s.limit()*2,480+140*frame+450*engines);}
    long draw(Ship s){return (long)((5+s.body.mass*.06)*(1+s.thrust.length()*3+s.torque.length()*2));}
    double response(Vec3 wish,int offset){
        if(wish.lengthSqr()<1e-9)return 0;
        var n=wish.normalize();
        return Math.min(4,Math.abs(n.x)*axes[offset+(n.x<0?1:0)]+Math.abs(n.y)*axes[offset+2+(n.y<0?1:0)]+Math.abs(n.z)*axes[offset+4+(n.z<0?1:0)]);
    }
    boolean allowBuild(Ship s,Map<BlockPos,BlockState> cells,BlockPos pos){
        if(s.energy<=0||pos.getZ()<=-3&&Math.abs(pos.getX())<=1&&Math.abs(pos.getY())<=1)return false;
        if(pos.getZ()<=-2&&Math.abs(pos.getX())>=5&&Math.abs(pos.getY())<=2)return false;
        if(id(cells.get(pos)).startsWith("vessel_core_")||id(cells.get(pos)).startsWith("vessel_dock_"))return false;
        if(s.body.mass>budget(s)+40&&!id(cells.get(pos)).startsWith("vessel_"))return false;
        return true;
    }
    private static boolean formed(Map<BlockPos,BlockState> cells,BlockPos p,int tier){
        var motor=cells.get(p);
        if(!motor.hasProperty(BlockStateProperties.FACING)||motor.getValue(BlockStateProperties.FACING)!=Direction.NORTH)return false;
        for(int x=-1;x<=1;x++)for(int y=-1;y<=1;y++)for(int z=0;z<3;z++){
            if(x==0&&y==0&&z==0)continue;
            var name=id(cells.get(p.offset(x,y,z)));
            if(!(name.startsWith("vessel_shell_mk")||name.startsWith("vessel_frame_mk"))||tier(name)<tier)return false;
        }
        for(int i=1;i<=3;i++)if(cells.containsKey(p.north(i)))return false;
        return true;
    }
    private static boolean enclosed(Ship s){
        // Sweep the central cabin. A sealed docking collar caps the throat, even when undocked.
        var open=new ArrayDeque<BlockPos>();var seen=new HashSet<BlockPos>();
        for(int y=0;y<=1;y++)if(!s.cells.containsKey(new BlockPos(0,y,-2)))open.add(new BlockPos(0,y,-2));
        if(open.isEmpty())return false;
        var directions=Direction.values();
        while(!open.isEmpty()){
            var p=open.removeFirst();
            if(!seen.add(p))continue;
            if(!s.contains(s.plot.offset(p)))return false;
            for(var d:directions){
                var next=p.relative(d);
                if(next.getZ()==-6&&Math.abs(next.getX())<=1&&Math.abs(next.getY())<=1)continue;
                if(seen.contains(next))continue;
                var state=s.cells.get(next);
                if(state==null||state.canBeReplaced()||state.hasProperty(BlockStateProperties.OPEN)&&state.getValue(BlockStateProperties.OPEN))open.add(next);
            }
        }
        return true;
    }
    void refresh(ServerLevel l,Ship s,int tick){
        boolean changed=revision!=s.revision;
        if(changed){
            revision=s.revision;
            DockMachines.invalidateGrid(l,s.plot);
            frame=s.tier;cargo=0;auxiliaries=0;drives.clear();helms.clear();modules.clear();drills.clear();fixtures.clear();containers.clear();
            for(var entry:s.cells.entrySet()){
                var p=entry.getKey();var st=entry.getValue();var key=id(st);
                if(VesselWork.isModule(st))modules.add(p);
                if(st.is(net.minecraft.world.level.block.Blocks.BARREL)){
                    var back=st.getValue(net.minecraft.world.level.block.BarrelBlock.FACING).getOpposite();
                    if(id(s.cells.get(p.relative(back))).startsWith("vessel_cargo_module_mk"))drills.add(p);
                }
                if(key.equals("vessel_helm"))helms.add(p);
                if(key.startsWith("vessel_engine_mk")&&formed(s.cells,p,tier(key)))auxiliaries+=tier(key);
                if(key.startsWith("vessel_main_drive_mk"))drives.add(p);
                if(key.startsWith("vessel_cargo_module_mk"))cargo+=1<<(tier(key)-1);
                if(key.startsWith("vessel_frame_mk")){
                    frame=Math.min(frame,tier(key));
                    if(st.hasProperty(BlockStateProperties.LIT)&&Math.floorMod(p.getX()*3+p.getY()*5+p.getZ(),11)==0)fixtures.add(p);
                }
                if(st.hasBlockEntity())containers.add(p);
            }
            cargo=Math.min(cargo,1<<(s.tier-1));
            modules.sort(null);drills.sort(null);
            laserSamples.keySet().removeIf(p -> !s.cells.containsKey(p) || !VesselWork.isModule(s.cells.get(p)));
            sealed=enclosed(s);
        }
        engines=auxiliaries;
        for (var local : drives) {
            var pos = s.plot.offset(local);
            if (l.hasChunkAt(pos) && com.gregtechceu.gtceu.api.machine.MetaMachine.getMachine(l,pos)
                    instanceof cn.minerealms.ImmersiveAstra.environment.industry.TreatmentMachine unit
                    && unit.thrust()>0 && VesselWork.supplyPlant(l,pos,unit.getFrontFacing(),unit.getOwnerUUID(),unit.thrust()/2,false))
                engines+=unit.thrust();
        }
        if(changed||tick%20==0){
            ready=DockMachines.shipReady(l,s.plot,s.tier);
            Map<BlockPos,Double> mass=new HashMap<>();
            List<BlockPos> active=new ArrayList<>();
            for(var p:containers){
                var be=l.getBlockEntity(s.plot.offset(p));
                if(be instanceof Container c){
                    int amount=0;
                    for(int i=0;i<c.getContainerSize();i++)amount+=c.getItem(i).getCount();
                    if(amount>0)mass.put(p,amount/64d);
                }
                if(be instanceof com.gregtechceu.gtceu.api.machine.IMachineBlockEntity machine&&
                        machine.getMetaMachine() instanceof com.gregtechceu.gtceu.api.capability.IWorkable w&&w.isActive())active.add(p);
            }
            working=!active.isEmpty();
            s.view.working(active);
            if(changed||!loads.equals(mass)){
                s.body.equipment=this;loads.clear();loads.putAll(mass);s.body.rebuild(s.view.geometry,loads);allocate(s);
            }
            boolean power=s.energy>0&&sealed;
            if(changed||power!=light){
                light=power;
                for(var p:fixtures){
                    var at=s.plot.offset(p);var st=l.getBlockState(at);
                    if(st.hasProperty(BlockStateProperties.LIT)&&st.getValue(BlockStateProperties.LIT)!=light)
                        l.setBlock(at,st.setValue(BlockStateProperties.LIT,light),Block.UPDATE_CLIENTS);
                }
            }
        }
        if(ready&&s.connected&&!s.weather.distress()&&tick%5==0)DockMachines.feedGrid(l,s.plot,s.tier,containers);
    }
    private void allocate(Ship s){
        List<double[]> jets=new ArrayList<>();
        for(var entry:s.cells.entrySet()){
            String name=id(entry.getValue());
            double power=switch(name){case "vessel_rcs"->1;case "vessel_electric_rcs"->1.7;case "vessel_plasma_rcs"->3;default->0;};
            if(power==0||!entry.getValue().hasProperty(BlockStateProperties.FACING))continue;
            var d=entry.getValue().getValue(BlockStateProperties.FACING);
            var p=entry.getKey();
            if(s.cells.containsKey(p.relative(d))||s.cells.containsKey(p.relative(d,2)))continue;
            var force=Vec3.atLowerCornerOf(d.getNormal()).scale(-power);
            var moment=Vec3.atLowerCornerOf(p).subtract(s.body.center).cross(force);
            jets.add(new double[]{force.x,force.y,force.z,moment.x*.25,moment.y*.25,moment.z*.25});
        }
        nozzles=jets.size();Arrays.fill(axes,0);
        if(nozzles<6||nozzles>256)return;
        for(int i=0;i<12;i++){
            double lo=0,hi=4;
            for(int step=0;step<6;step++){
                double target=(lo+hi)/2;
                if(canProduce(jets,i,target))lo=target;else hi=target;
            }
            axes[i]=lo;
        }
    }
    // Bounded non-negative least squares. A full rank matrix can still lack a braking direction.
    private static boolean canProduce(List<double[]> jets,int axis,double value){
        double[] residual=new double[6],u=new double[jets.size()];
        residual[axis/2]=axis%2==1?-value:value;
        for(int round=0;round<48;round++){
            double improvement=0;
            for(int j=0;j<u.length;j++){
                var v=jets.get(j);double dot=0,norm=0;
                for(int i=0;i<6;i++){dot+=residual[i]*v[i];norm+=v[i]*v[i];}
                double next=Math.min(1,Math.max(0,u[j]+dot/norm)),du=next-u[j];u[j]=next;
                improvement+=Math.abs(du);
                for(int i=0;i<6;i++)residual[i]-=du*v[i];
            }
            double error=0;
            for(double r:residual)error+=r*r;
            if(error<value*value*.0004)return true;
            if(improvement<1e-6)return false;
        }
        return false;
    }
}
