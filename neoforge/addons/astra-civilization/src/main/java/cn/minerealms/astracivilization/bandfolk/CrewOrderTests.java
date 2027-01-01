package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import static cn.minerealms.astracivilization.bandfolk.BandData.*;
import net.minecraft.gametest.framework.*;
import net.neoforged.neoforge.gametest.*;
import net.neoforged.fml.ModList;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class CrewOrderTests {
    static Container box(ServerLevel level,Band band,String key,BlockPos at,ItemStack contents) {
        level.setBlockAndUpdate(at,Blocks.BARREL.defaultBlockState());
        var box = (Container)level.getBlockEntity(at);
        box.setItem(0,contents);
        CrewOrders.bind(band.workOrder,key,level,at,Direction.UP);
        return box;
    }

    static HandEntity hand(ServerLevel level,Band band,BlockPos at,Profession role) {
        var h = (HandEntity)EntityType.VILLAGER.create(level);
        var member = new Member("Order",role,TradeTheme.FIELD);
        BandData.get(level).addHand(band,h.getUUID(),member);
        h.moveTo(at,0,0);
        h.syncBand(band,member);
        level.addFreshEntity(h);
        return h;
    }


    @GameTest(template="hand_meadow",batch="factory_office",timeoutTicks=4800)
    public static void factoryOffice(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu")) { t.succeed(); return; }
        var trial=new OfficeChecks(t.getLevel());
        t.succeedWhen(()->{
            t.assertTrue(trial.finished(),trial.status());
            trial.close();
        });
    }

    @GameTest(template="hand_meadow",batch="factory_scale",timeoutTicks=4200)
    public static void factoryScale(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu")) { t.succeed(); return; }
        var trial=new FactoryScaleChecks(t.getLevel());
        t.succeedWhen(()->{
            t.assertTrue(trial.finished(),trial.status());
            trial.close();
        });
    }

    @GameTest(template="hand_meadow",batch="production_industry",timeoutTicks=3600)
    public static void industry(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu") || !ModList.get().isLoaded("immersiveastra")) { t.succeed(); return; }
        var drill=new IndustrialChecks(t.getLevel());
        t.succeedWhen(()->{
            t.assertTrue(drill.finished(),drill.status());
            drill.close();
        });
    }

    @GameTest(template="hand_meadow",batch="production_shortcut",timeoutTicks=1600)
    public static void shortcut(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu") || !ModList.get().isLoaded("immersiveastra")) { t.succeed(); return; }
        var drill=new CascadeChecks(t.getLevel(),true);
        t.succeedWhen(()->{
            t.assertTrue(drill.finished(),drill.status());
            drill.close();
        });
    }

    @GameTest(template="hand_meadow",batch="production_chain",timeoutTicks=2800)
    public static void chain(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu") || !ModList.get().isLoaded("immersiveastra")) { t.succeed(); return; }
        var drill=new CascadeChecks(t.getLevel());
        t.succeedWhen(()->{
            t.assertTrue(drill.finished(),drill.status());
            drill.close();
        });
    }

    @GameTest(template="hand_meadow",batch="station_blackout",timeoutTicks=2400)
    public static void combinedEmergency(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu") || !ModList.get().isLoaded("immersiveastra")) { t.succeed(); return; }
        var drill=new ResponseChecks(t.getLevel());
        t.succeedWhen(()->{
            t.assertTrue(drill.finished(),drill.status());
            drill.close();
        });
    }

    @GameTest(template="hand_meadow",batch="gt_demand",timeoutTicks=3200)
    public static void paidRepairAndLocalOxygen(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu") && ModList.get().isLoaded("immersiveastra"))
            FactoryChecks.factory(t,true,true,false,false,true);
        else t.succeed();
    }

    @GameTest(template="hand_meadow",batch="gt_team",timeoutTicks=2600)
    public static void teamFeedsWiremill(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) FactoryChecks.factory(t,false,false,false,true); else t.succeed();
    }

    @GameTest(template="hand_meadow",batch="gt_order",timeoutTicks=1900)
    public static void factory(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) FactoryChecks.factory(t,false,false); else t.succeed();
    }

    @GameTest(template="hand_meadow",batch="gt_backups",timeoutTicks=2300)
    public static void backupFactory(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) FactoryChecks.factory(t,false,false,true); else t.succeed();
    }

    @GameTest(template="hand_meadow",batch="gt_load",timeoutTicks=1900)
    public static void manifest(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu") && ModList.get().isLoaded("immersiveastra")) FactoryChecks.factory(t,true,false);
        else t.succeed();
    }

    @GameTest(template="hand_meadow",batch="combined_order",timeoutTicks=1900)
    public static void combined(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu") && ModList.get().isLoaded("immersiveastra")) FactoryChecks.factory(t,true,true);
        else t.succeed();
    }
    @GameTest(template="hand_meadow",batch="supply_detour",timeoutTicks=680)
    public static void skipSealedStoreAndRespectOtherReserves(GameTestHelper t) {
        var level=t.getLevel();
        var pad=t.absolutePos(BlockPos.ZERO).atY(224);
        var band=new Band(UUID.randomUUID());
        BandData.get(level).add(band);
        level.setDayTime(2000);
        var forced=new java.util.HashSet<net.minecraft.world.level.ChunkPos>();
        for (var tile:BlockPos.betweenClosed(pad.offset(-11,-1,-2),pad.offset(7,-1,3))) {
            var chunk=new net.minecraft.world.level.ChunkPos(tile);
            if (level.setChunkForced(chunk.x,chunk.z,true)) forced.add(chunk);
            level.setBlockAndUpdate(tile,Blocks.STONE.defaultBlockState());
            for(int y=1;y<5;y++) level.setBlockAndUpdate(tile.above(y),Blocks.AIR.defaultBlockState());
        }
        var kind=net.minecraft.world.item.Items.REDSTONE;
        var sample=new ItemStack(kind);
        var sink=box(level,band,"交付箱",pad.south(2),sample.copyWithCount(4));
        var first=box(level,band,"仓库",pad.east(4),sample.copyWithCount(12));
        var second=box(level,band,"仓库2",pad.west(7),sample.copyWithCount(13));
        for (var p:BlockPos.betweenClosed(pad.offset(2,0,-2),pad.offset(2,3,3)))
            level.setBlockAndUpdate(p,Blocks.IRON_BLOCK.defaultBlockState());
        var row=NeoCivilCompat.save(sample);
        row.putInt("Min",1);
        row.putString("Box","仓库2");
        var keep=new CompoundTag();
        keep.put("S1",row);
        band.workOrder.put("Keep",keep);
        var worker=hand(level,band,pad,Profession.WARDEN);
        CrewOrders.start(band,band.commander,worker,null,sample,16);
        var job=band.workOrder.getCompound("Job");
        var id=job.getUUID("Id");
        t.succeedWhen(()->{
            t.assertTrue(!job.getBoolean("Active") && sink.countItem(kind)==16 && second.countItem(kind)==1
                    && first.countItem(kind)==12 && id.equals(job.getUUID("Id")) && worker.jobs.freight.isEmpty()
                    && level.getBlockState(pad.east(2)).is(Blocks.IRON_BLOCK)
                    && worker.getPersistentData().getCompound("BandfolkSupplySTOCK").getCompound("仓库")
                            .getString("Reason").equals("BLOCKED"),
                    "No detour or wrong inventory "+CrewOrders.summary(band.workOrder)+" "+worker.position()
                            +" sink="+sink.countItem(kind)+" first="+first.countItem(kind)+" second="+second.countItem(kind)
                            +" memory="+worker.getPersistentData().getCompound("BandfolkSupplySTOCK")
                            +" path="+worker.getNavigation().getPath()+" grounded="+worker.onGround());
            for (var chunk : forced) level.setChunkForced(chunk.x,chunk.z,false);
        });
    }

    @GameTest(template="hand_meadow",batch="crew_sealed",timeoutTicks=560)
    public static void wallAndReload(GameTestHelper t) {
        var level=t.getLevel();
        var pad=t.absolutePos(net.minecraft.core.BlockPos.ZERO).atY(238);
        var data=BandData.get(level);
        var band=new BandData.Band(java.util.UUID.randomUUID());
        data.add(band);
        level.setDayTime(2000);
        var forced=new java.util.HashSet<net.minecraft.world.level.ChunkPos>();
        for (var p:net.minecraft.core.BlockPos.betweenClosed(pad.offset(-4,-1,-3),pad.offset(12,-1,3))) {
            var chunk=new net.minecraft.world.level.ChunkPos(p);
            if(level.setChunkForced(chunk.x,chunk.z,true)) forced.add(chunk);
            level.setBlockAndUpdate(p,net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
        }
        var far=pad.east(8);
        var sample=new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.REDSTONE);
        var sink=box(level,band,"交付箱",pad.west(),sample.copyWithCount(4));
        var source=box(level,band,"仓库",far,sample.copyWithCount(13));
        var wall=net.minecraft.core.BlockPos.betweenClosed(pad.offset(4,0,-3),pad.offset(4,3,3))
                .iterator();
        while(wall.hasNext())level.setBlockAndUpdate(wall.next(),net.minecraft.world.level.block.Blocks.IRON_BLOCK.defaultBlockState());
        var h=hand(level,band,pad,BandData.Profession.WARDEN);
        var id=h.getUUID();
        var limit=NeoCivilCompat.save(sample);
        limit.putString("Box","仓库");limit.putInt("Min",1);
        var keep=new net.minecraft.nbt.CompoundTag();
        keep.put("S1",limit);
        band.workOrder.put("Keep",keep);
        t.assertTrue(HandStorage.available(level,null,far)==null,"Unhired resident can take contract goods");
        CrewOrders.start(band,band.commander,h,null,sample,16);
        boolean[] flags={false,false};
        t.onEachTick(()->{
            var job=band.workOrder.getCompound("Job");
            if (!flags[0] && job.getCompound("A").getString("Message").contains("无安全通道")) {
                t.assertTrue(source.countItem(sample.getItem())==13 && sink.countItem(sample.getItem())==4,"Access through sealed wall");
                for(var p:net.minecraft.core.BlockPos.betweenClosed(pad.offset(4,0,-3),pad.offset(4,3,3)))
                    t.assertTrue(level.getBlockState(p).is(net.minecraft.world.level.block.Blocks.IRON_BLOCK),"Crew broke a wall");
                // Only the test player opens a detour, leaving the direct route sealed.
                var doorway=pad.offset(4,0,-2);
                level.setBlockAndUpdate(doorway,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(doorway.above(),net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                flags[0]=true;
            }
            if (!flags[1] && h.jobs.freight.countItem(sample.getItem())==12) {
                var tag=h.saveWithoutId(new net.minecraft.nbt.CompoundTag());
                var book=BandData.load(data.save(new net.minecraft.nbt.CompoundTag())).owned(band.commander);
                h.remove(net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK);
                var restored=(HandEntity)net.minecraft.world.entity.EntityType.VILLAGER.create(level);
                restored.load(tag);
                band.workOrder.put("Job",book.workOrder.getCompound("Job").copy());
                t.assertTrue(id.equals(restored.getUUID()) && level.addFreshEntity(restored),"Unable to restore hauler");
                flags[1]=true;
            }
        });
        t.succeedWhen(()->{
            t.assertTrue(flags[0] && flags[1] && !band.workOrder.getCompound("Job").getBoolean("Active")
                    && sink.countItem(sample.getItem())==16 && source.countItem(sample.getItem())==1
                    && level.getBlockState(pad.east(4)).is(net.minecraft.world.level.block.Blocks.IRON_BLOCK),
                    CrewOrders.summary(band.workOrder)+" reload="+flags[1]);
            data.removeHand(band,id);data.removeEmptyBand(band);
            if(level.getEntity(id)!=null)level.getEntity(id).discard();
            for(var chunk:forced)level.setChunkForced(chunk.x,chunk.z,false);
        });
    }

    @GameTest(template="hand_meadow",batch="gt_buffers",timeoutTicks=1800)
    public static void buffers(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) FactoryChecks.buffers(t); else t.succeed();
    }
    @GameTest(template="hand_meadow",batch="gt_simple",timeoutTicks=1800)
    public static void simpleMachines(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) FactoryChecks.simpleMachines(t); else t.succeed();
    }
    @GameTest(template="hand_meadow",batch="gt_public",timeoutTicks=120)
    public static void civic(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu")) FactoryChecks.civic(t); else t.succeed();
    }
}
