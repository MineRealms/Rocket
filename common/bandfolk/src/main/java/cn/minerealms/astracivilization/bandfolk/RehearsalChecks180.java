package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcRehearsal;
import cn.minerealms.astracivilization.storage.NpcSupplyLesson;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import com.gregtechceu.gtceu.api.machine.SimpleTieredMachine;
import com.lowdragmc.lowdraglib.gui.modular.ModularUI;
import com.lowdragmc.lowdraglib.gui.modular.ModularUIContainer;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import static cn.minerealms.astracivilization.bandfolk.TeachingPlatform180.*;
import static cn.minerealms.astracivilization.bandfolk.TeachingMenus180.*;

final class RehearsalChecks180 {
    static void storage(GameTestHelper t,ServerPlayer p) {
        var l=t.getLevel();
        var center=t.absolutePos(new BlockPos(2,0,2)).atY(184);
        var at=center.offset(7-Math.floorMod(center.getX(),16),0,7-Math.floorMod(center.getZ(),16));
        var chunk=new ChunkPos(at);
        boolean forced=l.setChunkForced(chunk.x,chunk.z,true);
        t.startSequence().thenWaitUntil(()->t.assertTrue(l.isPositionEntityTicking(at)
                && l.areEntitiesLoaded(chunk.toLong()),"Shelf section not ticking"))
                .thenExecute(()->{
                    var h=(HandEntity)EntityType.VILLAGER.create(l);
                    try {
                        for (var pos:BlockPos.betweenClosed(at.offset(-2,-1,-1),at.offset(2,-1,3))) {
                            l.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
                            for (int i=1;i<=4;i++) l.setBlockAndUpdate(pos.above(i),Blocks.AIR.defaultBlockState());
                        }
                        p.moveTo(at.south(2),180,0);
                        h.moveTo(at.south(3),180,0);
                        h.setYHeadRot(180);
                        h.setNoAi(true);
                        t.assertTrue(l.addFreshEntity(h),"Missing observer");
                        for (var pos:List.of(at.west(),at,at.east())) l.setBlockAndUpdate(pos,Blocks.BARREL.defaultBlockState());
                        var source=(Container)l.getBlockEntity(at.west());
                        var wrong=(Container)l.getBlockEntity(at);
                        var end=(Container)l.getBlockEntity(at.east());
                        var bag=p.getInventory();
                        for (int i=1;i<=3;i++) {
                            var sample=new ItemStack(i==1?Items.FLINT:i==2?Items.BLUE_WOOL:Items.RED_WOOL);
                            source.setItem(i,sample.copyWithCount(4));
                            open(p,ChestMenu.threeRows(60,bag,source));
                            bag.setItem(i,source.removeItem(i,4));
                            close(p);
                            open(p,ChestMenu.threeRows(61,bag,wrong));
                            wrong.setItem(i,bag.removeItem(i,2));
                            close(p);
                            open(p,ChestMenu.threeRows(62,bag,wrong));
                            var back=wrong.removeItem(i,i==1?1:2);
                            bag.getItem(i).grow(back.getCount());
                            close(p);
                            t.assertTrue(NpcSupplyLesson.destination(h,at,sample,null)==0,"Premature lesson");
                            open(p,ChestMenu.threeRows(63,bag,end));
                            end.setItem(i,bag.removeItem(i,4));
                            close(p);
                            t.assertTrue(NpcSupplyLesson.destination(h,at.east(),sample,p.getUUID())==(i==1?0:-5)
                                    && end.countItem(sample.getItem())==(i==1?3:4) && bag.getItem(i).isEmpty(),
                                    "Partial correction lost custody "+i);
                        }
                        var saved=h.saveWithoutId(new net.minecraft.nbt.CompoundTag());
                        h.discard();
                        var restored=(HandEntity)EntityType.VILLAGER.create(l);
                        restored.load(saved);
                        var green=new ItemStack(Items.GREEN_WOOL);
                        var ranked=NpcSupplyLesson.storageOrder(restored,List.of(at,at.east()),green,p.getUUID());
                        t.assertTrue(ranked.get(0).equals(at.east()) && NpcSupplyLesson.destination(restored,at,green,null)>0
                                && NpcSupplyLesson.destination(restored,at.east(),green,UUID.randomUUID())==0
                                && wrong.countItem(Items.FLINT)==1 && source.isEmpty(),"Lost correction on reload");
                        System.out.println("TEACH224_SHELF undo=2 partial=blocked analogy=wool restored=true");
                    } finally {
                        h.discard();
                        if (forced) l.setChunkForced(chunk.x,chunk.z,false);
                    }
                }).thenSucceed();
    }

    private static void demonstrate(ServerPlayer p,Container source,Container first,Container overflow,
                                    Container wrong,ItemStack sample,int fill) {
        var bag=p.getInventory();
        source.setItem(0,sample.copy());
        first.clearContent();
        overflow.clearContent();
        first.setItem(0,sample.copyWithCount(64-fill));
        for (int i=1;i<first.getContainerSize();i++) first.setItem(i,new ItemStack(Items.STONE,64));
        open(p,ChestMenu.threeRows(70,bag,source));
        bag.setItem(0,source.removeItem(0,sample.getCount()));
        close(p);
        if (wrong!=null) {
            open(p,ChestMenu.threeRows(73,bag,wrong));
            wrong.setItem(0,bag.removeItem(0,1));
            close(p);
            open(p,ChestMenu.threeRows(74,bag,wrong));
            bag.getItem(0).grow(wrong.removeItem(0,1).getCount());
            close(p);
        }
        open(p,ChestMenu.threeRows(71,bag,first));
        first.getItem(0).grow(bag.removeItem(0,fill).getCount());
        close(p);
        open(p,ChestMenu.threeRows(72,bag,overflow));
        overflow.setItem(0,bag.removeItem(0,sample.getCount()-fill));
        close(p);
    }

    static void overflow(GameTestHelper t,ServerPlayer p) {
        overflow(t,p,false);
    }

    static void overflow(GameTestHelper t,ServerPlayer p,boolean rotate) {
        overflow(t,p,rotate,false);
    }

    static void overflow(GameTestHelper t,ServerPlayer p,boolean rotate,boolean mirror) {
        var l=t.getLevel();
        var center=t.absolutePos(new BlockPos(2,0,2)).atY(mirror?202:rotate?192:185);
        var start=center.offset(7-Math.floorMod(center.getX(),16),0,5-Math.floorMod(center.getZ(),16));
        var chunk=new ChunkPos(start);
        boolean forced=l.setChunkForced(chunk.x,chunk.z,true);
        t.startSequence().thenWaitUntil(()->t.assertTrue(l.isPositionEntityTicking(start)
                && l.areEntitiesLoaded(chunk.toLong()),"Shelf section not ticking"))
                .thenExecute(()->checkOverflow(t,p,start,rotate,mirror))
                .thenIdle(22)
                .thenExecute(()->{ if (forced) l.setChunkForced(chunk.x,chunk.z,false); })
                .thenSucceed();
    }

    private static void checkOverflow(GameTestHelper t,ServerPlayer p,BlockPos start,boolean rotate,boolean mirror) {
        var l=t.getLevel();
        for (var pos:BlockPos.betweenClosed(start.offset(-1,-1,-1),start.offset(2,-1,6))) {
            l.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
            for (int i=1;i<=3;i++) l.setBlockAndUpdate(pos.above(i),Blocks.AIR.defaultBlockState());
        }
        var first=start.south(5);
        // (2,1) to (2,-1) cannot be explained by any quarter turn.
        var backup=mirror?first.offset(2,1,-1):rotate?first.south():first.east();
        var shown=mirror?start.offset(2,0,1):start.east();
        for (var pos:List.of(start.west(),start,shown,start.east(2)))
            l.setBlockAndUpdate(pos,Blocks.BARREL.defaultBlockState());
        var source=(Container)l.getBlockEntity(start.west());
        var primary=(Container)l.getBlockEntity(start);
        var secondary=(Container)l.getBlockEntity(shown);
        var hand=(HandEntity)EntityType.VILLAGER.create(l);
        p.moveTo(start.south(),180,0);
        hand.moveTo(start.south(3),180,0);
        hand.setYHeadRot(180);
        hand.setNoAi(true);
        t.assertTrue(l.addFreshEntity(hand),"Missing observer");
        // Gems are collectable on both loaders. Forge sorts loose planks
        // into street bins, which have their own access and deposit rules.
        var sample=new ItemStack(Items.AMETHYST_SHARD,7);
        t.assertTrue(HandEntity.isCollectible(sample),"Cargo is not a collectable item");
        var sites=List.of(backup,first);
        java.util.function.Function<BlockPos,Container> access=pos->HandStorage.available(l,null,pos);
        var wrong=(Container)l.getBlockEntity(start.east(2));
        demonstrate(p,source,primary,secondary,mirror?null:wrong,new ItemStack(Items.EMERALD,5),2);
        l.setBlockAndUpdate(first,Blocks.BARREL.defaultBlockState());
        l.setBlockAndUpdate(backup,Blocks.BARREL.defaultBlockState());

        var moved=(Container)l.getBlockEntity(first);
        var remainder=(Container)l.getBlockEntity(backup);
        moved.setItem(0,sample.copyWithCount(61));
        for (int i=1;i<moved.getContainerSize();i++) moved.setItem(i,new ItemStack(Items.STONE,64));
        t.assertTrue(NpcSupplyLesson.nextShelf(hand,sites,sample,p.getUUID(),access)==null,"One example generalized");
        demonstrate(p,source,primary,secondary,null,new ItemStack(Items.DIAMOND,6),4);
        t.assertTrue(first.equals(NpcSupplyLesson.nextShelf(hand,sites,sample.copyWithCount(2),p.getUUID(),access)),
                "Short load should fit the first shelf");
        for (int i=0;i<remainder.getContainerSize();i++) remainder.setItem(i,new ItemStack(Items.STONE,64));
        t.assertTrue(NpcSupplyLesson.nextShelf(hand,sites,sample,p.getUUID(),access)==null,
                "No space for the rest");
        remainder.clearContent();
        if (rotate || mirror) {
            var another=mirror?first.offset(2,0,1):first.west();
            l.setBlockAndUpdate(another,Blocks.BARREL.defaultBlockState());
            t.assertTrue(NpcSupplyLesson.nextShelf(hand,List.of(backup,another,first),sample,p.getUUID(),access)==null,
                    "Ambiguous rotated pair");
            l.removeBlock(another,false);
        }
        hand.moveTo(rotate || mirror?first.east():first.south(),180,0);
        var saved=hand.saveWithoutId(new net.minecraft.nbt.CompoundTag());
        hand.discard();
        var restored=(HandEntity)EntityType.VILLAGER.create(l);
        restored.load(saved);
        t.assertTrue(first.equals(NpcSupplyLesson.nextShelf(restored,sites,sample,p.getUUID(),access))
                && NpcSupplyLesson.nextShelf(restored,sites,sample,UUID.randomUUID(),access)==null
                && NpcSupplyLesson.nextShelf(restored,sites,sample,p.getUUID(),pos->pos.equals(backup)?null:access.apply(pos))==null,
                "Missing translated pair or bypassed access");
        restored.valuables.setItem(0,sample.copy());
        var employer=new BandData.Band(p.getUUID());
        var member=new BandData.Member("Porter",BandData.Profession.HAULER,BandData.TradeTheme.FIELD);
        employer.hands.put(restored.getUUID(),member);
        restored.syncBand(employer,member);
        var nearby=new LinkedHashSet<BlockPos>();
        HandStorage.nearby(l,restored,3,nearby);
        t.assertTrue(nearby.containsAll(sites) && HandStorage.inReach(l,restored,first)
                && HandStorage.inReach(l,restored,backup),"Shelves out of reach "+nearby+" at "+restored.position());
        boolean stored=restored.jobs.storeSupplies(l,restored,employer,false);
        t.assertTrue(stored && moved.countItem(sample.getItem())==64 && remainder.isEmpty()
                && restored.valuables.countItem(sample.getItem())==4,"First deposit "+stored+" primary="
                +moved.countItem(sample.getItem())+" backup="+remainder.countItem(sample.getItem())
                +" carried="+restored.valuables.countItem(sample.getItem()));
        t.runAfterDelay(21,()->{
            boolean finished=restored.jobs.storeSupplies(l,restored,employer,false);
            t.assertTrue(finished && moved.countItem(sample.getItem())==64 && remainder.countItem(sample.getItem())==4
                    && restored.valuables.isEmpty(),"Second deposit "+finished+" primary="+moved.countItem(sample.getItem())
                    +" backup="+remainder.countItem(sample.getItem())+" carried="+restored.valuables.countItem(sample.getItem()));
            System.out.println((mirror?"TEACH254 reflected=true rise=1 conflict=blocked":rotate?"TEACH244 quarterTurn=true ambiguous=blocked":"TEACH235_236")
                    +" primary=3 remainder=4 translated=true reloaded=true");
        });
    }

