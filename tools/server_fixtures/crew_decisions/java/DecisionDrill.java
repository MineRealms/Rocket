package cn.minerealms.astracivilization.bandfolk;

import net.minecraft.gametest.framework.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraftforge.gametest.*;
import static net.minecraft.world.item.Items.IRON_INGOT;

@GameTestHolder("gather_check")
@PrefixGameTestTemplate(false)
public final class DecisionDrill {
    @GameTest(template="hand_meadow",batch="diagnosis",timeoutTicks=1800)
    public static void inspectBeforeBuying(GameTestHelper t) {
        var s=new WorkshopTests.Site(t,194);
        for (int x:new int[]{-7,7}) cover(s,x,true);
        s.store.setItem(0,new ItemStack(IRON_INGOT,5));
        s.second.setItem(0,new ItemStack(IRON_INGOT,5));
        s.sink.setItem(0,new ItemStack(IRON_INGOT,3));
        s.order(IRON_INGOT,8);
        t.onEachTick(()->t.assertTrue(!s.job().getCompound("A").getString("Message").contains("协作缺"),
                "Invented shortage "+CrewOrders.summary(s.band.workOrder)));
        t.startSequence().thenWaitUntil(()->{
            var msg=s.job().getCompound("A").getString("Message");
            t.assertTrue(msg.contains("库存未核实") && msg.contains("无安全通道") && msg.contains("仓库2"),msg);
        }).thenExecute(()->{s.reload();cover(s,7,false);})
          .thenWaitUntil(()->t.assertTrue(!s.job().getBoolean("Active"),CrewOrders.summary(s.band.workOrder)))
          .thenExecute(()->{
              t.assertTrue(s.store.countItem(IRON_INGOT)==5 && s.sink.countItem(IRON_INGOT)==8
                      && s.second.isEmpty() && s.bench.isEmpty(),"Lost stock");
              s.done();
          }).thenSucceed();
    }

    @GameTest(template="hand_meadow",batch="edge20",timeoutTicks=230)
    public static void brakingAtNewHole(GameTestHelper t) {
        var s=new WorkshopTests.Site(t,218);
        var h=s.one;
        h.moveTo(s.pad.west(9).south(2),0,0);
        h.getNavigation().moveTo(s.pad.getX()+.5,218,s.pad.getZ()+2.5,1.1);
        for (int z=-5;z<=6;z++) for (int x=-7;x<=-4;x++)
            s.level.setBlockAndUpdate(s.pad.offset(x,-1,z),Blocks.AIR.defaultBlockState());
        t.onEachTick(()->{
            t.assertTrue(h.isAlive() && h.getY()>=217.9,"Ran off unfinished walkway "+h.position());
            if (h.tickCount<80) h.getMoveControl().setWantedPosition(s.pad.getX()+.5,218,s.pad.getZ()+2.5,1.1);
        });
        t.startSequence().thenIdle(110).thenExecute(()->{
            t.assertTrue(h.isAlive() && h.getY()>=217.9 && h.tickCount>70 && h.getX()>s.pad.getX()-8.5,"Worker never approached edge "+h.position());
            s.done();
        }).thenSucceed();
    }

