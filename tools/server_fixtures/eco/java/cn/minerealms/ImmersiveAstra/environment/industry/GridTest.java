package cn.minerealms.ImmersiveAstra.environment.industry;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;

public final class GridTest {
    static void expect(boolean b,String msg){if(!b)throw new AssertionError(msg);}
    static void reserve(ServerLevel w,ServerPlayer p,BlockPos at){
        expect(EcoGrid.surface(w,at,"dust")==0,"dimension isolation");
        var spot=w.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,at);
        p.setPos(net.minecraft.world.phys.Vec3.atBottomCenterOf(spot));
        p.getInventory().items.set(0,new net.minecraft.world.item.ItemStack(ServiceBlocks.KIT.get(),1));
        var result=Biosphere.action(p,"bio_reserve");
        var plot=BiosphereData.of(w).at(spot);
        expect(plot!=null && plot.nativeReserve && p.getInventory().items.get(0).isEmpty(),"reserve kit "+result);
        for(int i=0;i<600;i++)Biosphere.observe(w,plot,1,false);
        expect(Biosphere.wildlife(w,spot) && Industry.metric(w,spot,"env_grid_stage")==3,"native reserve");
        expect(Biosphere.climate(w,spot)==null && !Biosphere.liquid(w,spot),"preserve native atmosphere");
        EcoGrid.emitSurface(w,spot,p.getUUID(),"water",41);
        Biosphere.observe(w,plot,1,false);
        expect(EcoGrid.of(w).relations(EcoGrid.top(spot),p.getUUID(),100)==59,"degraded reserve");
        expect(!Biosphere.wildlife(w,spot) && plot.seconds==0,"contamination revokes reserve");
        expect(EcoGrid.remove(w,spot,"water",41,false)==41,"reserve water cleanup");
        for(int i=0;i<600;i++)Biosphere.observe(w,plot,1,false);
        expect(Biosphere.wildlife(w,spot),"reserve restored");
        expect(EcoGrid.of(w).relations(EcoGrid.top(spot),p.getUUID(),100)==100,"rehabilitated site");
    }

    /** Replays simultaneous sources, not simulated players or a whole-server TPS benchmark. */
    static void sampleCost(ServerLevel w,ServerPlayer player,BlockPos at) {
        for (int sources : new int[]{1,4,16}) {
            var tag=new CompoundTag();
            var cells=new net.minecraft.nbt.ListTag();
            for(int n=0;n<sources;n++){
                var row=new CompoundTag();
                var column=at.offset((n%4)*16,0,(n/4)*16);
                w.getChunkAt(column);
                row.putLong("Section",EcoGrid.top(column));
                row.putUUID("Owner",UUID.randomUUID());
                for(String kind : EcoGrid.CHANNELS)row.putDouble(kind,48);
                cells.add(row);
            }
            tag.put("EcoCells",cells);
            long[] costs=new long[128];
            for(int k=-32;k<costs.length;k++){
                EcoGrid isolated=new EcoGrid();
                isolated.load(tag);
                long start=System.nanoTime();
                expect(isolated.advance(w,32)==sources,"scheduler workload");
                if(k>=0)costs[k]=System.nanoTime()-start;
            }
            java.util.Arrays.sort(costs);
            System.out.println("IA_ECO_TIMING sources="+sources+" samples=128 ns p50="+costs[64]+" p95="+costs[121]+" p99="+costs[126]);
        }
    }

    public static void run(ServerLevel w,ServerPlayer p,BlockPos at){
        var id=p.getUUID();
        var under=at.below(12);
        try {
            w.setBlockAndUpdate(at,Blocks.STONE.defaultBlockState());
            EcoGrid.emit(w,at,id,"dust",164);
            EcoGrid.emit(w,under,id,"dust",27);
            expect(EcoGrid.value(w,under,"dust")==27,"section");
            expect(EcoGrid.value(w,at,"dust")==100,"display cap");
            expect(EcoGrid.remove(w,at,"dust",300,true)==164,"simulation");
            expect(EcoGrid.remove(w,at,"dust",4,false)==4,"debit");
            expect(EcoGrid.remove(w,at,"dust",300,true)==160,"uncapped stock");
            expect(EcoGrid.authorized(w,at,id),"owner");
            var live=EcoGrid.of(w);
            expect(live.relations(EcoGrid.top(at),id,88)==0,"exposed witness");
            expect(live.relations(EcoGrid.top(at),UUID.randomUUID(),88)==88,"no transferred liability");
            expect(live.relations(EcoGrid.key(w,under),id,88)==73,"underground isolation");
            var second=UUID.randomUUID();
            EcoGrid.emit(w,at,second,"acid",50);
            expect(!EcoGrid.authorized(w,at,id),"shared stock");
            expect(live.relations(EcoGrid.top(at),id,88)==88,"mixed plume no automatic sanction");
            // The NeoForge fixture may spawn above an ocean. Build a dry edge explicitly.
            for(int i=0;i<16;i++){
                int x=at.getX() & ~15,z=at.getZ() & ~15;
                for(var rim:new BlockPos[]{new BlockPos(x+i,180,z),new BlockPos(x+i,180,z+15),
                        new BlockPos(x,180,z+i),new BlockPos(x+15,180,z+i)})
                    w.setBlockAndUpdate(rim,Blocks.STONE.defaultBlockState());
            }
            var group=EcoGrid.of(w);
            var status=new CompoundTag();
            group.agreement(EcoGrid.top(at),id,status);
            var revision=status.getUUID("agreement");
            expect(!group.consent(w,at,UUID.randomUUID(),revision,true),"stranger");
            expect(group.consent(w,at,id,revision,true) && !EcoGrid.authorized(w,at,id),"minority");
            expect(group.consent(w,at,second,revision,true) && EcoGrid.authorized(w,at,id)
                    && EcoGrid.authorized(w,at,second),"unanimous");
            expect(live.relations(EcoGrid.top(at),id,88)==88,"consent does not transfer liability");
            var checkpoint=new CompoundTag();
            group.save(checkpoint);
            var roundTrip=new EcoGrid();
            roundTrip.load(checkpoint);
            var votes=new CompoundTag();
            roundTrip.agreement(EcoGrid.top(at),second,votes);
            expect(votes.getBoolean("signed") && votes.getInt("signatures")==2
                    && !roundTrip.consent(w,at,id,revision,false),"persist votes but invalidate old requests");
            expect(group.consent(w,at,second,revision,false) && !EcoGrid.authorized(w,at,id),"withdraw");
            EcoGrid.emit(w,at,UUID.randomUUID(),"heat",1);
            expect(!group.consent(w,at,second,revision,true),"new contributor resets approval");
            var border=new BlockPos((at.getX() & ~15)+15,at.getY(),(at.getZ() & ~15)+6);
            w.setBlockAndUpdate(border,Blocks.WATER.defaultBlockState());
            w.setBlockAndUpdate(border.east(),Blocks.WATER.defaultBlockState());
            EcoGrid.emit(w,at,id,"water",200);
            var save=new CompoundTag();
            EcoGrid.of(w).save(save);
            var restored=new EcoGrid();
            restored.load(save);
            expect(restored.advance(w,1)==1,"budget");
            restored.advance(w,32);
            var result=new CompoundTag();
            restored.save(result);
            w.setBlockAndUpdate(border,Blocks.AIR.defaultBlockState());
            w.setBlockAndUpdate(border.east(),Blocks.AIR.defaultBlockState());
            for(int i=0;i<16;i++){
                int x=at.getX() & ~15,z=at.getZ() & ~15;
                for(var rim:new BlockPos[]{new BlockPos(x+i,180,z),new BlockPos(x+i,180,z+15),
                        new BlockPos(x,180,z+i),new BlockPos(x+15,180,z+i)})
                    w.setBlockAndUpdate(rim,Blocks.AIR.defaultBlockState());
            }
            expect(restored.read(EcoGrid.top(at.east(16)),3)==4,"connected water");
            expect(restored.read(EcoGrid.top(at.west(16)),3)==0,"no flow through a dry bank");
            System.out.println("IA_GRID rain="+w.isRaining()+" before="+save+" after="+result);
            var rows=result.getList("EcoCells",10);
            double dust=0, surface=0;
            for(int j=0;j<rows.size();j++) {
                var row=rows.getCompound(j);
                if(row.getLong("Section")==EcoGrid.top(at))surface=row.getDouble("dust");
                dust+=row.getDouble("dust")+row.getDouble("soil")+row.getDouble("acid")+row.getDouble("water");
            }
            expect(restored.read(EcoGrid.top(at),0)==100 && Math.abs(surface-144*(w.isRaining()?.87:.98))<.001,"wind and deposition");
            expect(Math.abs(dust-437)<.1,"mass including dissolved load");
            expect(restored.read(EcoGrid.top(at),4)>=2,"soil");
            expect(restored.read(EcoGrid.top(at.east(16)),0)>0,"loaded neighbor");
            expect(restored.read(EcoGrid.key(w,under),0)==25,"underground retained");
            var corrupted=save.getList("EcoCells",10);
            for(int i=0;i<corrupted.size();i++)corrupted.getCompound(i).putDouble("dust",Double.NaN);
            var sanitized=new EcoGrid();
            sanitized.load(save);
            expect(sanitized.read(EcoGrid.top(at),0)==0,"corrupted stock");
        }finally{w.setBlockAndUpdate(at,Blocks.AIR.defaultBlockState());}
    }
}