    static void longLine(GameTestHelper t) {
        var line=new NpcRehearsal();
        t.assertTrue(line.take(Map.of("grain",567,"binder",1)),line.problem());
        for (int i=1;i<=63;i++) {
            t.assertTrue(line.append("press","pellet",Map.of("grain",9),"piece",1,i),line.problem());
            t.assertTrue(line.remainingRuns()==63-i,"Loop guard failed at "+i);
        }
        t.assertTrue(line.append("combine","join",Map.of("piece",63,"binder",1),"case",1,100),line.problem());
        var proof=line.snapshot("case",1);
        t.assertTrue(NpcRehearsal.balanced(proof) && proof.getInt("LongestRun")==63
                && proof.getList("Operations",10).getCompound(19).getLong("Ticks")==20,"Repeated history lost");
        proof.putInt("LongestRun",64);
        t.assertTrue(!NpcRehearsal.balanced(proof) && !line.append("press","extra",Map.of("case",1),"next",1),
                "Unverified repetition accepted");
        var loop=new NpcRehearsal();
        t.assertTrue(loop.take(Map.of("raw",1)) && loop.append("a","make",Map.of("raw",1),"part",1)
                && loop.append("b","work",Map.of("part",1),"middle",1)
                && !loop.append("c","undo",Map.of("middle",1),"part",1),"Cyclic intermediate accepted");
        var mixed=new NpcRehearsal();
        t.assertTrue(mixed.take(Map.of("raw",2)) && mixed.append("a","make",Map.of("raw",1),"part",1)
                && mixed.append("b","make",Map.of("raw",1),"part",1) && mixed.putBack(Map.of("part",1),"case")
                && mixed.append("c","use",Map.of("part",1),"case",1) && mixed.snapshot("case",1).isEmpty(),
                "Guessed which of two different machines had produced the returned batch");
        var split=new NpcRehearsal();
        t.assertTrue(split.take(Map.of("raw",1)) && split.append("a","make",Map.of("raw",1),"part",2)
                && split.putBack(Map.of("part",1),"case") && split.append("c","use",Map.of("part",1),"case",1)
                && split.snapshot("case",1).isEmpty(),"Credited part of a batch");
        var roles=new NpcRehearsal();
        var tool=Map.of("die",1);
        var chips=Map.of("chips",2);
        t.assertTrue(roles.take(Map.of("raw",2,"die",1))
                && roles.append("a","punch",Map.of("raw",1),"case",1,12,tool,chips)
                && roles.append("a","punch",Map.of("raw",1),"case",1,15,tool,chips)
                && roles.snapshot("case",2).isEmpty() && roles.putBack(Map.of("die",1,"chips",4),"case"),roles.problem());
        var replay=new NpcRehearsal();
        t.assertTrue(replay.replay(roles.journal(),"case"),replay.problem());
        var verified=replay.snapshot("case",2);
        t.assertTrue(NpcRehearsal.balanced(verified) && verified.getCompound("Tools").getInt("die")==1
                && verified.getCompound("Sources").size()==1 && verified.getCompound("ReturnedSide").getInt("chips")==4,
                "Reusable tooling charged twice or output lost "+verified);
        verified.getList("Operations",10).getCompound(0).getCompound("Byproducts").putInt("chips",1);
        t.assertTrue(!NpcRehearsal.balanced(verified) && !roles.take(chips),"Credited an unverified side output");
        var missingTool=new NpcRehearsal();
        t.assertTrue(missingTool.take(Map.of("raw",1))
                && !missingTool.append("a","punch",Map.of("raw",1),"case",1,12,tool,chips),"Unwitnessed tool accepted");
        System.out.println("REPEAT180 steps=64 repeated=63 guard=0 overflow=blocked loop=blocked");
        t.succeed();
    }
}

// The real machines run all five cycles. No event for a completed recipe is
// simulated and no item is created to stand in for a missing intermediate.
final class IndustrialChecks180 {
    private static final net.minecraft.server.level.TicketType<ChunkPos> TRANSFER =
            net.minecraft.server.level.TicketType.create("bandfolk_test_transfer",Comparator.comparingLong(ChunkPos::toLong),5300);
    enum Scenario {RESUME,WIRE,ORDER,TOOLS,LOANS,ALLOY,TOP_UP,OVERDRAW}

    static void start(GameTestHelper t,Scenario scenario) {
        var l=t.getLevel();
        int height=switch(scenario) {
            case TOOLS,LOANS -> 283;
            case ORDER,ALLOY -> 315;
            default -> 270;
        };
        var center=t.absolutePos(new BlockPos(2,0,2)).atY(height);
        var site=center.offset(7-Math.floorMod(center.getX(),16),0,7-Math.floorMod(center.getZ(),16));
        var chunk=new ChunkPos(site);
        boolean forced=l.setChunkForced(chunk.x,chunk.z,true);
        t.startSequence().thenWaitUntil(()->t.assertTrue(l.isPositionEntityTicking(site)
                && l.areEntitiesLoaded(chunk.toLong()),"Section not ticking"))
                .thenExecute(()->check(t,site,scenario,()->{
                    if (forced) l.setChunkForced(chunk.x,chunk.z,false);
                }));
    }

