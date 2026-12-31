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
public final class StageSixtyTests {
    @GameTest(template="hand_meadow",batch="three_ports")
    public static void multiWorld(GameTestHelper t) {
        if (!ModList.get().isLoaded("gtceu") || !ModList.get().isLoaded("immersiveastra")) { t.succeed();return; }
        var earth=t.getLevel();
        var moon=java.util.stream.StreamSupport.stream(earth.getServer().getAllLevels().spliterator(),false)
                .filter(CrewSpace::moon).findFirst().orElseThrow();
        var mars=earth.getServer().getLevel(net.minecraft.resources.ResourceKey.create(
                net.minecraft.core.registries.Registries.DIMENSION,net.minecraft.resources.ResourceLocation.parse("gcyr:mars")));
        var id=UUID.randomUUID();
        var team=new BandData.Band(id);
        BandData.get(earth).add(team);
        var wire=new net.minecraft.world.item.ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM
                .get(net.minecraft.resources.ResourceLocation.parse("gtceu:copper_single_wire")));
        var pos=t.absolutePos(new BlockPos(2,0,2)).atY(212);
        var crew=new com.mojang.authlib.GameProfile(id,"MarsPlanner");
        var player=new net.neoforged.neoforge.common.util.FakePlayer(earth,crew);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,wire);
        var chunk=new net.minecraft.world.level.ChunkPos(pos);
        boolean forced=moon.setChunkForced(chunk.x,chunk.z,true);
        boolean red=mars.setChunkForced(chunk.x,chunk.z,true);
        try {
            for (var level:List.of(earth,moon,mars)) {
                var bus=net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.parse(
                        level!=earth?"immersiveastra:freight_receiving_bus":"immersiveastra:freight_dispatch_bus"));
                var p=new net.neoforged.neoforge.common.util.FakePlayer(level,crew);
                p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,wire.copy());
                for (int i=0;i<2;i++) {
                    var point=pos.east(i);
                    var block=i==0?net.minecraft.world.level.block.Blocks.BARREL:bus;
                    level.setBlockAndUpdate(point,block.defaultBlockState());
                    p.moveTo(point.above(),0,90);
                    block.setPlacedBy(level,point,level.getBlockState(point),p,new net.minecraft.world.item.ItemStack(block));
                    var result=PlanetSupply.register(p,team,("基地 "+(i==0?"仓库":level!=earth?"需求 1 4":"供给 1")).split(" "),
                            new net.minecraft.world.phys.BlockHitResult(point.getCenter(),net.minecraft.core.Direction.UP,point,false));
                    t.assertTrue(result.startsWith("基地已登记") || result.startsWith("工厂运行"),result);
                }
            }
            var rows=team.workOrder.getCompound("Office").getList("Rules",10);
            var source=rows.getCompound(0);
            var lunar=rows.getCompound(1);
            var martian=rows.getCompound(2);
            var book=team.workOrder;
            var office=book.getCompound("Office");
            String msg="说 今晚让月球和火星各常备 64 根手里这种铜线。地球留 16 根，最后一个备用泵不准动。缺电先保供氧。两地都缺时先送预计最早用完的基地。";
            var other=lunar.copy();
            other.putUUID("Id",UUID.randomUUID());
            other.putUUID("Port",UUID.randomUUID());
            rows.add(other);
            String question=SupplyMission.request(player,team,"说",msg.substring(2));
            t.assertTrue(question.contains("#2") && question.contains("#4"),"Ambiguous port not clarified "+question);
            var numbered=SupplyMission.request(player,team,"说",msg.substring(2).replace("月球","月球#2"));
            t.assertTrue(numbered.startsWith("提案"),numbered);
            SupplyMission.forget(player);
            rows.remove(3);
            CrewSpeech.request(player,team,msg);
            t.assertTrue(lunar.getInt("Target")==4 && martian.getInt("Target")==4,"Dispatched before approval");
            CrewSpeech.request(player,team,"确认派工");
            t.assertTrue(lunar.getInt("Target")==64 && martian.getInt("Target")==64 && source.getInt("Keep")==16
                    && book.getBoolean("KeepPump") && book.getBoolean("AirFirst"),"Partial proposal "+lunar.getString("Note"));
            office.putBoolean("Run",true);
            office.putBoolean("Network",true);
            ((net.minecraft.world.Container)moon.getBlockEntity(pos)).setItem(0,wire.copyWithCount(7));
            t.assertTrue(DispatchEstimate.first(earth,team,office,lunar,earth.getGameTime())==martian,"Empty depot did not take priority");
            var receipt=new CompoundTag();
            receipt.putUUID("Sender",source.getUUID("Port"));
            receipt.putUUID("Route",UUID.randomUUID());
            martian.put("Receipt",receipt.copy());
            CrewSpeech.request(player,team,"说 把火星改成32根");
            CrewSpeech.request(player,team,"确认派工");
            t.assertTrue(lunar.getInt("Target")==64 && martian.getInt("Target")==32
                    && martian.getBoolean("Requote") && receipt.equals(martian.getCompound("Receipt")),"In-flight cargo changed");
            CrewSpeech.request(player,team,msg.replace("64","48"));
            martian.getCompound("Depot").putUUID("Issuer",UUID.randomUUID());
            CrewSpeech.request(player,team,"确认派工");
            t.assertTrue(lunar.getInt("Target")==64 && martian.getInt("Target")==32,"Revocation caused partial execution");
            com.mojang.logging.LogUtils.getLogger().info("MULTI_WORLD_OK moon=64 mars=32 keep=16 pump=true air=true receipt=true");
        } finally {
            for (var level:List.of(earth,moon,mars)) {
                level.setBlockAndUpdate(pos.east(),net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
                level.setBlockAndUpdate(pos,net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            }
            if (red) mars.setChunkForced(chunk.x,chunk.z,false);
            if (forced) moon.setChunkForced(chunk.x,chunk.z,false);
            BandData.get(earth).removeEmptyBand(team);
        }
        t.succeed();
    }
    @GameTest(template="hand_meadow",batch="passive_alarm")
    public static void passiveAlarm(GameTestHelper t) {
        if (ModList.get().isLoaded("gtceu") && ModList.get().isLoaded("immersiveastra")) {
            var rig=new ResponseChecks(t.getLevel());
            try { rig.unattended(t); } finally { rig.close(); }
        }
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="information")
    public static void independentEvidence(GameTestHelper t) {
        var f=new CompoundTag();
        UUID sender=UUID.randomUUID();
        t.assertTrue(StockInquiry.report(f,sender,1,55,false,"one"),"Ignored initial report");
        for (int i=0;i<3;i++)
            t.assertFalse(StockInquiry.report(f,sender,1,55,false,"another relay"),"Repeated gossip corroborated itself");
        t.assertTrue(StockInquiry.report(f,UUID.randomUUID(),3,0,true,"witness") && f.getBoolean("Corrected")
                && !StockInquiry.report(f,sender,2,55,false,"stale") && f.getInt("Count")==0,"Ignored newer empty count");
        var history=new CompoundTag();
        var state=new CompoundTag();
        for (String field:List.of("Known","Enabled","Breathable","Active")) state.putBoolean(field,true);
        state.putInt("Pressure",65);
        state.putInt("MinPower",100);
        state.putLong("Breach",BlockPos.ZERO.asLong());
        var first=AirIncident.evaluate(history,state,100);
        t.assertTrue(first.hold() && first.isolation() && first.text().contains("缺电") && first.text().contains("破口"),"Combined fault");
        state.remove("Breach");
        state.putInt("Power",500);
        state.putInt("Pressure",60);
        t.assertTrue(AirIncident.evaluate(history,state,120).falling(),"Pump on but pressure fell");
        t.assertTrue(AirIncident.evaluate(history,state,140).hold(),"Immediate all-clear");
        history=history.copy();
        t.assertTrue(AirIncident.evaluate(history,state,160).hold() && AirIncident.evaluate(history,state,180).verified()
                && AirIncident.report(history,180).contains("80"),"Instability after restart");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="physical_recount",timeoutTicks=500)
    public static void physicalCount(GameTestHelper t) {
        var l=t.getLevel();
        var team=new BandData.Band(UUID.randomUUID());
        var data=BandData.get(l);
        data.add(team);
        var player=new net.neoforged.neoforge.common.util.FakePlayer(l,new com.mojang.authlib.GameProfile(team.commander,"StockTaker"));
        var stack=new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD,6);
        player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,stack.copyWithCount(1));
        var pos=t.absolutePos(new BlockPos(2,2,2));
        // The five-block walk can cross the template boundary. Keep both
        // ends ticking during the recount, even in unattended dedicated tests.
        var held=new java.util.HashSet<net.minecraft.world.level.ChunkPos>();
        for (int i=-1;i<7;i++) for (int j=-1;j<2;j++) {
            var cell=pos.offset(i,0,j);
            var chunk=new net.minecraft.world.level.ChunkPos(cell);
            if (l.setChunkForced(chunk.x,chunk.z,true)) held.add(chunk);
            l.setBlockAndUpdate(cell.below(),net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            for (int y=0;y<3;y++) l.setBlockAndUpdate(cell.above(y),net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
        }
        var store=CrewOrderTests.box(l,team,"仓库",pos,stack);
        var worker=CrewOrderTests.hand(l,team,pos.east(5),BandData.Profession.FARMHAND);
        String[] args={"核实","仓库"};
        StockInquiry.request(player,team,args);
        t.assertFalse(team.workOrder.getCompound("StockInquiry").contains("Proof"),"Remote check counted as eyewitness");
        t.succeedWhen(()->{
            var q=team.workOrder.getCompound("StockInquiry");
            var proof=q.getCompound("Proof");
            t.assertTrue(proof.hasUUID("Witness") && worker.getUUID().equals(proof.getUUID("Witness")),
                    q.getString("State")+" position="+worker.blockPosition()+" workerTicks="+worker.tickCount
                            +" indexed="+(l.getEntity(worker.getUUID())==worker)+" alive="+worker.isAlive());
            if (!proof.contains("Before")) {
                t.assertTrue(proof.getInt("Count")==6 && store.countItem(stack.getItem())==6,"Recount changed stock");
                store.clearContent();
                StockInquiry.request(player,team,args);
                t.assertTrue(false,"Recheck");
            }
            t.assertTrue(proof.getInt("Before")==6 && proof.getInt("Count")==0,"Stale memory");
            data.removeHand(team,worker.getUUID());
            worker.discard();
            data.removeEmptyBand(team);
            for (var chunk:held) l.setChunkForced(chunk.x,chunk.z,false);
            com.mojang.logging.LogUtils.getLogger().info("PHYSICAL_RECOUNT_OK witnessed=6 rechecked=0");
        });
    }
}
