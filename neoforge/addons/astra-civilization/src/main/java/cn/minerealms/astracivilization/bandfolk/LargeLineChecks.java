package cn.minerealms.astracivilization.bandfolk;

import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.gregtechceu.gtceu.api.pipenet.IPipeNode;
import com.mojang.authlib.GameProfile;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.minecraft.core.registries.BuiltInRegistries;

/** Loaded only when GT is present. Real material debit, external power and machine inventories. */
final class LargeLineChecks {
    static void build(GameTestHelper t, int index) {
        var level = t.getLevel();
        var name = LinePlan.PRESETS.get(LinePlan.FIRST_LARGE_PLAN + index);
        var base = t.absolutePos(new BlockPos(2,0,2)).atY(155+index*12);
        var plan = LinePlan.preset(name,"mv").transform(base,Rotation.NONE);
        for (String tier : List.of("lv","mv","hv")) {
            var geometry=LinePlan.preset(name,tier);
            t.assertTrue(geometry.cells().size()==plan.cells().size(),"Tier layout mismatch "+tier);
            var turned=geometry;
            for (int i=0; i<4; i++) turned=turned.transform(BlockPos.ZERO,Rotation.CLOCKWISE_90);
            t.assertTrue(geometry.equals(turned),"Layout changed after rotation "+tier);
        }
        int size=plan.cells().size();
        t.assertTrue(size==new int[]{44,60,84,78}[index],"Unexpected plan size "+size);
        var forced = new HashSet<ChunkPos>();
        for (var at : BlockPos.betweenClosed(base.offset(-7,-1,-20),base.offset(9,-1,3))) {
            var c = new ChunkPos(at);
            if (level.setChunkForced(c.x,c.z,true)) forced.add(c);
            level.setBlockAndUpdate(at,Blocks.STONE.defaultBlockState());
        }
        var data=BandData.get(level);
        var band=new BandData.Band(UUID.randomUUID());
        data.add(band);
        var issuer=new FakePlayer(level,new GameProfile(band.commander,"SiteChief"+index));
        issuer.moveTo(base.south(2),180,0);
        level.addNewPlayer(issuer);
        var worker=CrewOrderTests.hand(level,band,base.offset(-3,0,-7),BandData.Profession.HAULER);
        var depot=CrewOrderTests.box(level,band,LineOrders.BOX,base.offset(-4,0,-8),ItemStack.EMPTY);
        var bill=LineOrders.bill(plan);
        int slot=0;
        for (var entry:bill.entrySet()) depot.setItem(slot++,new ItemStack(entry.getKey(),entry.getValue()));
        var held=depot.removeItem(0,1);
        var source=base.offset(-2,0,-6);
        level.setBlockAndUpdate(source,BuiltInRegistries.BLOCK.get(ResourceLocation.parse("gtceu:creative_energy")).defaultBlockState());
        var energy=level.getBlockEntity(source);
        var cfg=energy.saveWithFullMetadata(level.registryAccess());
        cfg.putLong("voltage",128L);
        cfg.putInt("amps",16);
        cfg.putInt("setTier",2);
        cfg.putBoolean("active",true);
        cfg.putBoolean("source",true);
        energy.loadWithComponents(cfg,level.registryAccess());
        var cutter=BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:steel_wire_cutter"));
        depot.setItem(26,new ItemStack(cutter));
        t.assertTrue(LineWork.obstacles(level,band,issuer,plan).isEmpty(),"Site unexpectedly blocked "+LineWork.obstacles(level,band,issuer,plan));
        LineOrders.start(band,issuer.getUUID(),worker,plan);
        var job=band.workOrder.getCompound("Job");
        boolean[] seen=new boolean[4];
        int[] loads={0}, last={0};
        t.onEachTick(()->{
            int placed=job.getInt("Placed");
            if (!seen[0] && job.getCompound("A").getString("Message").contains("等待补料")) {
                t.assertTrue(placed==0 && worker.jobs.freight.isEmpty(),"Debited short kit");
                depot.setItem(25,held);
                seen[0]=true;
            }
            int cargo=0;
            for (int i=0;i<LineWork.MATERIAL_SLOTS;i++) cargo+=worker.jobs.freight.getItem(i).getCount();
            if (cargo>last[0]) loads[0]++;
            last[0]=cargo;
            if (!seen[1] && !worker.jobs.freight.getItem(1).isEmpty()) {
                var saved=new CompoundTag();
                worker.jobs.save(saved);
                worker.jobs.load(saved);
                t.assertTrue(!worker.jobs.freight.getItem(1).isEmpty(),"Lost second freight stack");
                t.assertTrue(job.equals(BandData.load(data.save(NeoCivilCompat.REGISTRIES)).owned(band.commander)
                        .workOrder.getCompound("Job")),"Order changed during save/load");
                seen[1]=true;
            }
            if (!job.getBoolean("Active") && job.getBoolean("PowerDone") && !seen[2]) {
                t.assertTrue(seen[0] && seen[1] && placed==size && worker.jobs.freight.isEmpty(),"Bad delivery "+name);
                t.assertTrue(loads[0] <= 4,"Excess supply trips "+loads[0]);
                t.assertTrue(depot.countItem(cutter)==1,"Missing returned cutter");
                for (var b:bill.keySet()) t.assertTrue(depot.countItem(b.asItem())==0,"Undebited "+b);
                for (var cell:plan.cells()) {
                    t.assertTrue(LineGT.matches(level,cell),"Incorrect placement "+cell.pos());
                    for (var side:Direction.values()) if (cell.links(side))
                        t.assertTrue(((IPipeNode<?,?>)level.getBlockEntity(cell.pos())).isConnected(side),"Open circuit "+cell.pos());
                    if (MetaMachine.getMachine(level,cell.pos()) instanceof SimpleTieredMachine machine)
                        t.assertTrue(machine.isAutoOutputItems() && machine.getOutputFacingItems()==Direction.EAST,"Bad output face");
                }
                var copy=LineGT.capture(level,band.commander,"工厂副本",
                    base.offset(-1,0,-17),base.offset(5,0,0));
            t.assertTrue(copy.cells().size()==size,"Incomplete factory copy");
            seen[2]=true;
            }
            if (!seen[2] || seen[3]) return;
            for (var cell:plan.cells())
                if (MetaMachine.getMachine(level,cell.pos()) instanceof SimpleTieredMachine machine
                        && machine.energyContainer.getEnergyStored()==0) return;
            if (index==1) {
                var dust=BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:copper_dust"));
                for (int z:new int[]{0,-10})
                    ((Container)level.getBlockEntity(base.offset(0,0,z))).setItem(0,new ItemStack(dust));
            }
            seen[3]=true;
        });
        t.succeedWhen(()->{
            t.assertTrue(seen[3],name+" "+CrewOrders.summary(band.workOrder)+" "+worker.position()
                    +" flags="+Arrays.toString(seen)+" "+job.getString("LinkIssue"));
            if (index==1) for (int z:new int[]{0,-10}) {
                var output=(Container)level.getBlockEntity(base.offset(3,0,z));
                t.assertTrue(output.countItem(BuiltInRegistries.ITEM.get(ResourceLocation.parse("gtceu:copper_single_wire")))==2,
                        "No copper wire in lane "+z+": "+output.getItem(0));
            }
            com.mojang.logging.LogUtils.getLogger().info("BAND_FACTORY_OK layout={} cells={} trips={} dualWire={}",index,size,loads[0],index==1);
            data.removeHand(band,worker.getUUID()); data.removeEmptyBand(band);
            worker.discard();
            level.removePlayerImmediately(issuer,Entity.RemovalReason.DISCARDED);
            for (var c:forced) level.setChunkForced(c.x,c.z,false);
        });
    }
}