    private static ItemStack item(String id,int n) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse(id)),n);
    }

    private static String tell(ServerPlayer p,BandData.Band b,String mode) {
        return FieldTeaching.command(p,b,new String[]{"教学",mode});
    }

    private static void machine(ServerPlayer p,SimpleTieredMachine mill,int id) {
        open(p,new ModularUIContainer(new ModularUI(176,166,mill,p),id));
    }

    private static void check(GameTestHelper t,BlockPos at,Scenario scenario,Runnable unforce) {
        boolean roles=scenario==Scenario.TOOLS || scenario==Scenario.LOANS;
        boolean wire=scenario==Scenario.WIRE || scenario==Scenario.ORDER;
        boolean order=scenario==Scenario.ORDER || scenario==Scenario.LOANS || scenario==Scenario.ALLOY;
        var l=t.getLevel();
        for (var pos:BlockPos.betweenClosed(at.offset(-4,-1,-2),at.offset(4,-1,4))) {
            l.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState());
            for (int i=1;i<=4;i++) l.setBlockAndUpdate(pos.above(i),Blocks.AIR.defaultBlockState());
            if (order) l.setBlockAndUpdate(pos.above(5),Blocks.GLASS.defaultBlockState());
        }
        var b=new BandData.Band(UUID.randomUUID());
        var data=BandData.get(l);
        data.add(b);
        var p=teacher(l,b.commander);
        p.moveTo(at.south(2),180,0);
        var h=(HandEntity)EntityType.VILLAGER.create(l);
        var member=new BandData.Member("Worker",BandData.Profession.HAULER,BandData.TradeTheme.FIELD);
        data.addHand(b,h.getUUID(),member);
        // A GameTestServer can reuse its world. A discarded actor does not
        // release its team's warehouse claims, including in other dimensions.
        Runnable release=()->{
            try {
                data.removeHand(b,h.getUUID());
                data.removeEmptyBand(b);
                t.assertTrue(data.owned(b.commander)==null,"Test team retained station claims");
            } finally { unforce.run(); }
        };
        h.moveTo(at.south(3),180,0);
        h.syncBand(b,member);
        h.setNoAi(true);
        l.addFreshEntity(h);
        b.workOrder.putUUID("First",h.getUUID());
        var sample=item("gtceu:bronze_ingot",1);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,sample.copy());
        l.setBlockAndUpdate(at.west(),roles?extruder():press(1));
        l.setBlockAndUpdate(at.east(),roles?lathe():wire?wiremill(1):alloy(1));
        l.setBlockAndUpdate(at.west(2),Blocks.BARREL.defaultBlockState());
        l.setBlockAndUpdate(at.east(2),Blocks.BARREL.defaultBlockState());
        int x=-2;
        for (String key:List.of("仓库","机器","机器2","交付箱")) {
            CrewOrders.bind(b.workOrder,key,l,at.offset(x,0,0),Direction.UP);
            b.workOrder.getCompound(key).putUUID("Issuer",b.commander);
            x+=x==-1?2:1;
        }
        var press=(SimpleTieredMachine)MetaMachine.getMachine(l,at.west());
        var mill=(SimpleTieredMachine)MetaMachine.getMachine(l,at.east());
        press.energyContainer.setEnergyStored(press.energyContainer.getEnergyCapacity());
        mill.energyContainer.setEnergyStored(mill.energyContainer.getEnergyCapacity());
        long[] battery={roles?1_200_000:48000};
        boolean[] feed={true};
        t.onEachTick(()->{
            if (battery[0]>0 && feed[0]) battery[0]-=press.energyContainer.changeEnergy(Math.min(32,battery[0]));
            if (battery[0]>0) battery[0]-=mill.energyContainer.changeEnergy(Math.min(roles?512:32,battery[0]));
        });
        var stock=(Container)l.getBlockEntity(at.west(2));
        var sink=(Container)l.getBlockEntity(at.east(2));
        if (scenario==Scenario.TOP_UP || scenario==Scenario.OVERDRAW) {
            topUp(t,h,b,p,press,mill,stock,sink,scenario==Scenario.OVERDRAW,release);
            return;
        }
        if (roles) {
            toolsAndSide(t,h,b,p,press,mill,stock,sink,order,release);
            return;
        }
        if (order) {
            if (wire) order(t,at,h,b,p,press,mill,stock,sink,release);
            else retool(t,at,h,b,p,press,mill,stock,sink,release);
            return;
        }
        if (wire) {
            wire(t,at,h,b,p,press,mill,stock,sink,release);
            return;
        }
        stock.setItem(0,item("gtceu:copper_nugget",27));
        stock.setItem(1,item("gtceu:tin_nugget",9));
        stock.setItem(3,item("gtceu:copper_nugget",9));
        var bag=p.getInventory();
        tell(p,b,"观察");
        open(p,ChestMenu.threeRows(10,bag,stock));
        bag.setItem(2,stock.removeItem(1,9));
        close(p);
        var lost=bag.removeItem(2,1);
        machine(p,press,11);
        close(p);
        String rejection=tell(p,b,"确认");
        t.assertTrue(rejection.contains("示范物料发生变化") && !h.getPersistentData().contains(ObservedLine.KEY),rejection);
        tell(p,b,"取消");
        var restored=bag.removeItem(2,8);
        restored.grow(lost.getCount());
        stock.setItem(1,restored);
        // A sink changed by someone else is never an undo.
        tell(p,b,"观察");
        open(p,ChestMenu.threeRows(21,bag,stock));
        bag.setItem(2,stock.removeItem(1,9));
        close(p);
        open(p,ChestMenu.threeRows(22,bag,sink));
        sink.setItem(0,bag.removeItem(2,9));
        close(p);
        var displaced=sink.removeItem(0,1);
        open(p,ChestMenu.threeRows(23,bag,sink));
        close(p);
        t.assertTrue(tell(p,b,"确认").contains("纠错超时") && !h.getPersistentData().contains(ObservedLine.KEY),
                "Unrelated withdrawal passed an undo");
        tell(p,b,"取消");
        displaced.grow(sink.removeItem(0,8).getCount());
        stock.setItem(1,displaced);
        stock.setItem(2,new ItemStack(net.minecraft.world.item.Items.FLINT));
        String start=tell(p,b,"观察");
        t.assertTrue(start.startsWith("从登记"),start);
        open(p,ChestMenu.threeRows(12,bag,stock));
        bag.setItem(6,stock.removeItem(2,1));
        bag.setItem(2,stock.removeItem(1,9));
        close(p);
        open(p,ChestMenu.threeRows(24,bag,stock));
        stock.setItem(2,bag.removeItem(6,1));
        bag.setItem(1,stock.removeItem(0,27));
        close(p);
        machine(p,press,13);
        t.assertTrue(press.importItems.insertItem(0,bag.removeItem(2,9),false).isEmpty(),"Tin rejected");
        t.startSequence().thenWaitUntil(()->t.assertTrue(press.getRecipeLogic().getProgress()>2,"Tin not started"))
                .thenExecute(()->{
                    close(p);
                    feed[0]=false;
                    press.energyContainer.setEnergyStored(0);
                    String wait=tell(p,b,"预览");
                    t.assertTrue(wait.contains("等待供电") && wait.contains("原机续看"),wait);
                }).thenExecuteAfter(4,()->feed[0]=true)
                .thenWaitUntil(()->t.assertTrue(press.exportItems.getStackInSlot(0).getCount()==1,"Tin still in progress"))
                .thenExecute(()->{
                    String held=tell(p,b,"确认");
                    t.assertTrue(held.contains("待取") && !h.getPersistentData().contains(ObservedLine.KEY),held);
                    machine(p,press,14);
                    bag.setItem(4,press.exportItems.extractItem(0,64,false));
                    close(p);
                    open(p,ChestMenu.threeRows(25,bag,sink));
                    sink.setItem(0,bag.removeItem(4,1));
                    close(p);
                    String misplaced=tell(p,b,"确认");
                    t.assertTrue(misplaced.contains("保留前 1 道") && !h.getPersistentData().contains(ObservedLine.KEY),misplaced);
                    open(p,ChestMenu.threeRows(26,bag,sink));
                    bag.setItem(4,sink.removeItem(0,1));
                    close(p);
                    t.assertTrue(tell(p,b,"预览").startsWith("已核对 1 道"),"Lost completed tin batch");
                }).thenWaitUntil(()->t.assertTrue(WitnessGT.idle(l,b,"机器",press),"Press busy"))
                .thenExecute(()->{
                    machine(p,press,15);
                    t.assertTrue(press.importItems.insertItem(0,bag.removeItem(1,27),false).isEmpty(),"Stacked input rejected");
                }).thenWaitUntil(()->t.assertTrue(press.exportItems.getStackInSlot(0).getCount()==3,"Waiting for three copper outputs"))
                .thenExecute(()->{
                    bag.setItem(3,press.exportItems.extractItem(0,64,false));
                    close(p);
                    String before=tell(p,b,"预览");
                    t.assertTrue(before.startsWith("已核对 4 道"),before);
                    open(p,ChestMenu.threeRows(71,bag,sink));
                    sink.setItem(0,bag.removeItem(3,3));
                    close(p);
                    open(p,ChestMenu.threeRows(72,bag,sink));
                    bag.setItem(3,sink.removeItem(0,1));
                    close(p);
                    String partial=tell(p,b,"确认");
                    t.assertTrue(partial.contains("保留前 4 道") && partial.contains("copper_ingot=2")
                            && !h.getPersistentData().contains(ObservedLine.KEY),partial);
                    open(p,ChestMenu.threeRows(73,bag,sink));
                    bag.getItem(3).grow(sink.removeItem(0,2).getCount());
                    close(p);
                    t.assertTrue(tell(p,b,"预览").startsWith("已核对 4 道")
                            && bag.getItem(3).getCount()==3 && sink.isEmpty(),"Split undo lost material");
                    String held=tell(p,b,"暂存");
                    t.assertTrue(held.startsWith("已暂存"),held);
                    var draft=h.getPersistentData().getCompound(ObservedLine.DRAFT).copy();
                    t.assertTrue(!draft.isEmpty() && draft.contains("Events"),"Missing lesson draft");
                    var copper=bag.removeItem(3,1);
                    t.assertTrue(!tell(p,b,"续学").startsWith("已续学"),"Missing matter was accepted");
                    bag.getItem(3).grow(copper.getCount());
                    var oldMark=b.workOrder.getCompound("机器").copy();
                    b.workOrder.remove("机器");
                    t.assertTrue(!tell(p,b,"续学").startsWith("已续学"),"Revoked station accepted");
                    b.workOrder.put("机器",oldMark);
                    var tampered=draft.copy();
                    tampered.putUUID("Teacher",UUID.randomUUID());
                    h.getPersistentData().put(ObservedLine.DRAFT,tampered);
                    t.assertTrue(!tell(p,b,"续学").startsWith("已续学"),"Wrong teacher accepted");
                    h.getPersistentData().put(ObservedLine.DRAFT,draft);
                    String resumption=tell(p,b,"续学");
                    t.assertTrue(resumption.contains("已续学") && resumption.contains("核对 4 道")
                            && !h.getPersistentData().contains(ObservedLine.DRAFT),resumption);
                    System.out.println("TEACH200_DRAFT verified=4 missing=true revoked=true foreign=true");
                }).thenWaitUntil(()->t.assertTrue(WitnessGT.idle(l,b,"机器",press),"Waiting for compressor"))
                .thenExecute(()->{
                    // One extra complete cycle. It goes back to the warehouse
                    // and must not inflate the quantities of the learned line.
                    open(p,ChestMenu.threeRows(36,bag,stock));
                    bag.setItem(1,stock.removeItem(3,9));
                    close(p);
                    machine(p,press,37);
                    t.assertTrue(press.importItems.insertItem(0,bag.removeItem(1,9),false).isEmpty(),"Extra input rejected");
                }).thenWaitUntil(()->t.assertTrue(press.exportItems.getStackInSlot(0).getCount()==1,"Extra copper pending"))
                .thenExecute(()->{
                    bag.setItem(1,press.exportItems.extractItem(0,1,false));
                    close(p);
                    open(p,ChestMenu.threeRows(38,bag,stock));
                    stock.setItem(3,bag.removeItem(1,1));
                    close(p);
                    machine(p,mill,16);
                    t.assertTrue(mill.importItems.insertItem(0,bag.removeItem(3,3),false).isEmpty()
                            && mill.importItems.insertItem(1,bag.removeItem(4,1),false).isEmpty(),"Alloy inputs rejected");
                }).thenWaitUntil(()->t.assertTrue(mill.exportItems.getStackInSlot(0).getCount()==4,"Waiting for alloy"))
                .thenExecute(()->{
                    bag.setItem(5,mill.exportItems.extractItem(0,64,false));
                    close(p);
                    open(p,ChestMenu.threeRows(17,bag,sink));
                    sink.setItem(0,bag.removeItem(5,3));
                    close(p);
                    String shortfall=tell(p,b,"确认");
                    t.assertTrue(shortfall.contains("还差 1 个") && !h.getPersistentData().contains(ObservedLine.KEY),shortfall);
                    open(p,ChestMenu.threeRows(18,bag,sink));
                    sink.setItem(1,bag.removeItem(5,1));
                    close(p);
                    String answer=tell(p,b,"确认");
                    t.assertTrue(answer.startsWith("已学会") && answer.contains("连做 3 批")
                            && answer.contains("续看 2 次") && answer.contains("分 2 次交付"),answer);
                    t.assertTrue(answer.contains("同箱换料 1 次") && answer.contains("纠正误放 2 次")
                            && stock.removeItem(2,1).is(net.minecraft.world.item.Items.FLINT),answer);
                    System.out.println("TEACH243_UNDO split=1+2 copper=3 loaded=true foreign=blocked");
                    System.out.println("TEACH190_UNDO wrongSink=true foreignRejected=true swap=true");
                    var proof=h.getPersistentData().getList(ObservedLine.KEY,10).getCompound(0);
                    t.assertTrue(answer.contains("重复加工 1 批") && proof.getInt("Trimmed")==1
                            && proof.getCompound("Sources").getInt("gtceu:copper_nugget")==27
                            && stock.removeItem(3,1).is(net.minecraft.world.item.Items.COPPER_INGOT),answer);
                    System.out.println("TEACH224_REDUCE seen=6 learned=5 copper=36 retained=27 returned=1");
                    t.assertTrue(stock.isEmpty() && sink.getItem(0).getCount()==3 && sink.getItem(1).getCount()==1
                            && sink.getItem(0).is(sample.getItem()) && sink.getItem(1).is(sample.getItem())
                            && p.getMainHandItem().getCount()==1 && WitnessGT.empty(press) && WitnessGT.empty(mill),"Stock mismatch");
                    for (int i=1;i<=5;i++) t.assertTrue(bag.getItem(i).isEmpty(),"Surplus "+i);
                    transfer(t,at,h,b);
                    p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,item("gtceu:tin_ingot",1));
                    stock.setItem(0,item("gtceu:tin_nugget",9));
                    String second=tell(p,b,"观察");
                    t.assertTrue(second.startsWith("从登记"),second);
                    open(p,ChestMenu.threeRows(30,bag,stock));
                    bag.setItem(2,stock.removeItem(0,9));
                    close(p);
                    machine(p,press,31);
                    t.assertTrue(press.importItems.insertItem(0,bag.removeItem(2,9),false).isEmpty(),"Second tin rejected");
                }).thenWaitUntil(()->t.assertTrue(press.exportItems.getStackInSlot(0).getCount()==1,"Second lesson pending"))
                .thenExecute(()->{
                    bag.setItem(2,press.exportItems.extractItem(0,64,false));
                    close(p);
                    open(p,ChestMenu.threeRows(32,bag,sink));
                    sink.setItem(2,bag.removeItem(2,1));
                    close(p);
                    var answer=tell(p,b,"确认");
                    t.assertTrue(answer.startsWith("已学会") && h.getPersistentData().getList(ObservedLine.KEY,10).size()==2,answer);
                }).thenWaitUntil(()->t.assertTrue(WitnessGT.idle(l,b,"机器",press) && WitnessGT.idle(l,b,"机器2",mill),"Waiting for idle machines"))
                .thenExecute(()->{
                    press.energyContainer.setEnergyStored(press.energyContainer.getEnergyCapacity());
                    mill.energyContainer.setEnergyStored(mill.energyContainer.getEnergyCapacity());
                    p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,sample.copy());
                    stock.setItem(0,item("gtceu:copper_nugget",36));
                    stock.setItem(1,item("gtceu:tin_nugget",9));
                    stock.setItem(2,item("minecraft:copper_ingot",2));
                    stock.setItem(3,sink.removeItem(2,1));
                    var report=FieldTeaching.command(p,b,new String[]{"教学","推演","7"});
                    t.assertTrue(report.contains("依据 2 次示范") && report.contains("合计 7 批") && report.contains("余 1")
                            && !report.contains("待补") && stock.getItem(0).getCount()==36 && stock.getItem(3).getCount()==1,report);
                    verifyReceipts(t,h,b);
                    p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,item("gtceu:lead_ingot",1));
                    var variant=FieldTeaching.command(p,b,new String[]{"教学","推演","3"});
                    t.assertTrue(variant.contains("类推 换机 机器3 3 批") && variant.contains("待补")
                            && variant.contains("lead_nugget=27"),variant);
                    stock.setItem(6,item("gtceu:lead_nugget",27));
                    var stocked=FieldTeaching.command(p,b,new String[]{"教学","推演","3"});
                    t.assertTrue(stocked.contains("gtceu:lead_nugget=27") && !stocked.contains("待补")
                            && stock.getItem(6).getCount()==27,stocked);
                    System.out.println("TEACH214_TAG exact=gtceu:lead_nugget available=27 "+stocked);
                    var spare=b.workOrder.getCompound("机器3");
                    spare.putUUID("Issuer",UUID.randomUUID());
                    t.assertTrue(!tell(p,b,"推演").startsWith("推演 "),"Revoked alternative suggested");
                    spare.putUUID("Issuer",b.commander);
                    t.assertTrue(!FieldTeaching.command(p,b,new String[]{"教学","推演","0"}).startsWith("推演 "),"Zero demand accepted");
                    System.out.println("TEACH203_COMPOSE "+report);
                    System.out.println("TEACH204_TRANSFER "+variant);
                    // Teach a competing alloy route from a real batch, then
                    // vary only the stocks, without recording another course.
                    p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,sample.copy());
                    stock.setItem(4,item("minecraft:copper_ingot",3));
                    stock.setItem(5,item("gtceu:tin_dust",1));
                    var teaching=tell(p,b,"观察");
                    t.assertTrue(teaching.startsWith("从登记"),teaching);
                    open(p,ChestMenu.threeRows(33,bag,stock));
                    bag.setItem(1,stock.removeItem(4,3));
                    bag.setItem(2,stock.removeItem(5,1));
                    close(p);
                    machine(p,mill,34);
                    t.assertTrue(mill.importItems.insertItem(0,bag.removeItem(1,3),false).isEmpty()
                            && mill.importItems.insertItem(1,bag.removeItem(2,1),false).isEmpty(),"Dust alloy rejected");
                }).thenWaitUntil(()->t.assertTrue(mill.exportItems.getStackInSlot(0).getCount()==4,"Alternate alloy pending"))
                .thenExecute(()->{
                    bag.setItem(5,mill.exportItems.extractItem(0,64,false));
                    close(p);
                    open(p,ChestMenu.threeRows(35,bag,sink));
                    sink.setItem(2,bag.removeItem(5,4));
                    close(p);
                    var result=tell(p,b,"确认");
                    t.assertTrue(result.startsWith("已学会") && sink.countItem(sample.getItem())==8,result);
                }).thenWaitUntil(()->t.assertTrue(WitnessGT.idle(l,b,"机器2",mill),"Alloy machine busy"))
                .thenExecute(()->{
                    var bars=FieldTeaching.command(p,b,new String[]{"教学","推演","4"});
                    t.assertTrue(bars.contains("比较 ") && bars.contains("合计 2 批") && !bars.contains("待补")
                            && bars.contains("tin_ingot=1") && !bars.contains("tin_dust"),bars);
                    var saved=stock.removeItem(3,1);
                    var nuggets=stock.removeItem(1,9);
                    stock.setItem(5,item("gtceu:tin_dust",1));
                    var dust=FieldTeaching.command(p,b,new String[]{"教学","推演","4"});
                    t.assertTrue(dust.contains("比较 ") && dust.contains("合计 2 批") && !dust.contains("待补")
                            && dust.contains("tin_dust=1") && !dust.contains("tin_ingot") && stock.getItem(5).getCount()==1,dust);
                    stock.setItem(3,saved);
                    stock.setItem(4,item("minecraft:copper_ingot",4));
                    var mixed=FieldTeaching.command(p,b,new String[]{"教学","推演","8"});
                    var supplies=List.of(new FactoryTrace.Stock(stock.getItem(2),6),
                            new FactoryTrace.Stock(saved,1),new FactoryTrace.Stock(stock.getItem(5),1));
                    var choice=LessonPlan.advise(l,b,h,sample,8,2,supplies);
                    t.assertTrue(mixed.contains("分批换料") && mixed.contains("合计 2 批") && !mixed.contains("待补")
                            && mixed.contains("tin_dust=1") && mixed.contains("tin_ingot=1")
                            && mixed.contains("copper_ingot=6") && choice.methods().size()==2 && choice.runs()==2
                            && LessonPlan.advise(l,b,h,sample,8,1,supplies).runs()==0 && stock.getItem(3).getCount()==1,mixed);
                    System.out.println("TEACH224_MIX alternatives=2 limit=checked "+mixed);
                    stock.setItem(1,nuggets);
                    System.out.println("TEACH213_BRANCH "+bars+" | "+dust);
                    h.discard();
                    release.run();
                }).thenSucceed();
    }

    private static void topUp(GameTestHelper t,HandEntity h,BandData.Band b,ServerPlayer p,
                              SimpleTieredMachine press,SimpleTieredMachine mill,Container stock,Container sink,
                              boolean tooMuch,Runnable release) {
        var bag=p.getInventory();
        stock.setItem(0,item("gtceu:copper_nugget",55));
        stock.setItem(1,item("gtceu:tin_nugget",18));
        String first=tell(p,b,"观察");
        t.assertTrue(first.startsWith("从登记"),first);
        open(p,ChestMenu.threeRows(61,bag,stock));
        bag.setItem(1,stock.removeItem(0,46));
        bag.setItem(2,stock.removeItem(1,18));
        close(p);
        machine(p,press,62);
        t.assertTrue(press.importItems.insertItem(0,bag.removeItem(1,46),false).isEmpty(),"Feed refused");
        var seq=t.startSequence().thenWaitUntil(()->t.assertTrue(press.exportItems.getStackInSlot(0).getCount()==5
                        && !press.getRecipeLogic().isWorking() && press.getRecipeLogic().getProgress()==0,"First five batches pending"))
                .thenExecute(()->{
                    bag.setItem(1,press.exportItems.extractItem(0,5,false));
                    close(p);
                    var status=tell(p,b,"预览");
                    t.assertTrue(status.contains("已核对 5 道") && status.contains("gtceu:copper_nugget=8")
                            && press.importItems.getStackInSlot(0).getCount()==1,status);
                    open(p,ChestMenu.threeRows(63,bag,stock));
                    bag.setItem(3,stock.removeItem(0,tooMuch?9:8));
                    close(p);
                });
        if (tooMuch) {
            seq.thenExecute(()->{
                var refusal=tell(p,b,"确认");
                t.assertTrue(refusal.contains("补足下一批缺口") && !h.getPersistentData().contains(ObservedLine.KEY)
                        && press.importItems.getStackInSlot(0).getCount()==1 && bag.getItem(3).getCount()==9
                        && bag.getItem(1).getCount()==5 && sink.isEmpty(),refusal);
                System.out.println("TEACH283_OVERDRAW expected=8 taken=9 original=1 noCredit=true");
                tell(p,b,"取消");
                h.discard();
                release.run();
            }).thenSucceed();
            return;
        }
        seq.thenExecute(()->{
                    var status=tell(p,b,"预览");
                    t.assertTrue(status.contains("已取齐"),status);
                    machine(p,press,64);
                    t.assertTrue(press.importItems.insertItem(0,bag.removeItem(3,8),false).isEmpty(),"Top-up refused");
                }).thenWaitUntil(()->t.assertTrue(press.exportItems.getStackInSlot(0).getCount()==1,"Sixth batch pending"))
                .thenExecute(()->{
                    var extra=press.exportItems.extractItem(0,1,false);
                    t.assertTrue(extra.is(bag.getItem(1).getItem()),"Wrong last ingot");
                    bag.getItem(1).grow(extra.getCount());
                    t.assertTrue(press.importItems.insertItem(0,bag.removeItem(2,18),false).isEmpty(),"Tin refused");
                }).thenWaitUntil(()->t.assertTrue(press.exportItems.getStackInSlot(0).getCount()==2,"Tin batches pending"))
                .thenExecute(()->{
                    bag.setItem(2,press.exportItems.extractItem(0,2,false));
                    close(p);
                    String saved=tell(p,b,"暂存");
                    t.assertTrue(saved.startsWith("已暂存"),saved);
                    var draft=h.getPersistentData().getCompound(ObservedLine.DRAFT).copy();
                    t.assertTrue(draft.getInt("FeedCorrections")==1 && draft.getList("Events",10).size()==10,"Missing top-up receipt");
                    h.getPersistentData().put(ObservedLine.DRAFT,draft);
                    var resumed=tell(p,b,"续学");
                    t.assertTrue(resumed.contains("已核对 8 道"),resumed);
                    machine(p,mill,65);
                    t.assertTrue(mill.importItems.insertItem(0,bag.removeItem(1,6),false).isEmpty()
                            && mill.importItems.insertItem(1,bag.removeItem(2,2),false).isEmpty(),"Join refused");
                }).thenWaitUntil(()->t.assertTrue(mill.exportItems.getStackInSlot(0).getCount()==8,"Two joins pending"))
                .thenExecute(()->{
                    bag.setItem(1,mill.exportItems.extractItem(0,8,false));
                    close(p);
                    open(p,ChestMenu.threeRows(66,bag,sink));
                    sink.setItem(0,bag.removeItem(1,8));
                    close(p);
                    var learned=tell(p,b,"确认");
                    var course=h.getPersistentData().getList(ObservedLine.KEY,10).getCompound(0);
                    t.assertTrue(learned.startsWith("已学会") && learned.contains("补料续做 1 次")
                            && course.getList("Operations",10).size()==10 && course.getInt("Trips")==2
                            && course.getCompound("Sources").getInt("gtceu:copper_nugget")==54
                            && course.getCompound("Sources").getInt("gtceu:tin_nugget")==18 && stock.getItem(0).getCount()==1
                            && sink.countItem(p.getMainHandItem().getItem())==8 && ObservedLine.valid(t.getLevel(),b,h,course.copy()),learned);
                    stock.setItem(0,item("gtceu:copper_nugget",54));
                    stock.setItem(1,item("gtceu:tin_nugget",18));
                    var eight=new String[]{"教学","推演","8"};
                    var full=FieldTeaching.command(p,b,eight);
                    t.assertTrue(full.contains("合计 10 批") && full.contains("跳过补料") && !full.contains("待补"),full);
                    var reserve=stock.removeItem(0,11);
                    var shortage=FieldTeaching.command(p,b,eight);
                    t.assertTrue(shortage.contains("现有料够 4 整批") && shortage.contains("接下一批只需补 {gtceu:copper_nugget=2}")
                            && shortage.contains("gtceu:copper_nugget=11") && stock.getItem(0).getCount()==43,shortage);
                    stock.getItem(0).grow(reserve.getCount());
                    stock.setItem(2,item("minecraft:copper_ingot",2));
                    stock.setItem(3,item("gtceu:tin_ingot",1));
                    var partial=FieldTeaching.command(p,b,eight);
                    t.assertTrue(partial.contains("合计 7 批") && partial.contains("跳过对应加工")
                            && partial.contains("copper_nugget=36") && partial.contains("tin_nugget=9")
                            && !partial.contains("待补") && stock.getItem(0).getCount()==54,partial);
                    System.out.println("TEACH283_TOPUP witnessed=10 copper=54 tin=18 parked=1 added=8 delivered=8 replay=10 partial=7");
                    h.discard();
                    release.run();
                }).thenSucceed();
    }

    // The same compressor made both feeder ingredients. Only tin changes
    // to zinc. The original receipt remains bound to both original recipes.
    private static void retool(GameTestHelper t,BlockPos at,HandEntity h,BandData.Band b,ServerPlayer p,
                               SimpleTieredMachine press,SimpleTieredMachine furnace,Container stock,Container sink,Runnable release) {
        var level=t.getLevel();
        var bag=p.getInventory();
        var brass=item("gtceu:brass_ingot",1);
        stock.setItem(0,item("gtceu:copper_nugget",27));
        stock.setItem(1,item("gtceu:tin_nugget",9));
        var start=tell(p,b,"观察");
        t.assertTrue(start.startsWith("从登记"),start);
        open(p,ChestMenu.threeRows(80,bag,stock));
        bag.setItem(1,stock.removeItem(0,27));
        bag.setItem(2,stock.removeItem(1,9));
        close(p);
        machine(p,press,81);
        t.assertTrue(press.importItems.insertItem(0,bag.removeItem(1,27),false).isEmpty(),"Copper rejected");
        t.startSequence().thenWaitUntil(()->t.assertTrue(press.exportItems.getStackInSlot(0).getCount()==3,"Copper pending"))
                .thenExecute(()->{
                    bag.setItem(1,press.exportItems.extractItem(0,3,false));
                    t.assertTrue(press.importItems.insertItem(0,bag.removeItem(2,9),false).isEmpty(),"Tin rejected");
                }).thenWaitUntil(()->t.assertTrue(press.exportItems.getStackInSlot(0).getCount()==1,"Tin pending"))
                .thenExecute(()->{
                    bag.setItem(2,press.exportItems.extractItem(0,1,false));
                    close(p);
                    machine(p,furnace,82);
                    t.assertTrue(furnace.importItems.insertItem(0,bag.removeItem(1,3),false).isEmpty()
                            && furnace.importItems.insertItem(1,bag.removeItem(2,1),false).isEmpty(),"Alloy rejected");
                }).thenWaitUntil(()->t.assertTrue(furnace.exportItems.getStackInSlot(0).getCount()==4,"Bronze pending"))
                .thenExecute(()->{
                    bag.setItem(1,furnace.exportItems.extractItem(0,4,false));
                    close(p);
                    open(p,ChestMenu.threeRows(83,bag,sink));
                    sink.setItem(0,bag.removeItem(1,4));
                    close(p);
                    var note=tell(p,b,"确认");
                    t.assertTrue(note.startsWith("已学会") && stock.isEmpty() && sink.countItem(p.getMainHandItem().getItem())==4,note);
                    var lessons=h.getPersistentData().getList(ObservedLine.KEY,10);
                    var original=lessons.getCompound(0).copy();
                    for (var key:List.of("机器","机器2")) {
                        boolean first=key.equals("机器");
                        var pos=first?at.south(2).east(2):at.south(2).west(2);
                        level.setBlockAndUpdate(pos,first?press(2):alloy(2));
                        CrewOrders.bind(b.workOrder,key,level,pos,Direction.UP);
                        b.workOrder.getCompound(key).putUUID("Issuer",b.commander);
                        var m=(SimpleTieredMachine)MetaMachine.getMachine(level,pos);
                        m.energyContainer.setEnergyStored(m.energyContainer.getEnergyCapacity());
                    }
                    p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,brass);
                    var convert=new String[]{"教学","迁移","gtceu:bronze_ingot"};
                    var mark=b.workOrder.getCompound("机器2");
                    mark.putInt("Face",Direction.DOWN.get3DDataValue());
                    t.assertTrue(!FieldTeaching.command(p,b,convert).startsWith("已迁移") && original.equals(lessons.getCompound(0)),
                            "Changed interface accepted");
                    mark.putInt("Face",Direction.UP.get3DDataValue());
                    var msg=FieldTeaching.command(p,b,convert);
                    var changed=lessons.getCompound(0);
                    var steps=LessonVariant.methods(changed);
                    t.assertTrue(msg.contains("换型推演") && steps.size()==3
                            && steps.getCompound(2).getCompound("Debit").size()==2
                            && original.getList("Operations",10).equals(changed.getList("Operations",10)),msg);
                    var wrong=changed.copy();
                    LessonVariant.methods(wrong).getCompound(2).getCompound("Debit").putInt("gtceu:zinc_ingot",2);
                    t.assertTrue(!LessonVariant.valid(wrong),"Changed ratio accepted");
                    stock.setItem(0,item("gtceu:copper_nugget",27));
                    stock.setItem(1,item("gtceu:zinc_nugget",9));
                    var plan=FieldTeaching.command(p,b,new String[]{"教学","推演","4"});
                    t.assertTrue(plan.contains("合计 5 批") && !plan.contains("待补")
                            && plan.contains("zinc_nugget=9") && plan.contains("copper_nugget=27"),plan);
                    press.setOwnerUUID(UUID.randomUUID());
                    t.assertTrue(!tell(p,b,"推演").startsWith("推演 "),"Foreign source accepted");
                    press.setOwnerUUID(b.commander);
                    h.moveTo(at.south(),180,0);
                    h.setHealth(h.getMaxHealth());
                    h.setNoAi(false);
                    level.setDayTime(2000);
                    issue(level,b,h,brass);
                    var job=b.workOrder.getCompound("Job");
                    job.putInt("Count",4);
                    job.putInt("Batches",5);
                    System.out.println("TEACH265_ALLOY revoked=blocked ratio=blocked face=blocked "+plan);
                }).thenWaitUntil(()->{
                    var job=b.workOrder.getCompound("Job");
                    t.assertTrue(job.hasUUID("Id") && !job.getBoolean("Active"),"Alloy order pending "+job);
                }).thenExecute(()->{
                    var job=b.workOrder.getCompound("Job");
                    t.assertTrue(job.getInt("Cycles")==5 && sink.countItem(brass.getItem())==4
                            && sink.countItem(item("gtceu:bronze_ingot",1).getItem())==4 && stock.isEmpty()
                            && h.jobs.freight.isEmpty() && h.getPersistentData().getList(ObservedLine.KEY,10)
                            .getCompound(0).getString("LastUse").contains("已核实"),"Alloy balance "+job);
                    System.out.println("TEACH265_ORDER copperNuggets=27 zincNuggets=9 brass=4 runs=5");
                    h.discard();
                    release.run();
                }).thenSucceed();
    }

    private static void toolsAndSide(GameTestHelper t,HandEntity h,BandData.Band b,ServerPlayer p,
                                     SimpleTieredMachine extruder,SimpleTieredMachine lathe,
                                     Container stock,Container sink,boolean repeat,Runnable release) {
        var l=t.getLevel();
        var bag=p.getInventory();
        var wire=item("gtceu:copper_single_wire",1);
        var die=item("gtceu:wire_extruder_mold",1);
        var lens=item("gtceu:diamond_lens",1);
        var plate=item("gtceu:diamond_plate",1);
        t.assertTrue(!die.isEmpty() && !lens.isEmpty() && !plate.isEmpty(),"Missing GT tooling or lens stock");
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,wire.copy());
        stock.setItem(0,new ItemStack(Items.COPPER_INGOT,2));
        stock.setItem(1,die.copy());
        var start=tell(p,b,"观察");
        t.assertTrue(start.contains("原料"),start);
        open(p,ChestMenu.threeRows(50,bag,stock));
        bag.setItem(1,stock.removeItem(0,2));
        bag.setItem(2,stock.removeItem(1,1));
        close(p);
        machine(p,extruder,51);
        var feed=tell(p,b,"预览");
        t.assertTrue(feed.contains("等待投料"),feed);
        t.assertTrue(extruder.importItems.insertItem(1,bag.removeItem(2,1),false).isEmpty()
                && extruder.importItems.insertItem(0,bag.removeItem(1,2),false).isEmpty(),"Mold or copper rejected");
        var sequence=t.startSequence().thenWaitUntil(()->t.assertTrue(extruder.exportItems.getStackInSlot(0).getCount()==4,
                        "Extruder did not finish two cycles"))
                .thenExecute(()->{
                    var result=tell(p,b,"预览");
                    t.assertTrue(result.contains("已核对 2 道"),result);
                    bag.setItem(3,extruder.exportItems.extractItem(0,4,false));
                    // The teacher is in the open machine UI. GT's external
                    // input capability correctly forbids pulling the die out.
                    for (int slot=0;slot<extruder.importItems.getSlots();slot++) {
                        if (extruder.importItems.getStackInSlot(slot).is(die.getItem()))
                            bag.setItem(2,extruder.importItems.extractItemInternal(slot,1,false));
                    }
                    t.assertTrue(bag.getItem(2).is(die.getItem()) && bag.getItem(3).is(wire.getItem()),
                            "Missing mold or wire after extraction "+result);
                    close(p);
                    var closed=tell(p,b,"预览");
                    var draft=tell(p,b,"暂存");
                    t.assertTrue(draft.startsWith("已暂存"),closed+" / "+draft);
                    var resumed=tell(p,b,"续学");
                    t.assertTrue(resumed.contains("已核对 2 道"),resumed);
                    open(p,ChestMenu.threeRows(52,bag,sink));
                    sink.setItem(0,bag.removeItem(3,4));
                    close(p);
                    var early=tell(p,b,"确认");
                    t.assertTrue(early.contains("wire_extruder_mold=1") && !h.getPersistentData().contains(ObservedLine.KEY),early);
                    open(p,ChestMenu.threeRows(53,bag,stock));
                    stock.setItem(1,bag.removeItem(2,1));
                    close(p);
                    var note=tell(p,b,"确认");
                    t.assertTrue(note.startsWith("已学会") && note.contains("反复使用后退回")
                            && sink.countItem(wire.getItem())==4 && stock.countItem(die.getItem())==1,note);
                }).thenWaitUntil(()->t.assertTrue(WitnessGT.idle(l,b,"机器",extruder),"Extruder not idle"))
                .thenExecute(()->{
                    stock.setItem(0,new ItemStack(Items.COPPER_INGOT,3));
                    var plan=FieldTeaching.command(p,b,new String[]{"教学","推演","6"});
                    t.assertTrue(plan.contains("合计 3 批") && plan.contains("wire_extruder_mold=1")
                            && !plan.contains("待补") && plan.contains("按票核对退库")
                            && LessonPlan.advise(l,b,h,wire,6,3,List.of(new FactoryTrace.Stock(die,1),
                            new FactoryTrace.Stock(stock.getItem(0),3))).runs()==3,plan);
                    var removed=stock.removeItem(1,1);
                    var missing=FieldTeaching.command(p,b,new String[]{"教学","推演","6"});
                    t.assertTrue(missing.contains("待补或另行加工 {gtceu:wire_extruder_mold=1}"),missing);
                    stock.setItem(1,removed);
                    p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,lens.copy());
                    stock.setItem(2,plate.copy());
                    tell(p,b,"观察");
                    open(p,ChestMenu.threeRows(54,bag,stock));
                    bag.setItem(1,stock.removeItem(2,1));
                    close(p);
                    machine(p,lathe,55);
                    t.assertTrue(lathe.importItems.insertItem(0,bag.removeItem(1,1),false).isEmpty(),"Plate rejected");
                }).thenWaitUntil(()->t.assertTrue(!lathe.exportItems.getStackInSlot(1).isEmpty(),"Lens or dust absent"))
                .thenExecute(()->{
                    for (int i=0;i<2;i++) {
                        var result=lathe.exportItems.extractItem(i,64,false);
                        bag.setItem(result.is(lens.getItem())?1:2,result);
                    }
                    close(p);
                    open(p,ChestMenu.threeRows(56,bag,sink));
                    sink.setItem(1,bag.removeItem(1,1));
                    sink.setItem(2,bag.removeItem(2,64));
                    close(p);
                    String pending=tell(p,b,"确认");
                    t.assertTrue(pending.contains("误放") && pending.contains("diamond_dust"),pending);
                    open(p,ChestMenu.threeRows(57,bag,sink));
                    bag.setItem(2,sink.removeItem(2,64));
                    close(p);
                    t.assertTrue(tell(p,b,"预览").contains("已交 1") && sink.countItem(lens.getItem())==1,"Lost partial receipt");
                    open(p,ChestMenu.threeRows(58,bag,stock));
                    stock.setItem(3,bag.removeItem(2,64));
                    close(p);
                    var shown=tell(p,b,"确认");
                    var notes=h.getPersistentData().getList(ObservedLine.KEY,10);
                    t.assertTrue(shown.contains("副产退回") && shown.contains("纠正误放 1 次") && notes.size()==2
                            && stock.getItem(3).getCount()==1 && sink.countItem(lens.getItem())==1,shown);
                    var proof=notes.getCompound(1);
                    t.assertTrue(ObservedLine.valid(l,b,h,proof),"Missing receipt "+proof);
                    var wrong=proof.copy();
                    wrong.remove("ReturnedSide");
                    wrong.getList("Operations",10).getCompound(0).remove("Byproducts");
                    t.assertTrue(!ObservedLine.valid(l,b,h,wrong),"Ignored GT side output");
                }).thenWaitUntil(()->t.assertTrue(WitnessGT.idle(l,b,"机器2",lathe),"Lathe not idle"))
                .thenExecute(()->{
                    stock.setItem(2,plate.copyWithCount(2));
                    var plan=FieldTeaching.command(p,b,new String[]{"教学","推演","2"});
                    t.assertTrue(plan.contains("另收副产物退库") && plan.contains("diamond_dust=2")
                            && !plan.contains("待补") && stock.getItem(2).getCount()==2,plan);
                    System.out.println("TEACH253 mold=1 copper=2 wire=4 withheld=blocked tamper=blocked "+plan);
                });
        if (repeat) {
            var dust=item("gtceu:small_diamond_dust",1);
            var logic=extruder.getRecipeLogic();
            var receipt=new UUID[1];
            sequence.thenExecute(()->{
                var quote=quote(l,b,h,wire,stock.getItem(0));
                t.assertTrue(!quote.contains("按票借还") && stock.countItem(die.getItem())==1,"Quoted absent tool "+quote);
                h.moveTo(extruder.getPos().east().south(),180,0);
                h.setHealth(h.getMaxHealth());
                h.setNoAi(false);
                l.setDayTime(2000);
                issue(l,b,h,wire);
                b.workOrder.getCompound("Job").putInt("Count",8); // four previously delivered, four still owed
            }).thenWaitUntil(()->{
                var job=b.workOrder.getCompound("Job");
                var lot=job.getCompound("Industrial").getCompound("Lot");
                t.assertTrue(lot.hasUUID("Ticket") && logic.getProgress()>0,"Awaiting paid tool batch "+job);
            }).thenExecute(()->{
                logic.setWorkingEnabled(false);
                var lot=b.workOrder.getCompound("Job").getCompound("Industrial").getCompound("Lot");
                receipt[0]=lot.getUUID("Ticket");
                var port=IndustryPort.open(new CrewOrder(l,h,b),"机器");
                var paid=CycleReceipt.read(port);
                var changed=lot.copy();
                changed.getCompound("Taught").getCompound("Retained").putInt("gtceu:wire_extruder_mold",2);
                t.assertTrue(FactoryReconcile.paid(lot,paid) && !FactoryReconcile.paid(changed,paid),"Loan tampering undetected");
                t.assertTrue(LessonReturns.retained(lot)==1 && lot.getInt("Debited")==1
                        && stock.countItem(die.getItem())==0,"Incorrect paid tool bill "+lot);
                var saved=BandData.load(BandData.get(l).save(new net.minecraft.nbt.CompoundTag())).owned(b.commander);
                b.workOrder.put("Job",saved.workOrder.getCompound("Job"));
                var freight=new net.minecraft.nbt.CompoundTag();
                h.jobs.save(freight);
                h.jobs.load(freight);
            }).thenExecuteAfter(12,()->{
                var lot=b.workOrder.getCompound("Job").getCompound("Industrial").getCompound("Lot");
                t.assertTrue(lot.hasUUID("Ticket") && receipt[0].equals(lot.getUUID("Ticket"))
                        && !lot.getBoolean("BalanceConflict") && stock.countItem(die.getItem())==0,"Lost loan "+lot);
                logic.setWorkingEnabled(true);
            }).thenWaitUntil(()->{
                var job=b.workOrder.getCompound("Job");
                t.assertTrue(!job.getBoolean("Active"),"Awaiting wire "+job);
            }).thenExecute(()->{
                var job=b.workOrder.getCompound("Job");
                t.assertTrue(job.getInt("Cycles")==2 && sink.countItem(wire.getItem())==8
                        && stock.countItem(die.getItem())==1 && stock.countItem(Items.COPPER_INGOT)==1
                        && WitnessGT.empty(extruder) && WitnessGT.unclaimed(l,extruder.getPos()) && h.jobs.freight.isEmpty()
                        && job.getString("BatchEvidence").contains("同票取回工具 1 件"),"Lost or duplicated tool "+job);
                issue(l,b,h,lens);
                b.workOrder.getCompound("Job").putInt("Count",3);
            }).thenWaitUntil(()->{
                var job=b.workOrder.getCompound("Job");
                t.assertTrue(!job.getBoolean("Active"),"Awaiting lens "+job);
            }).thenExecute(()->{
                var job=b.workOrder.getCompound("Job");
                t.assertTrue(job.getInt("Cycles")==2 && sink.countItem(lens.getItem())==3
                        && stock.countItem(plate.getItem())==0 && stock.countItem(dust.getItem())==3
                        && job.getString("BatchEvidence").contains("diamond_dust")
                        && WitnessGT.empty(lathe) && WitnessGT.unclaimed(l,lathe.getPos()) && h.jobs.freight.isEmpty(),
                        "Side output did not reconcile "+job);
                System.out.println("TEACH264_RETURNS loan=1 reload=1 wire=4 lens=2 dust=2 bags=0");
            });
        }
        sequence.thenExecute(()->{h.discard(); release.run();}).thenSucceed();
    }

    // The two courses have no shared stock or receipt. Only the worker's
    // order connects the press and wiremill, on different tiers and metal.
    private static void order(GameTestHelper t,BlockPos at,HandEntity h,BandData.Band b,ServerPlayer p,
                              SimpleTieredMachine press,SimpleTieredMachine mill,Container stock,Container sink,Runnable release) {
        var l=t.getLevel();
        var bag=p.getInventory();
        var copper=item("minecraft:copper_ingot",1);
        var wire=item("gtceu:copper_single_wire",1);
        var gold=item("gtceu:gold_single_wire",1);
        var a=at.west(2).south(2);
        var z=at.east(2).south(2);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,copper);
        stock.setItem(0,item("gtceu:copper_nugget",9));
        stock.setItem(1,copper.copy());
        circuit(mill,1);
        var start=tell(p,b,"观察");
        t.assertTrue(start.startsWith("从登记"),start);
        open(p,ChestMenu.threeRows(50,bag,stock));
        bag.setItem(1,stock.removeItem(0,9));
        close(p);
        machine(p,press,51);
        t.assertTrue(press.importItems.insertItem(0,bag.removeItem(1,9),false).isEmpty(),"Press feed rejected");
        t.startSequence().thenWaitUntil(()->t.assertTrue(press.exportItems.getStackInSlot(0).getCount()==1,"Compressing copper"))
                .thenExecute(()->{
                    bag.setItem(1,press.exportItems.extractItem(0,1,false));
                    close(p);
                    open(p,ChestMenu.threeRows(52,bag,sink));
                    sink.setItem(0,bag.removeItem(1,1));
                    close(p);
                    var learned=tell(p,b,"确认");
                    t.assertTrue(learned.startsWith("已学会") && sink.countItem(copper.getItem())==1,learned);
                    p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,wire);
                    var second=tell(p,b,"观察");
                    t.assertTrue(second.startsWith("从登记"),second);
                    open(p,ChestMenu.threeRows(53,bag,stock));
                    bag.setItem(1,stock.removeItem(1,1));
                    close(p);
                    machine(p,mill,54);
                    t.assertTrue(mill.importItems.insertItem(0,bag.removeItem(1,1),false).isEmpty(),"Wire feed rejected");
                }).thenWaitUntil(()->t.assertTrue(mill.exportItems.getStackInSlot(0).getCount()==2,"Drawing copper"))
                .thenExecute(()->{
                    bag.setItem(1,mill.exportItems.extractItem(0,2,false));
                    close(p);
                    open(p,ChestMenu.threeRows(55,bag,sink));
                    sink.setItem(1,bag.removeItem(1,2));
                    close(p);
                    var learned=tell(p,b,"确认");
                    t.assertTrue(learned.startsWith("已学会") && ObservedLine.verified(l,h,b).size()==2
                            && stock.isEmpty() && sink.countItem(wire.getItem())==2,learned);
                }).thenWaitUntil(()->t.assertTrue(WitnessGT.idle(l,b,"机器2",mill),"Waiting for first line"))
                .thenExecute(()->{
                    press.getRecipeLogic().setWorkingEnabled(false);
                    mill.getRecipeLogic().setWorkingEnabled(false);
                    l.setBlockAndUpdate(a,press(2));
                    l.setBlockAndUpdate(z,wiremill(2));
                    for (String key:List.of("机器3","机器4")) {
                        var pos=key.equals("机器3")?a:z;
                        CrewOrders.bind(b.workOrder,key,l,pos,Direction.UP);
                        b.workOrder.getCompound(key).putUUID("Issuer",b.commander);
                        var machine=(SimpleTieredMachine)MetaMachine.getMachine(l,pos);
                        if (pos.equals(z)) circuit(machine,1);
                        machine.energyContainer.setEnergyStored(machine.energyContainer.getEnergyCapacity());
                    }
                    p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,gold);
                    stock.setItem(0,item("minecraft:gold_nugget",9));
                    var supplies=List.of(new FactoryTrace.Stock(stock.getItem(0),9));
                    var mark=b.workOrder.getCompound("机器3");
                    mark.putUUID("Issuer",UUID.randomUUID());
                    t.assertTrue(LessonPlan.advise(l,b,h,gold,2,2,supplies).runs()==0,"Foreign alternative selected");
                    mark.putUUID("Issuer",b.commander);
                    var quote=FieldTeaching.command(p,b,new String[]{"教学","推演","2"});
                    t.assertTrue(quote.contains("依据 2 次示范") && quote.contains("合计 2 批") && !quote.contains("待补")
                            && quote.contains("类推 换机 机器3") && quote.contains("类推 换机 机器4")
                            && LessonPlan.advise(l,b,h,gold,2,2,supplies).methods().size()==2
                            && stock.getItem(0).getCount()==9 && sink.countItem(gold.getItem())==0,quote);
                    h.moveTo(at.south(),180,0);
                    h.setHealth(h.getMaxHealth());
                    h.setNoAi(false);
                    issue(l,b,h,gold);
                    t.assertTrue(b.workOrder.getCompound("Job").getBoolean("Active"),"Order not accepted");
                    System.out.println("TEACH225_PLAN revoked=blocked "+quote);
                }).thenWaitUntil(()->{
                    var job=b.workOrder.getCompound("Job");
                    t.assertTrue(!job.getBoolean("Active"),"Order pending "+job);
                }).thenExecute(()->{
                    var job=b.workOrder.getCompound("Job");
                    var lessons=h.getPersistentData().getList(ObservedLine.KEY,10);
                    String first=lessons.getCompound(0).getString("LastUse"),second=lessons.getCompound(1).getString("LastUse");
                    t.assertTrue(job.getInt("Cycles")==2 && stock.isEmpty() && sink.countItem(gold.getItem())==2
                            && sink.countItem(copper.getItem())==1 && sink.countItem(wire.getItem())==2
                            && WitnessGT.unclaimed(l,a) && WitnessGT.unclaimed(l,z)
                            && WitnessGT.empty(WitnessGT.machine(l,b,"机器3")) && WitnessGT.empty(WitnessGT.machine(l,b,"机器4"))
                            && first.contains("机器3") && second.contains("机器4") && first.contains("已核实") && second.contains("已核实"),
                            first+" / "+second+" "+job);
                    System.out.println("TEACH225_ORDER lessons=2 tier=MV goldNuggets=9 goldWires=2 cycles=2 "+first+" / "+second);
                    h.discard();
                    release.run();
                }).thenSucceed();
    }

    // Two stacks of nuggets, ten real compressions and ten wire draws.
    // The teacher takes old output in a separate visit, adjusts a circuit in
    // the working menu, pauses between machines, then delivers only new wire.
    private static void wire(GameTestHelper t,BlockPos at,HandEntity h,BandData.Band b,ServerPlayer p,
                             SimpleTieredMachine press,SimpleTieredMachine mill,Container stock,Container sink,Runnable release) {
        var l=t.getLevel();
        // Keep a temporary ticking ticket during production so the second
        // world's entity index has time to populate, even on a cold save.
        var destination=l.getServer().getLevel(net.minecraft.world.level.Level.END);
        t.assertTrue(destination!=null,"Need second test world");
        // Keep each lesson in its own section, including on the destination side.
        // Existing teams at old test sites must continue to exclude other crews.
        var site=at.atY(220);
        var chunk=new ChunkPos(site);
        destination.getChunkSource().addRegionTicket(TRANSFER,chunk,3,chunk);
        destination.getChunkAt(site);
        var bag=p.getInventory();
        var sample=item("gtceu:copper_single_wire",1);
        p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,sample);
        stock.setItem(0,item("gtceu:copper_nugget",54));
        stock.setItem(1,item("gtceu:copper_nugget",36));
        circuit(mill,2);
        mill.exportItems.setStackInSlot(0,item("minecraft:iron_nugget",1));
        tell(p,b,"观察");
        machine(p,mill,40);
        t.assertTrue(tell(p,b,"预览").contains("旧货"),"Missed obstructed output");
        var lost=mill.exportItems.extractItem(0,1,false);
        close(p);
        t.assertTrue(tell(p,b,"确认").contains("旧货必须"),"External extraction credited to teacher");
        tell(p,b,"取消");
        mill.exportItems.setStackInSlot(0,lost);
        tell(p,b,"观察");
        machine(p,mill,41);
        bag.setItem(7,mill.exportItems.extractItem(0,1,false));
        close(p);
        open(p,ChestMenu.threeRows(42,bag,stock));
        bag.setItem(1,stock.removeItem(0,54));
        bag.setItem(2,stock.removeItem(1,36));
        close(p);
        var seq=t.startSequence();
        for (int i=1;i<=2;i++) {
            int slot=i,amount=i==1?6:4;
            seq.thenWaitUntil(()->t.assertTrue(WitnessGT.idle(l,b,"机器",press),"Press occupied"))
                    .thenExecute(()->{
                        machine(p,press,42+slot);
                        t.assertTrue(press.importItems.insertItem(0,bag.removeItem(slot,amount*9),false).isEmpty(),"Copper rejected");
                    }).thenWaitUntil(()->t.assertTrue(press.exportItems.getStackInSlot(0).getCount()==amount,"Press batch "+slot))
                    .thenExecute(()->{
                        var copper=press.exportItems.extractItem(0,amount,false);
                        t.assertTrue(copper.is(net.minecraft.world.item.Items.COPPER_INGOT),"Wrong copper output");
                        if (slot==1) bag.setItem(3,copper);
                        else bag.getItem(3).grow(copper.getCount());
                        close(p);
                    });
        }
        seq.thenExecute(()->{
            var answer=tell(p,b,"暂存");
            t.assertTrue(answer.startsWith("已暂存"),answer);
            answer=tell(p,b,"续学");
            t.assertTrue(answer.contains("已核对 10 道"),answer);
            machine(p,mill,45);
            t.assertTrue(mill.importItems.insertItem(0,bag.removeItem(3,6),false).isEmpty(),"Wire feed rejected");
            circuit(mill,1);
        }).thenWaitUntil(()->t.assertTrue(mill.exportItems.getStackInSlot(0).getCount()==12,"First delivery pending"))
                .thenExecute(()->{
                    bag.setItem(4,mill.exportItems.extractItem(0,12,false));
                    close(p);
                    open(p,ChestMenu.threeRows(47,bag,sink));
                    sink.setItem(0,bag.removeItem(4,12));
                    close(p);
                    var early=tell(p,b,"确认");
                    t.assertTrue(early.contains("已交 12") && early.contains("copper_ingot=4")
                            && !h.getPersistentData().contains(ObservedLine.KEY),early);
                }).thenWaitUntil(()->t.assertTrue(WitnessGT.idle(l,b,"机器2",mill),"Wiremill occupied"))
                .thenExecute(()->{
                    machine(p,mill,48);
                    t.assertTrue(mill.importItems.insertItem(0,bag.removeItem(3,4),false).isEmpty(),"Second feed rejected");
                }).thenWaitUntil(()->t.assertTrue(mill.exportItems.getStackInSlot(0).getCount()==8,"Wire incomplete"))
                .thenExecute(()->{
                    bag.setItem(4,mill.exportItems.extractItem(0,8,false));
                    close(p);
                    var progress=tell(p,b,"预览");
                    t.assertTrue(progress.contains("已核对 20 道"),progress);
                    open(p,ChestMenu.threeRows(46,bag,sink));
                    sink.getItem(0).grow(bag.removeItem(4,8).getCount());
                    close(p);
                    String result=tell(p,b,"确认");
                    var proof=h.getPersistentData().getList(ObservedLine.KEY,10).getCompound(0);
                    t.assertTrue(result.contains("占用才清理") && result.contains("不符才调机") && result.contains("分 2 次交付")
                            && proof.getList("Operations",10).size()==20 && NpcRehearsal.balanced(proof.copy())
                            && proof.getCompound("Sources").size()==1 && proof.getCompound("Sources").getInt("gtceu:copper_nugget")==90
                            && bag.getItem(7).is(net.minecraft.world.item.Items.IRON_NUGGET)
                            && stock.isEmpty() && sink.countItem(sample.getItem())==20,result);
                    System.out.println("TEACH243_INCREMENTAL paid=12 remaining=4 delivered=20 stock=0");
                    System.out.println("TEACH213_GUARDS cycles=20 copper=90 wires=20 old=isolated stolen=blocked resumed=10 circuit=verified");
                }).thenWaitUntil(()->t.assertTrue(WitnessGT.idle(l,b,"机器2",mill),"Waiting for wiremill"))
                .thenExecute(()->{
                    stock.setItem(0,item("minecraft:copper_ingot",2));
                    var skip=FieldTeaching.command(p,b,new String[]{"教学","推演","4"});
                    t.assertTrue(skip.contains("合计 2 批") && skip.contains("跳过对应加工") && skip.contains("跳过调机")
                            && skip.contains("跳过清理") && !skip.contains("待补"),skip);
                    mill.exportItems.setStackInSlot(0,bag.removeItem(7,1));
                    var blocker=tell(p,b,"推演");
                    t.assertTrue(blocker.contains("输出占用") && !blocker.startsWith("推演 ")
                            && mill.exportItems.getStackInSlot(0).getCount()==1,blocker);
                    bag.setItem(7,mill.exportItems.extractItem(0,1,false));
                    circuit(mill,2);
                    t.assertTrue(!tell(p,b,"推演").startsWith("推演 "),"Stale circuit accepted");
                    circuit(mill,1);
                    l.setBlockAndUpdate(at.north(),wiremill(2));
                    var spare=(SimpleTieredMachine)MetaMachine.getMachine(l,at.north());
                    CrewOrders.bind(b.workOrder,"机器3",l,at.north(),Direction.UP);
                    b.workOrder.getCompound("机器3").putUUID("Issuer",b.commander);
                    circuit(spare,1);
                    spare.energyContainer.setEnergyStored(spare.energyContainer.getEnergyCapacity());
                    mill.energyContainer.setEnergyStored(0);
                    var gold=item("gtceu:gold_single_wire",1);
                    p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,gold);
                    stock.setItem(1,item("minecraft:gold_ingot",2));
                    var transfer=FieldTeaching.command(p,b,new String[]{"教学","推演","4"});
                    t.assertTrue(transfer.contains("类推 换机 机器3 2 批") && !transfer.contains("待补"),transfer);
                    var seen=List.of(new FactoryTrace.Stock(stock.getItem(1),2));
                    var advice=LessonPlan.advise(l,b,h,gold,4,2,seen);
                    var selected=quote(l,b,h,gold,stock.getItem(1));
                    t.assertTrue(advice.runs()==2 && selected.contains("机器3") && selected.contains("示范可接续")
                            && LessonPlan.advise(l,b,h,gold,4,1,seen).runs()==0
                            && LessonPlan.advise(l,b,h,gold,4,2,List.of(new FactoryTrace.Stock(stock.getItem(1),1))).runs()==0
                            && stock.getItem(1).getCount()==2 && sink.countItem(sample.getItem())==20,selected);
                    System.out.println("TEACH214_WIRE "+skip+" | "+transfer+" | "+selected);
                    // A moved warehouse and a higher-tier machine retain no
                    // stock. The old teacher must approve rebinding in person.
                    p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,sample.copy());
                    l.setBlockAndUpdate(at.west(3),Blocks.BARREL.defaultBlockState());
                    CrewOrders.bind(b.workOrder,"仓库",l,at.west(3),Direction.UP);
                    b.workOrder.getCompound("仓库").putUUID("Issuer",b.commander);
                    var mark=b.workOrder.getCompound("机器3").copy();
                    b.workOrder.remove("机器3");
                    b.workOrder.put("机器2",mark);
                    var original=h.getPersistentData().getList(ObservedLine.KEY,10).getCompound(0).copy();
                    t.assertTrue(!tell(p,b,"推演").startsWith("推演 "),"Automatic same-world transfer");
                    circuit(spare,2);
                    t.assertTrue(!tell(p,b,"迁移").startsWith("已迁移"),"Wrong replacement circuit");
                    circuit(spare,1);
                    mark.putInt("Face",Direction.DOWN.get3DDataValue());
                    t.assertTrue(!tell(p,b,"迁移").startsWith("已迁移")
                            && original.equals(h.getPersistentData().getList(ObservedLine.KEY,10).getCompound(0)),
                            "Reversed inlet accepted or original lesson lost");
                    mark.putInt("Face",Direction.UP.get3DDataValue());
                    var thicker=item("gtceu:copper_double_wire",1);
                    var convert=new String[]{"教学","迁移","gtceu:copper_single_wire"};
                    p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,thicker.copy());
                    t.assertTrue(!thicker.isEmpty() && !FieldTeaching.command(p,b,convert).startsWith("已迁移"),
                            "Original setting does not produce double wire");
                    circuit(spare,2);
                    spare.energyContainer.setEnergyStored(0);
                    t.assertTrue(!FieldTeaching.command(p,b,convert).startsWith("已迁移")
                            && original.equals(h.getPersistentData().getList(ObservedLine.KEY,10).getCompound(0)),
                            "Cold factory accepted or failed proposal overwrote the lesson");
                    spare.energyContainer.setEnergyStored(spare.energyContainer.getEnergyCapacity());
                    var swap=FieldTeaching.command(p,b,convert);
                    var variant=h.getPersistentData().getList(ObservedLine.KEY,10).getCompound(0);
                    var converted=LessonVariant.methods(variant);
                    var plan=FieldTeaching.command(p,b,new String[]{"教学","推演","2"});
                    t.assertTrue(swap.contains("换型推演") && converted.size()==2 && converted.getCompound(1).getInt("Amount")==1
                            && original.getList("Operations",10).equals(variant.getList("Operations",10))
                            && plan.contains("合计 4 批") && plan.contains("copper_nugget=18")
                            && ObservedLine.valid(l,b,h,variant.copy()) && WitnessGT.warehouse(l,b).isEmpty(),swap+" / "+plan);
                    var recipe=converted.getCompound(1).getString("Recipe");
                    mark.putUUID("Issuer",UUID.randomUUID());
                    t.assertTrue(ObservedLine.preference(h,b,"机器2",recipe)==0,"Foreign inlet accepted after conversion");
                    mark.putUUID("Issuer",b.commander);
                    circuit(spare,1);
                    t.assertTrue(!tell(p,b,"推演").startsWith("推演 "),"Replaced circuit still accepted");
                    circuit(spare,2);
                    t.assertTrue(ObservedLine.preference(h,b,"机器2",recipe)<0,"Verified conversion not usable");
                    ObservedLine.result(h,b,"机器2",recipe,false);
                    t.assertTrue(ObservedLine.preference(h,b,"机器2",recipe)==0
                            && !FieldTeaching.command(p,b,convert).startsWith("已迁移")
                            && !tell(p,b,"推演").startsWith("推演 "),"New failure forgotten by re-binding");
                    System.out.println("TEACH254_SPEC lowerPower=blocked revoked=blocked wrongCircuit=blocked counterexample=blocked "+plan);
                    circuit(spare,1);
                    p.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,sample.copy());
                    var moved=tell(p,b,"迁移");
                    var local=tell(p,b,"推演");
                    t.assertTrue(moved.startsWith("已迁移") && moved.contains("同维移址") && local.contains("copper_nugget=9")
                            && stock.getItem(0).getCount()==2 && stock.getItem(1).getCount()==2
                            && sink.countItem(sample.getItem())==20 && WitnessGT.warehouse(l,b).isEmpty(),moved+" / "+local);
                    System.out.println("TEACH244_SAME_WORLD circuit=blocked inlet=blocked tier=MV "+moved+" "+local);
                }).thenWaitUntil(()->t.assertTrue(destination.isPositionEntityTicking(site)
                        && destination.areEntitiesLoaded(chunk.toLong()),"Destination section not ticking, blocks="
                        +destination.hasChunkAt(site)+" entities="+destination.areEntitiesLoaded(chunk.toLong())))
                .thenExecute(()->{
                    try { relocate(t,h,b,mill,sample,destination,site); }
                    finally {
                        destination.getChunkSource().removeRegionTicket(TRANSFER,chunk,3,chunk);
                        release.run();
                    }
                }).thenSucceed();
    }

    // Restore the same worker's actual save in a second test world. The
    // overworld holds copper already, but the local warehouse starts empty.
    private static void relocate(GameTestHelper t,HandEntity h,BandData.Band b,SimpleTieredMachine original,ItemStack sample,
                                 net.minecraft.server.level.ServerLevel destination,BlockPos at) {
        var saved=h.saveWithoutId(new net.minecraft.nbt.CompoundTag());
        h.discard();
        var worker=(HandEntity)EntityType.VILLAGER.create(destination);
        var created=new ArrayList<BlockPos>();
        try {
            worker.load(saved);
            worker.syncBand(b,b.hands.get(worker.getUUID()));
            worker.moveTo(at.south(3),180,0);
            t.assertTrue(worker.getUUID().equals(h.getUUID()) && destination.addFreshEntity(worker),"Could not restore worker");
            t.assertTrue(destination.getEntity(worker.getUUID())==worker && b.hands.containsKey(worker.getUUID())
                    && b.workOrder.hasUUID("First") && b.workOrder.getUUID("First").equals(worker.getUUID())
                    && b.commander.equals(worker.commander()),"Restored worker is not the registered lead");
            var tutor=teacher(destination,b.commander);
            tutor.moveTo(at.south(2),180,0);
            tutor.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,sample.copy());
            int x=-2;
            for (String key:List.of("仓库","机器","机器2","交付箱")) {
                var pos=at.offset(x,0,0);
                t.assertTrue(destination.isEmptyBlock(pos),"Test site occupied");
                destination.setBlockAndUpdate(pos,x==-1?press(1):x==1?wiremill(1):Blocks.BARREL.defaultBlockState());
                created.add(pos);
                CrewOrders.bind(b.workOrder,key,destination,pos,Direction.UP);
                b.workOrder.getCompound(key).putUUID("Issuer",b.commander);
                if (Math.abs(x)==1) {
                    var mill=(SimpleTieredMachine)MetaMachine.getMachine(destination,pos);
                    mill.energyContainer.setEnergyStored(mill.energyContainer.getEnergyCapacity());
                    if (x==1) circuit(mill,1);
                }
                x+=x==-1?2:1;
            }
            t.assertTrue(!tell(tutor,b,"推演").startsWith("推演 "),"Automatic transfer across worlds");
            var mark=b.workOrder.getCompound("机器2");
            mark.putUUID("Issuer",UUID.randomUUID());
            t.assertTrue(!tell(tutor,b,"迁移").startsWith("已迁移"),"Foreign destination accepted");
            mark.putUUID("Issuer",b.commander);
            var status=tell(tutor,b,"迁移");
            t.assertTrue(status.startsWith("已迁移"),status);
            String route=tell(tutor,b,"推演");
            t.assertTrue(route.contains("待补") && route.contains("copper_nugget=9"),route);
            original.setOwnerUUID(UUID.randomUUID());
            t.assertTrue(!tell(tutor,b,"推演").startsWith("推演 "),"Remote revocation ignored");
            System.out.println("TEACH214_WORLD restored=true foreign=blocked originRevoke=blocked "+status+" "+route);
        } finally {
            worker.discard();
            for (var pos:created) destination.removeBlock(pos,false);
        }
    }

    // Verify the continuation score separately from the physical collection
    // hooks. Convert actual second-lesson input and yield to the loader's keys.
    private static void verifyReceipts(GameTestHelper t,HandEntity h,BandData.Band b) {
        var l=t.getLevel();
        var courses=h.getPersistentData().getList(ObservedLine.KEY,10);
        var join=courses.getCompound(0).getList("Operations",10).getCompound(4);
        var tin=courses.getCompound(1).getList("Operations",10).getCompound(0);
        var planned=new net.minecraft.nbt.CompoundTag();
        var debit=new net.minecraft.nbt.CompoundTag();
        var key=WitnessGT.material(l,item("gtceu:tin_ingot",1));
        debit.putInt(key,1);
        debit.putInt(WitnessGT.material(l,item("minecraft:copper_ingot",1)),3);
        planned.put("Debit",debit);
        var job=new net.minecraft.nbt.CompoundTag();
        var receipt=tin.copy();
        var input=new net.minecraft.nbt.CompoundTag();
        input.putInt(WitnessGT.material(l,item("gtceu:tin_nugget",1)),9);
        receipt.put("Debit",input);
        receipt.putString("Made",key);
        receipt.putUUID("Ticket",UUID.randomUUID());
        receipt.putInt("Actual",1);
        receipt.putLong("Start",l.getGameTime()-1);
        t.assertTrue(SignedHistory.record(job,receipt,l.getGameTime()),"Missing test receipt");
        var history=job.getList(SignedHistory.JOURNAL,10);
        String recipe=join.getString("Recipe");
        t.assertTrue(LessonPlan.continuation(l,b,h,"机器2",recipe,history,planned,false)<0,"Independent steps not connected");
        debit.putInt(key,2);
        t.assertTrue(LessonPlan.continuation(l,b,h,"机器2",recipe,history,planned,false)==0,"Changed ratio accepted");
        debit.putInt(key,1);
        var spent=planned.copy();
        spent.putLong("Start",l.getGameTime());
        spent.putUUID("Ticket",UUID.randomUUID());
        spent.putInt("Actual",4);
        spent.putString("Made",WitnessGT.material(l,item("gtceu:bronze_ingot",1)));
        t.assertTrue(SignedHistory.record(job,spent,l.getGameTime())
                && LessonPlan.continuation(l,b,h,"机器2",recipe,history,planned,false)==0,"Spent stock credited twice");
    }

    private static void transfer(GameTestHelper t,BlockPos at,HandEntity h,BandData.Band b) {
        var l=t.getLevel();
        var course=h.getPersistentData().getList(ObservedLine.KEY,10).getCompound(0);
        var steps=course.getList("Operations",10);
        t.assertTrue(steps.size()==5 && NpcRehearsal.balanced(course.copy()) && course.getInt("Count")==4,"Incomplete trace");
        l.setBlockAndUpdate(at.north(),press(2));
        var spare=(SimpleTieredMachine)MetaMachine.getMachine(l,at.north());
        CrewOrders.bind(b.workOrder,"机器3",l,at.north(),Direction.UP);
        var mark=b.workOrder.getCompound("机器3");
        mark.putUUID("Issuer",b.commander);
        spare.energyContainer.setEnergyStored(spare.energyContainer.getEnergyCapacity());
        String variant=WitnessGT.producing(l,b,"机器3","gtceu:lead_ingot").stream()
                .filter(id->WitnessGT.matches(l,b,"机器3",id,Map.of("gtceu:lead_nugget",9),"gtceu:lead_ingot",1))
                .findFirst().orElse("");
        t.assertTrue(!variant.isEmpty() && ObservedLine.preference(h,b,"机器3",variant)<0,"No live lead transfer");
        t.assertTrue(!WitnessGT.matches(l,b,"机器3",variant,Map.of("gtceu:copper_nugget",9),"gtceu:lead_ingot",1),
                "An equal count of another metal passed the installed recipe");
        spare.energyContainer.setEnergyStored(1);
        t.assertTrue(ObservedLine.preference(h,b,"机器3",variant)==0,"Insufficient EU");
        spare.energyContainer.setEnergyStored(spare.energyContainer.getEnergyCapacity());
        mark.putUUID("Issuer",UUID.randomUUID());
        t.assertTrue(ObservedLine.preference(h,b,"机器3",variant)==0,"Foreign site");
        mark.putUUID("Issuer",b.commander);
        var join=steps.getCompound(4);
        String recipe=join.getString("Recipe");
        join.putString("Recipe","bandfolk:absent_method");
        t.assertTrue(ObservedLine.preference(h,b,"机器3",variant)==0,"Missing live upstream evidence ignored");
        join.putString("Recipe",recipe);
        t.assertTrue(ObservedLine.preference(h,b,"机器3",variant)<0
                && ObservedLine.preference(h,b,"机器2","bandfolk:absent_method")==0,"Invalid recovery");

        // Test just the two-parent predicate against installed conversions.
        // This proposed combination is never installed, taught or executed.
        var lead=WitnessGT.form(item("gtceu:lead_ingot",1),3);
        var zinc=WitnessGT.form(item("gtceu:zinc_ingot",1),1);
        var goal=WitnessGT.form(item("gtceu:brass_ingot",1),4);
        t.assertTrue(lead!=null && zinc!=null && goal!=null,"Missing material roles");
        var branches=new ObservedLine.Pattern(List.of(lead,zinc),goal,List.of("gtceu:lead_ingot","gtceu:zinc_ingot"));
        t.assertTrue(branches.fromBranches(l,b,course,join),"Live parent conversions not recognised");
        var fixed=WitnessGT.form(item("minecraft:iron_ingot",1),1);
        var mixed=join.copy();
        mixed.getCompound("Debit").putInt("minecraft:iron_ingot",1);
        var three=new ObservedLine.Pattern(List.of(zinc,fixed,lead),goal,
                List.of("gtceu:zinc_ingot","minecraft:iron_ingot","gtceu:lead_ingot"));
        t.assertTrue(fixed!=null && three.roles(mixed).size()==2 && three.fromBranches(l,b,course,mixed),
                "A fixed contributor obscured two real parent conversions");
        mixed.getCompound("Debit").putInt("minecraft:iron_ingot",2);
        t.assertTrue(three.roles(mixed).isEmpty(),"A changed fixed ratio was generalized");
        var ambiguous=join.copy();
        for (var id:ambiguous.getCompound("Debit").getAllKeys()) ambiguous.getCompound("Debit").putInt(id,1);
        var equal=new ObservedLine.Pattern(List.of(new ObservedLine.Form(lead.prefix(),lead.material(),1),zinc),
                goal,branches.itemIds());
        t.assertTrue(equal.roles(ambiguous).isEmpty(),"Equal ratios were silently assigned to arbitrary branches");
        ObservedLine.result(h,b,"机器",variant,false);
        t.assertTrue(!branches.fromBranches(l,b,course,join)
                && ObservedLine.preference(h,b,"机器3",variant)<0,"Parent failure ignored or misattributed");
        System.out.println("RESUME180 steps=5 queued=3 resumed=2 delivered=3+1 parents=2 variant="+variant
                +" missing=blocked lowPower=blocked revoke=blocked");
    }
}
