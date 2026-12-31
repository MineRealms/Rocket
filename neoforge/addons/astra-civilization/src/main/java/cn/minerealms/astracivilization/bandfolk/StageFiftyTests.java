package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.ListTag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.fml.ModList;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class StageFiftyTests {
    @GameTest(template="hand_meadow",batch="officeclock")
    public static void wakeQueue(GameTestHelper t) {
        t.assertTrue(StationWatch.airFor(32,false)>60 && StationWatch.airFor(4,true)<40,"Round trip oxygen ignored");
        var clock=new OfficeClock();
        var completed=new HashSet<UUID>();
        for (int tick=0;tick<40;tick++) {
            int n=0;
            for (int i=1;i<=100;i++) {
                var id=new UUID(i,i);
                if (clock.accept(id,tick,tick*50000000L+i*100)) {
                    t.assertTrue(completed.add(id),"Duplicate dispatch within cycle");
                    n++;
                }
            }
            t.assertTrue(n<=4,"Unbounded office work "+n);
        }
        t.assertTrue(completed.size()==100,"Starved teams "+completed.size());
        var slow=new OfficeClock();
        var overloaded=new HashSet<UUID>();
        for (int tick=0;tick<160;tick++) for (int i=1;i<=120;i++) {
            var id=new UUID(i,i);
            if (slow.accept(id,tick,tick*500000000L+i*3000000L)) overloaded.add(id);
        }
        t.assertTrue(overloaded.size()==120,"Slow solver starved older teams "+overloaded.size());
        var estimate=new CompoundTag();
        estimate.putLong("Seen",1);
        estimate.putDouble("Rate",.001);
        estimate.putInt("Stock",32);
        estimate.putInt("Trigger",20);
        for (int i=0;i<5000;i++) {
            var copy=estimate.copy();
            ColonyGrowth.project(copy,240000);
            t.assertTrue(copy.getInt("Backlog")==20 && copy.getInt("Stock")==32,"Created offline items");
        }
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="dualwatch")
    public static void dualWatch(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu") && ModList.get().isLoaded("immersiveastra")) {
            var run=new ResponseChecks(t.getLevel());
            try { run.twoStations(t); } finally { run.close(); }
        }
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="moon_speech")
    public static void lunarDialogue(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu") || !ModList.get().isLoaded("immersiveastra")) { t.succeed();return; }
        var earth=t.getLevel();
        var moon=java.util.stream.StreamSupport.stream(earth.getServer().getAllLevels().spliterator(),false)
                .filter(CrewSpace::moon).findFirst().orElseThrow();
        var id=UUID.randomUUID();
        var team=new BandData.Band(id);
        BandData.get(earth).add(team);
        var wire=new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM
                .get(net.minecraft.resources.ResourceLocation.parse("gtceu:copper_single_wire")));
        var pos=t.absolutePos(new BlockPos(2,0,2)).atY(212);
        var crew=new com.mojang.authlib.GameProfile(id,"LunarPlanner");
        var player=new net.neoforged.neoforge.common.util.FakePlayer(earth,crew);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,wire);
        var chunk=new net.minecraft.world.level.ChunkPos(pos);
        boolean forced=moon.setChunkForced(chunk.x,chunk.z,true);
        try {
            for (var level:List.of(earth,moon)) {
                var bus=net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse(
                        level==moon?"immersiveastra:freight_receiving_bus":"immersiveastra:freight_dispatch_bus"));
                var p=new net.neoforged.neoforge.common.util.FakePlayer(level,crew);
                p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,wire.copy());
                for (int i=0;i<2;i++) {
                    var point=pos.east(i);
                    var block=i==0?net.minecraft.world.level.block.Blocks.BARREL:bus;
                    level.setBlockAndUpdate(point,block.defaultBlockState());
                    p.moveTo(point.above(),0,90);
                    block.setPlacedBy(level,point,level.getBlockState(point),p,new net.minecraft.world.item.ItemStack(block));
                    var result=PlanetSupply.register(p,team,("基地 "+(i==0?"仓库":level==moon?"需求 1 4":"供给 1")).split(" "),
                            new net.minecraft.world.phys.BlockHitResult(point.getCenter(),net.minecraft.core.Direction.UP,point,false));
                    t.assertTrue(result.startsWith("基地已登记") || result.startsWith("工厂运行"),result);
                }
            }
            var rows=team.workOrder.getCompound("Office").getList("Rules",10);
            var source=rows.getCompound(0);
            var demand=rows.getCompound(1);
            String msg="月球保持 64 根铜线，地球留 16 根，缺电先保供氧";
            CrewSpeech.request(player,team,"说 "+msg);
            t.assertTrue(demand.getInt("Target")==4,"Preview caused dispatch");
            CrewSpeech.request(player,team,"确认派工");
            t.assertTrue(demand.getInt("Target")==64 && source.getInt("Keep")==16 && team.workOrder.getBoolean("AirFirst"),"Approval failed");
            CrewSpeech.request(player,team,"说 月球改成48根");
            CrewSpeech.request(player,team,"确认派工");
            t.assertTrue(demand.getInt("Target")==48,"Amend failed");
            CrewSpeech.request(player,team,"说 "+msg);
            source.getCompound("Depot").putUUID("Issuer",UUID.randomUUID());
            CrewSpeech.request(player,team,"确认派工");
            t.assertTrue(demand.getInt("Target")==48,"Lost permission ignored");
            com.mojang.logging.LogUtils.getLogger().info("LUNAR_DIALOGUE_OK target=64 keep=16 amended=48 revoked=true");
        } finally {
            for (var level:List.of(earth,moon)) {
                level.setBlockAndUpdate(pos.east(),net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(pos,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            }
            if (forced) moon.setChunkForced(chunk.x,chunk.z,false);
            BandData.get(earth).removeEmptyBand(team);
        }
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="bandcharter")
    public static void signedCost(GameTestHelper t) {
        UUID id=UUID.randomUUID();
        var band=new BandData.Band(id);
        var office=new CompoundTag();
        var rules=new ListTag();
        var src=new CompoundTag();
        var dst=new CompoundTag();
        for (var r:List.of(src,dst)) {
            r.putUUID("Id",UUID.randomUUID());
            r.putUUID("Port",UUID.randomUUID());
            r.putUUID("Issuer",id);
            r.putString("Mode",r==src?"供给":"需求");
            var depot=new CompoundTag();
            depot.putUUID("Issuer",id);
            r.put("Depot",depot);
            rules.add(r);
        }
        office.put("Rules",rules);
        band.workOrder.put("Office",office);
        FreightTerms.configure(band,id,new String[]{"合同","报价","1","3","1","45"},100);
        FreightTerms.configure(band,id,new String[]{"合同","签订","2","8","39","2"},100);
        var picked=new CompoundTag();
        picked.putLong("Signed",17);
        t.assertTrue(FreightTerms.size(dst,src,64)==8,"Batch cap");
        FreightTerms.start(dst,src,picked,8,100);
        FreightTerms.settle(dst,src,20,300);
        var resumed=dst.copy();
        FreightTerms.settle(resumed,src,20,310);
        FreightTerms.settle(resumed,src,25,900);
        var terms=resumed.getCompound("Terms");
        t.assertTrue(terms.getLong("Spent")==32 && src.getLong("Fulfilled")==8 && FreightTerms.size(resumed,src,4)==1
                && !FreightTerms.frozen(band,resumed,1100) && FreightTerms.frozen(band,resumed,48100),"Lost or duplicate receipt");
        var expensive=src.copy();
        expensive.getCompound("Quote").putInt("Unit",18);
        t.assertTrue(FreightTerms.adjust(dst,src,60)>FreightTerms.adjust(dst,expensive,60),"Price ignored");
        var req=LunarPact.parse("月球保持 64 根铜线，地球留 16 根，缺电先保供氧");
        t.assertTrue(req!=null && req.keep()==16 && req.target()==64 && req.copper()
                && LunarPact.parse("月球保持64，地球留16，缺电先保供氧，不要运输")==null,"Ambiguous intent");
        t.assertTrue(LunarPact.model(req).equals(LocalIntent.parse("{\"action\":\"月球常备\",\"count\":64,\"keep\":16}"))
                && LocalIntent.parse("{\"action\":\"补货\",\"count\":64,\"keep\":16}")==null,"Model changed intent");
        var pair=new LunarPact.Pair(src,dst);
        src.putInt("Keep",20);
        LunarPact.apply(band,id,pair,req,101,false);
        var receipt=new CompoundTag();
        receipt.putUUID("Sender",src.getUUID("Port"));
        dst.put("Receipt",receipt);
        LunarPact.apply(band,id,pair,new LunarPact.Terms(48,16,-1,true),102,false);
        t.assertTrue(dst.getInt("Target")==48 && src.getInt("Keep")==20 && dst.getBoolean("Requote")
                && dst.getCompound("Receipt").equals(receipt),"Amend broke custody");
        LunarPact.apply(band,id,pair,req,103,true);
        t.assertTrue(FreightTerms.frozen(band,dst,103),"Withdraw failed");
        var port=new CompoundTag();
        port.putUUID("Port",dst.getUUID("Port"));
        dst.putLong("Signed",16);
        dst.putLong("Stored",9);
        port.putLong("Signed",16);
        port.putInt("Available",15);
        FreightTerms.detachReceipt(dst,port);
        t.assertTrue(FreightTerms.remaining(dst.copy(),port)==7,"Detached port claimed an unsigned item");
        port.putBoolean("Occupied",true);
        t.assertTrue(FreightTerms.remaining(dst,port)==0,"Revoked port still accessible");
        var sightings=new CompoundTag();
        WorkEvidence.remember(sightings,"仓库","a",BlockPos.ZERO,id,"甲",100,6,4);
        WorkEvidence.remember(sightings,"仓库","a",BlockPos.ZERO,id,"乙",140,0,4);
        WorkEvidence.remember(sightings,"仓库","a",BlockPos.ZERO,id,"甲",105,6,4);
        var seen=sightings.getCompound("仓库");
        t.assertTrue(seen.getInt("Stock")==0 && seen.getString("Witness").equals("乙")
                && seen.getCompound("Last").getInt("Stock")==6,"Stale advice replaced physical evidence");
        t.succeed();
    }
}