    @GameTest(template="hand_meadow",batch="teach20",timeoutTicks=1650)
    public static void demonstrateThenChangeSample(GameTestHelper t) {
        var s=new WorkshopTests.Site(t,226);
        var owner=s.owner;
        s.lead.moveTo(s.pad.west(6).south(),0,0);
        owner.moveTo(s.pad.west(7).south(),0,0);
        s.store.setItem(0,new ItemStack(IRON_INGOT,8));
        owner.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(IRON_INGOT));
        CrewOrders.command(owner,"教学 开始");
        var bag=owner.getInventory();
        var menu=net.minecraft.world.inventory.ChestMenu.threeRows(1,bag,s.store);
        HandGuard.opened(new net.minecraftforge.event.entity.player.PlayerContainerEvent.Open(owner,menu));
        bag.setItem(4,s.store.removeItem(0,8));
        HandGuard.watchedStock(new net.minecraftforge.event.entity.player.PlayerContainerEvent.Close(owner,menu));
        s.lead.moveTo(s.pad.south(2),0,0);
        owner.moveTo(s.pad.south(4),0,0);
        menu=net.minecraft.world.inventory.ChestMenu.threeRows(2,bag,s.sink);
        HandGuard.opened(new net.minecraftforge.event.entity.player.PlayerContainerEvent.Open(owner,menu));
        s.sink.setItem(0,bag.removeItem(4,8));
        HandGuard.watchedStock(new net.minecraftforge.event.entity.player.PlayerContainerEvent.Close(owner,menu));
        t.assertTrue(HaulLesson.command(owner,s.band,new String[]{"教学","预览"}).contains("×8"),"Demo was not observed");
        CrewOrders.command(owner,"教学 执行 12");
        t.assertTrue(!s.job().getBoolean("Active"),"Ran without consent");
        CrewOrders.command(owner,"教学 确认");
        s.store.setItem(0,new ItemStack(Items.COBBLESTONE,14));
        s.sink.setItem(1,new ItemStack(Items.COBBLESTONE,2));
        s.keep("仓库",Items.COBBLESTONE);
        CrewOrders.command(owner,"教学 执行 12");
        t.assertTrue(s.job().getBoolean("HaulOnly"),"No replay");
        t.succeedWhen(()->{
            t.assertTrue(!s.job().getBoolean("Active") && s.store.countItem(Items.COBBLESTONE)==4
                    && s.sink.countItem(Items.COBBLESTONE)==12 && s.sink.countItem(IRON_INGOT)==8,
                    "Wrong material or count "+CrewOrders.summary(s.band.workOrder));
            s.done();
        });
    }

    @GameTest(template="hand_meadow",batch="reverse20",timeoutTicks=100)
    public static void signedReverse(GameTestHelper t) {
        var order=new CompoundTag();
        var a=new CompoundTag();
        var b=new CompoundTag();
        a.putString("World","moon"); b.putString("World","earth");
        a.putLong("At",1); b.putLong("At",2);
        var rule=new CompoundTag();
        var goods=new ItemStack(IRON_INGOT);
        rule.putString("Mode","需求");
        rule.put("Depot",a);
        rule.put("ReceivedFrom",b);
        rule.putLong("ReceivedAt",450);
        rule.put("Sample",goods.save(new CompoundTag()));
        var rules=new net.minecraft.nbt.ListTag();
        rules.add(rule);
        order.put("Rules",rules);
        t.assertTrue(PlanetNetwork.reversed(order.copy(),a,b,goods,500)
                && !PlanetNetwork.reversed(order,b,a,goods,500)
                && !PlanetNetwork.reversed(order,a,b,new ItemStack(Items.COPPER_INGOT),500)
                && !PlanetNetwork.reversed(order,a,b,goods,1650),"Reverse edge suppression scope");
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="dispatch20",timeoutTicks=300)
    public static void dispatchManyCrews(GameTestHelper t) {
        // Repeat at one isolated workshop with fresh worker and team UUIDs.
        // Keep every invocation on the real command dispatcher.
        int[] trials={0},lagged={0};
        t.onEachTick(()->{
            if (trials[0]>=48) return;
            var s=new WorkshopTests.Site(t,204);
            var member=s.band.hands.get(s.lead.getUUID());
            t.assertTrue(member.newcomer(s.level,s.lead.getUUID(),s.band.commander)==s.lead
                    && member.newcomer(s.level,s.one.getUUID(),s.band.commander)==null,"Member identity mismatch");
            if (s.level.getEntity(s.lead.getUUID())==null) lagged[0]++;
            s.order(IRON_INGOT,8);
            CrewOrders.command(s.owner,"取消");
            s.done();
            t.assertTrue(member.newcomer(s.level,s.lead.getUUID(),s.band.commander)==null,"Released worker was still visible");
            if (++trials[0]==48) {
                com.mojang.logging.LogUtils.getLogger().info("ORDER20_DISPATCH_OK teams=48 beforeIndex={}",lagged[0]);
                t.succeed();
            }
        });
    }

    @GameTest(template="hand_meadow",batch="room20",timeoutTicks=200)
    public static void nightAtHome(GameTestHelper t) {
        var s=new WorkshopTests.Site(t,234);
        var bed=s.pad.east(3).south(2);
        var state=Blocks.RED_BED.defaultBlockState();
        s.level.setBlock(bed,state.setValue(net.minecraft.world.level.block.BedBlock.PART,
                net.minecraft.world.level.block.state.properties.BedPart.HEAD),2);
        s.level.setBlock(bed.relative(state.getValue(net.minecraft.world.level.block.BedBlock.FACING).getOpposite()),state,2);
        s.level.setBlockAndUpdate(bed.above(3),Blocks.STONE.defaultBlockState());
        s.level.setDayTime(7000);
        var h=s.lead;
        var life=h.mind.social.life;
        life.surroundings(s.level);
        s.level.setDayTime(14000);
        h.startSleeping(bed);
        life.surroundings(s.level);
        var first=h.mind.social.mood();
        life.surroundings(s.level);
        t.assertTrue(h.isSleeping() && h.mind.report().contains("居住 100/100") && h.mind.social.mood()==first,
                "No bed or repeated mood change "+h.mind.report());
        h.stopSleeping();
        s.level.setDayTime(2000);
        s.done();
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="blocked20",timeoutTicks=1200)
    public static void playerSuppliesDuringBlockade(GameTestHelper t) {
        var s=new WorkshopTests.Site(t,210);
        cover(s,7,true);
        cover(s,-7,true);
        s.store.setItem(0,new ItemStack(IRON_INGOT,5));
        s.order(IRON_INGOT,5);
        t.startSequence().thenWaitUntil(()->t.assertTrue(
                s.job().getCompound("A").getString("Message").contains("库存未核实"),CrewOrders.summary(s.band.workOrder)))
            .thenExecute(()->s.sink.setItem(0,new ItemStack(IRON_INGOT,5)))
            .thenWaitUntil(()->t.assertTrue(!s.job().getBoolean("Active"),CrewOrders.summary(s.band.workOrder)))
            .thenExecute(()->{
                t.assertTrue(s.store.countItem(IRON_INGOT)==5 && s.bench.isEmpty()
                        && s.level.getBlockState(s.pad.west(6)).is(Blocks.OBSIDIAN),"Touched sealed stock");
                s.done();
            }).thenSucceed();
    }

    @GameTest(template="hand_meadow",batch="priority20",timeoutTicks=180)
    public static void simultaneousRequests(GameTestHelper t) {
        var s=new WorkshopTests.Site(t,250);
        var brain=new CrewBrain(s.job(),s.level.getGameTime());
        var kit=new CompoundTag();
        kit.put("Supply",new ItemStack(Items.WATER_BUCKET).save(new CompoundTag()));
        s.one.getPersistentData().put(Response.KEY,kit);
        var pool=java.util.List.<net.minecraft.world.entity.PathfinderMob>of(s.one,s.two);
        var sequence=new StringBuilder();
        brain.propose(CrewBrain.Goal.MAKE,"Stock",()->sequence.append("M"));
        brain.propose(CrewBrain.Goal.LIFE_SUPPORT,"Cell",()->{
            t.assertTrue(brain.opportunity(s.one,pool,"Cell")>brain.opportunity(s.two,pool,"Cell"),
                    "Did not reserve the only water carrier");
            sequence.append("E");
        });
        brain.propose(CrewBrain.Goal.LIFE_SUPPORT,"Supply",()->sequence.append("W"));
        brain.danger(s.lead,8,()->sequence.append("R"));
        brain.run();
        t.assertTrue(sequence.toString().equals("REWM"),"Unsafe priorities "+sequence);
        for (int i=0;i<4;i++) t.assertTrue(brain.canSearch("协产"),"Premature throttle");
        t.assertTrue(!brain.canSearch("协产") && brain.canSearch("救援") && brain.canSearch("撤离"),
                "Emergency blocked by normal budget");
        s.done();
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="joining20",timeoutTicks=160)
    public static void issueBeforeSectionTracking(GameTestHelper t) {
        // Loading a distant chunk synchronously makes blocks available while the
        // entity section is still hidden. Never create a player ticket in this area.
        var level=t.getLevel();
        var pos=new BlockPos(32008,214,32008);
        level.getChunkAt(pos);
        var team=new BandData.Band(java.util.UUID.randomUUID());
        var data=BandData.get(level);
        data.add(team);
        var issuer=new net.minecraftforge.common.util.FakePlayer(level,
                new com.mojang.authlib.GameProfile(team.commander,"Dispatch20"));
        issuer.moveTo(pos.south(),0,0);
        for (var point:java.util.List.of("仓库","交付箱",Workshop.BOX)) {
            var place=pos.east(team.workOrder.size()+1);
            CrewOrderTests.box(level,team,point,place,ItemStack.EMPTY);
        }
        var lead=CrewOrderTests.hand(level,team,pos,BandData.Profession.FARMHAND);
        team.workOrder.putUUID("First",lead.getUUID());
        var id=lead.getUUID();
        t.assertTrue(level.getEntity(id)==null && lead.isAddedToWorld() && level.hasChunkAt(pos),
                "Fixture must reach a loaded but not yet tracked section");
        issuer.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(IRON_INGOT));
        CrewOrders.command(issuer,"协作 8");
        var job=team.workOrder.getCompound("Job");
        t.assertTrue(job.getBoolean("Active") && CrewOrder.matches(job,"A",id),"Missed newly joined lead");
        CrewOrders.command(issuer,"取消");
        t.assertTrue(!job.getBoolean("Active") && lead.jobs.freight.isEmpty(),"Cancel missed newly joined lead");
        var member=team.hands.get(id);
        issuer.moveTo(pos.north(48),0,0);
        CrewOrders.command(issuer,"协作 8");
        t.assertTrue(!team.workOrder.getCompound("Job").getBoolean("Active"),"Exceeded dispatch radius");
        lead.discard();
        t.assertTrue(member.newcomer(level,id,team.commander)==null,"Used a removed member");
        data.removeHand(team,id);
        data.removeEmptyBand(team);
        com.mojang.logging.LogUtils.getLogger().info("ORDER20_BEFORE_INDEX_OK issued=1 canceled=1 farRejected=1");
        t.succeed();
    }

    static void cover(WorkshopTests.Site s,int x,boolean blocked) {
        for (var p:BlockPos.betweenClosed(s.pad.offset(x-1,0,-1),s.pad.offset(x+1,2,1)))
            if(!p.equals(s.pad.offset(x,0,0))) s.level.setBlockAndUpdate(p,(blocked?Blocks.OBSIDIAN:Blocks.AIR).defaultBlockState());
    }

    @GameTest(template="hand_meadow",batch="aid20",timeoutTicks=2100)
    public static void temporaryLoan(GameTestHelper t) {
        var s=new WorkshopTests.Site(t,196);
        s.owner.moveTo(s.two.blockPosition().south(),0,0);
        s.owner.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,new ItemStack(IRON_INGOT,8));
        String result=Response.enlist(s.owner,s.band,s.two,true,8);
        t.assertTrue(s.owner.getMainHandItem().isEmpty(),result);
        s.band.workOrder.putUUID("Second",s.one.getUUID());
        s.order(IRON_INGOT,5);
        t.onEachTick(()->{
            int total=s.store.countItem(IRON_INGOT)+s.bench.countItem(IRON_INGOT)+s.sink.countItem(IRON_INGOT);
            for (var h:java.util.List.of(s.lead,s.one,s.two)) total+=h.jobs.freight.countItem(IRON_INGOT);
            t.assertTrue(total+stock(s)==(s.job().getBoolean("NoLoan")?11:8),"Supply conservation "+total+" "+stock(s));
        });
        t.startSequence().thenWaitUntil(()->needsApproval(s))
            .thenExecute(()->{
                t.assertTrue(stock(s)==8,"Early transfer");
                CrewOrders.command(s.owner,"协作借料 本单");
                s.reload();
            }).thenWaitUntil(()->t.assertTrue(!s.job().getBoolean("Active"),CrewOrders.summary(s.band.workOrder)+Response.report(s.band.workOrder)))
            .thenExecute(()->{
                t.assertTrue(stock(s)==3 && s.sink.countItem(IRON_INGOT)==5 && s.job().getInt("Assisted")==5,"Wrong receipt");
                s.order(IRON_INGOT,8);
            }).thenWaitUntil(()->needsApproval(s))
            .thenExecute(()->{
                t.assertTrue(stock(s)==3,"Leaked one-time permit");
                CrewOrders.command(s.owner,"协作借料 拒绝");
                s.store.setItem(0,new ItemStack(IRON_INGOT,3));
            }).thenWaitUntil(()->t.assertTrue(!s.job().getBoolean("Active"),CrewOrders.summary(s.band.workOrder)))
            .thenExecute(()->{
                t.assertTrue(stock(s)==3 && s.sink.countItem(IRON_INGOT)==8,"Refusal ignored");
                s.done();
            }).thenSucceed();
    }
    static int stock(WorkshopTests.Site s) {
        return ItemStack.of(s.two.getPersistentData().getCompound(Response.KEY).getCompound("Stock")).getCount();
    }
    static void needsApproval(WorkshopTests.Site s) {
        s.test.assertTrue(s.job().getCompound("A").getString("Message").contains("协作借料"),CrewOrders.summary(s.band.workOrder));
    }

    @GameTest(template="hand_meadow",batch="memory20",timeoutTicks=200)
    public static void boundedFailure(GameTestHelper t) {
        var data=new CompoundTag();
        for (int i=0;i<20;i++) WorkFault.record(data,t.getLevel(),"补水",BlockPos.ZERO.east(i),WorkFault.Cause.PORT);
        var last=BlockPos.ZERO.east(19);
        var copy=data.copy();
        t.assertTrue(copy.getList("Decisions",10).size()==8 && WorkFault.waiting(copy,t.getLevel(),"补水",last)
                && !WorkFault.waiting(copy,t.getLevel(),"抢电",last),"Wrong cache key or size");
        t.runAfterDelay(41,()->{
            t.assertTrue(!WorkFault.waiting(copy,t.getLevel(),"补水",last),"Retry suppressed");
            t.assertTrue(WorkFault.record(copy,t.getLevel(),"补水",last,WorkFault.Cause.PORT)==t.getLevel().getGameTime()+80,"No backoff");
            WorkFault.clear(copy,t.getLevel(),"补水",last);
            t.assertTrue(!WorkFault.waiting(copy,t.getLevel(),"补水",last),"Success did not clear failure");
            t.succeed();
        });
    }
}
