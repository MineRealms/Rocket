package cn.minerealms.astracivilization.bandfolk;

import java.util.*;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.*;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.*;
import static cn.minerealms.astracivilization.bandfolk.BandData.*;
import static cn.minerealms.astracivilization.bandfolk.CrewOrderTests.*;

@GameTestHolder("bandfolk")
@PrefixGameTestTemplate(false)
public final class WorkshopTests {
    static final class Site {
        final ServerLevel level;
        final GameTestHelper test;
        final Band band=new Band(UUID.randomUUID());
        final FakePlayer owner;
        final BlockPos pad;
        final Container bench,store,second,sink;
        private String reply="";
        final HandEntity lead,one,two;
        final Set<ChunkPos> forced=new HashSet<>();

        Site(GameTestHelper t,int height) {
            level=t.getLevel();
            test=t;
            pad=t.absolutePos(new BlockPos(4,1,4)).atY(height);
            for (var p:BlockPos.betweenClosed(pad.offset(-10,-1,-5),pad.offset(10,-1,6))) {
                var chunk=new ChunkPos(p);
                if (level.setChunkForced(chunk.x,chunk.z,true)) forced.add(chunk);
                level.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
                for(int dy=1;dy<=4;dy++) level.setBlockAndUpdate(p.above(dy),Blocks.AIR.defaultBlockState());
            }
            level.setDayTime(2000);
            BandData.get(level).add(band);
            owner=new FakePlayer(level,new GameProfile(band.commander,"Shopkeeper")) {
                @Override public void sendSystemMessage(net.minecraft.network.chat.Component msg) {
                    reply=msg.getString();
                }
            };
            owner.moveTo(pad.south(4),0,0);
            bench=box(level,band,Workshop.BOX,pad,ItemStack.EMPTY);
            level.setBlockAndUpdate(pad.north(),Blocks.CRAFTING_TABLE.defaultBlockState());
            store=box(level,band,"仓库",pad.west(7),ItemStack.EMPTY);
            second=box(level,band,"仓库2",pad.east(7),ItemStack.EMPTY);
            sink=box(level,band,"交付箱",pad.south(3),ItemStack.EMPTY);
            lead=hand(level,band,pad.south(),Profession.FARMHAND);
            one=hand(level,band,pad.west(4),Profession.WARDEN);
            two=hand(level,band,pad.east(4),Profession.TRADER);
            band.workOrder.putUUID("First",lead.getUUID());
        }

        void keep(String key,Item kind) {
            owner.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(kind));
            CrewOrders.command(owner,"保留 "+key+" 1");
        }

        void order(Item kind,int amount) {
            owner.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(kind));
            reply="";
            level.getServer().getCommands().performPrefixedCommand(owner.createCommandSourceStack(),"ia crew 协作 "+amount);
            int result=1;
            if (result==0 || !job().getBoolean("Cooperate") || !CrewOrder.matches(job(),"A",lead.getUUID()))
                com.mojang.logging.LogUtils.getLogger().error("Dispatch failed result={} reply={} anchor={} owner={} ready={} uuid={} tracked={} query={} alive={} selected={} job={}",
                        result,reply,pad,owner.position(),CrewOrders.eligible(lead,band),lead.getUUID(),level.getEntity(lead.getUUID())==lead,
                        CrewOrders.nearby(owner,band).contains(lead),lead.isAlive(),band.workOrder.getUUID("First"),job());
            test.assertTrue(job().getBoolean("Cooperate") && CrewOrder.matches(job(),"A",lead.getUUID()),"Command did not start");
        }

        CompoundTag job() { return band.workOrder.getCompound("Job"); }

        void reload() {
            var saved=BandData.load(BandData.get(level).save(NeoCivilCompat.REGISTRIES)).owned(band.commander);
            band.workOrder.put("Job",saved.workOrder.getCompound("Job"));
            for(var h:List.of(lead,one,two)) {
                var tag=new CompoundTag();
                h.jobs.save(tag);
                h.jobs.load(tag);
            }
        }

        void done() {
            test.assertTrue(!job().getBoolean("Active"),"Stalled "+CrewOrders.summary(band.workOrder));
            var data=BandData.get(level);
            for(var h:List.of(lead,one,two)) {
                test.assertTrue(h.jobs.freight.isEmpty(),"Unaccounted bag "+h.jobs.freight);
                data.removeHand(band,h.getUUID());
                h.discard();
            }
            data.removeEmptyBand(band);
            for(var chunk:forced) level.setChunkForced(chunk.x,chunk.z,false);
        }
    }

    @GameTest(template="hand_meadow",batch="standing_stock",timeoutTicks=1900)
    public static void standingStockBuysOnlyMissingComponents(GameTestHelper t) {
        var s=new Site(t,258);
        var market=box(s.level,s.band,Demand.MARKET,s.pad.east(),new ItemStack(Items.COAL,5));
        s.store.setItem(0,new ItemStack(Items.OAK_LOG,2));
        s.bench.setItem(0,new ItemStack(Items.EMERALD,5));
        s.keep(Workshop.BOX,Items.EMERALD);
        s.keep("仓库",Items.OAK_LOG);
        s.owner.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.COAL));
        CrewOrders.command(s.owner,"采购 2 2");
        s.owner.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.TORCH));
        CrewOrders.command(s.owner,"常备 协作 4 8");
        s.sink.setItem(0,new ItemStack(Items.TORCH,4));
        boolean[] checked={false,false};
        t.onEachTick(()->{
            if (!checked[0] && s.job().getString("Stage").equals("库存充足")) {
                t.assertTrue(market.countItem(Items.COAL)==5 && s.store.countItem(Items.OAK_LOG)==2,"Produced too early");
                checked[0]=true;
                s.sink.clearContent();
            }
            if (s.job().getInt("Spent")>0 && !checked[1]) { s.reload(); checked[1]=true; }
        });
        t.succeedWhen(()->{
            t.assertTrue(checked[0] && checked[1] && !s.job().getBoolean("Active") && s.sink.countItem(Items.TORCH)==8,
                    "Automatic stock stalled "+CrewOrders.summary(s.band.workOrder)+Demand.report(s.band.workOrder));
            t.assertTrue(market.countItem(Items.COAL)==3 && market.countItem(Items.EMERALD)==4
                    && s.store.countItem(Items.OAK_LOG)==1 && s.bench.countItem(Items.EMERALD)==1
                    && s.band.workOrder.getList("Prices",10).getCompound(0).getInt("Amount")==0,"Payment or reserve mismatch");
            s.done();
        });
    }

    @GameTest(template="hand_meadow",batch="mutual_aid_permissions")
    public static void supplyKitHasOnlyOneOwner(GameTestHelper t) {
        var s=new Site(t,255);
        var other=new FakePlayer(s.level,new GameProfile(UUID.randomUUID(),"Outsider"));
        other.moveTo(s.lead.position());
        other.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.WATER_BUCKET));
        Response.enlist(other,s.band,s.lead,true);
        t.assertTrue(!s.lead.getPersistentData().contains(Response.KEY) && other.getMainHandItem().is(Items.WATER_BUCKET),
                "Untrusted player registered an emergency kit");
        s.owner.moveTo(s.lead.position());
        s.owner.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.WATER_BUCKET));
        Response.enlist(s.owner,s.band,s.lead,true);
        var manifest=s.band.workOrder.getCompound("Responders");
        t.assertTrue(manifest.size()==1 && s.owner.getMainHandItem().isEmpty(),"Missing deposit");
        s.owner.setItemInHand(InteractionHand.MAIN_HAND,new ItemStack(Items.WATER_BUCKET));
        Response.enlist(s.owner,s.band,s.lead,true);
        Response.enlist(other,s.band,s.lead,false);
        var saved=s.lead.saveWithoutId(new CompoundTag());
        var team=BandData.load(BandData.get(s.level).save(NeoCivilCompat.REGISTRIES)).owned(s.band.commander);
        t.assertTrue(Response.ready(saved.getCompound("NeoForgeData").getCompound(Response.KEY),"Supply")
                && team.workOrder.getCompound("Responders").getUUID(s.lead.getStringUUID()).equals(s.lead.getUUID())
                && s.owner.getMainHandItem().is(Items.WATER_BUCKET),"Kit duplicated, lost or stolen");
        Response.enlist(s.owner,s.band,s.lead,false);
        Response.enlist(s.owner,s.band,s.lead,false);
        t.assertTrue(manifest.isEmpty() && s.owner.getInventory().countItem(Items.WATER_BUCKET)==2
                && !s.lead.getPersistentData().contains(Response.KEY),"Wrong return count");
        s.done();
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="economy_denied")
    public static void noMoneyOrPermissionNoPurchase(GameTestHelper t) {
        var s=new Site(t,246);
        var market=box(s.level,s.band,Demand.MARKET,s.pad.east(),new ItemStack(Items.COAL,4));
        var sample=new ItemStack(Items.COAL);
        s.owner.setItemInHand(InteractionHand.MAIN_HAND,sample);
        CrewOrders.command(s.owner,"采购 2 2");
        s.order(Items.COAL,1);
        var w=new CrewOrder(s.level,s.lead,s.band);
        Demand.buy(w,s.bench,sample,1);
        t.assertTrue(market.countItem(Items.COAL)==4,"Bought on credit");
        s.bench.setItem(0,new ItemStack(Items.EMERALD,4));
        var rule=w.book.getList("Prices",10).getCompound(0);
        rule.putUUID("Issuer",UUID.randomUUID());
        t.assertTrue(!Demand.buy(w,s.bench,sample,2) && s.bench.countItem(Items.EMERALD)==4 && rule.getInt("Amount")==2,
                "Revoked issuer spent funds");
        CrewOrders.command(s.owner,"取消");
        s.done();
        t.succeed();
    }

    @GameTest(template="hand_meadow",batch="team_hopper",timeoutTicks=1500)
    public static void splitStoresCraftHopperAndReload(GameTestHelper t) {
        var s=new Site(t,258);
        var recipes=new WorkshopRecipes(s.level,s.lead.mind.lessons);
        var hopper=recipes.plan(Items.HOPPER,1,Map.of(),Map.of(Items.OAK_LOG,2,Items.IRON_INGOT,5));
        boolean vanilla=s.level.getRecipeManager().byKey(net.minecraft.resources.ResourceLocation.parse("minecraft:hopper")).isPresent();
        Item first=vanilla ? Items.OAK_LOG : Items.OAK_PLANKS;
        Item second=vanilla ? Items.IRON_INGOT : Items.OAK_LOG;
        Item product=vanilla ? Items.HOPPER : Items.OAK_STAIRS;
        int count=vanilla ? 1 : 12;
        if (!vanilla) {
            t.assertTrue(hopper.missing!=null,"Crafted a hopper from the removed vanilla recipe");
            // GTCEu can also remove paper. Use the same plank and stair recipes as team_stairs.
            // Eight staged planks, six fetched planks and one log supply three sets of stairs.
            s.bench.setItem(0,new ItemStack(Items.OAK_PLANKS,8));
            var stairs=recipes.plan(product,count,Map.of(first,8),Map.of(first,14,second,1));
            t.assertTrue(stairs.missing==null && stairs.cycles==4 && stairs.pull.equals(Map.of(first,6,second,1)),
                    "Expected three stair batches and one plank batch from two stores");
        }
        s.store.setItem(0,new ItemStack(first,vanilla ? 3 : 7));
        s.second.setItem(0,new ItemStack(second,vanilla ? 6 : 2));
        s.keep("仓库",first);
        s.keep("仓库2",second);
        s.order(product,count);
        var id=s.job().getUUID("Id");
        boolean[] flags=new boolean[3];
        t.onEachTick(()->{
            var sites=new HashSet<String>();
            var people=new HashSet<UUID>();
            int claims=0;
            for (String role:Workshop.ACTORS) {
                var a=s.job().getCompound(role);
                if (!a.hasUUID("Worker")) continue;
                t.assertTrue(people.add(a.getUUID("Worker")),"One worker on two tasks");
                var c=a.getCompound("Claim");
                if (c.isEmpty()) continue;
                t.assertTrue(sites.add(c.getString("Site")),"Two workers sent for one reservation");
                if (c.getString("Task").equals("领取")) claims++;
                if (c.getString("Task").equals("送回") && !flags[0]) {
                    s.reload();
                    flags[0]=true;
                }
                if (!role.equals("A") && c.getString("Task").equals("制作")) flags[1]=true;
            }
            if (claims==2) flags[2]=true;
        });
        t.succeedWhen(()->{
            t.assertTrue(!s.job().getBoolean("Active"),product+" stalled "+CrewOrders.summary(s.band.workOrder)+" "+s.job().getCompound("Workshop"));
            t.assertTrue(flags[0] && flags[1] && flags[2] && id.equals(s.job().getUUID("Id")),"No collaboration "+Arrays.toString(flags));
            t.assertTrue(s.store.countItem(first)==1 && s.second.countItem(second)==1
                    && s.sink.countItem(product)==count && s.bench.isEmpty() && s.job().getInt("Crafted")==4
                    && s.job().getInt("Hauled")==7,"Wrong bill "+CrewOrders.summary(s.band.workOrder));
            s.done();
        });
    }

    @GameTest(template="hand_meadow",batch="team_variants",timeoutTicks=1500)
    public static void torchOrderUsesAvailableRoute(GameTestHelper t) {
        var s=new Site(t,244);
        s.store.setItem(0,new ItemStack(Items.OAK_LOG,2));
        s.second.setItem(0,new ItemStack(Items.COAL,3));
        s.keep("仓库",Items.OAK_LOG);
        s.keep("仓库2",Items.COAL);
        s.order(Items.TORCH,8);
        t.succeedWhen(()->{
            t.assertTrue(!s.job().getBoolean("Active"),"Ignored available coal route "+CrewOrders.summary(s.band.workOrder));
            t.assertTrue(s.sink.countItem(Items.TORCH)==8 && s.bench.countItem(Items.STICK)==2
                    && s.bench.countItem(Items.OAK_PLANKS)==2 && s.store.countItem(Items.OAK_LOG)==1
                    && s.second.countItem(Items.COAL)==1 && s.job().getInt("Crafted")==4
                    && s.job().getInt("Hauled")==3 && s.job().getInt("Parallel")==2,
                    "Wrong route or duplicate withdrawal "+CrewOrders.summary(s.band.workOrder));
            s.done();
        });
    }

    @GameTest(template="hand_meadow",batch="team_stairs",timeoutTicks=1500)
    public static void noBenchAndStaleReservation(GameTestHelper t) {
        var s=new Site(t,266);
        s.level.setBlockAndUpdate(s.pad.north(),Blocks.AIR.defaultBlockState());
        s.store.setItem(0,new ItemStack(Items.OAK_LOG,2));
        s.sink.setItem(0,new ItemStack(Items.OAK_STAIRS,2));
        s.order(Items.OAK_STAIRS,5);
        var id=s.job().getUUID("Id");
        boolean[] flags=new boolean[2];
        t.onEachTick(()->{
            if (!flags[0] && Workshop.HELPERS.stream().anyMatch(role ->
                    s.job().getCompound(role).getCompound("Claim").getString("Task").equals("领取"))) {
                s.second.setItem(0,s.store.removeItem(0,2));
                flags[0]=true;
            }
            if (!flags[1] && s.job().getCompound("Workshop").contains("Issue")) {
                t.assertTrue(s.bench.countItem(Items.OAK_LOG)==2 && s.sink.countItem(Items.OAK_STAIRS)==2,"Consumed without table");
                s.level.setBlockAndUpdate(s.pad.north(),Blocks.CRAFTING_TABLE.defaultBlockState());
                flags[1]=true;
            }
        });
        t.succeedWhen(()->{
            t.assertTrue(!s.job().getBoolean("Active"),"Lost order "+CrewOrders.summary(s.band.workOrder));
            t.assertTrue(flags[0] && flags[1] && s.sink.countItem(Items.OAK_STAIRS)==5 && id.equals(s.job().getUUID("Id"))
                    && s.bench.countItem(Items.OAK_STAIRS)==1 && s.bench.countItem(Items.OAK_PLANKS)==2
                    && s.job().getInt("Hauled")==2 && s.job().getInt("Crafted")==3,"Wrong surplus or duplicate production "
                    +Arrays.toString(flags)+" "+s.sink.countItem(Items.OAK_STAIRS)+" bench "
                    +s.bench.countItem(Items.OAK_STAIRS)+"/"+s.bench.countItem(Items.OAK_PLANKS)+" "+s.job());
            s.done();
        });
    }

    @GameTest(template="hand_meadow",batch="team_lease",timeoutTicks=1500)
    public static void cargoStaysWithCarrierAfterStandby(GameTestHelper t) {
        var s=new Site(t,274);
        s.store.setItem(0,new ItemStack(Items.EMERALD,10));
        s.second.setItem(0,new ItemStack(Items.EMERALD,10));
        s.order(Items.EMERALD,6);
        t.startSequence().thenWaitUntil(()->t.assertTrue(s.one.jobs.freight.countItem(Items.EMERALD)==6,"Waiting on carrier"))
            .thenExecute(()->{
                s.band.hands.get(s.one.getUUID()).personalOrder=Order.STAY;
                s.reload();
            }).thenIdle(175).thenExecute(()->{
                t.assertTrue(s.store.countItem(Items.EMERALD)==4 && s.second.countItem(Items.EMERALD)==10
                        && s.one.jobs.freight.countItem(Items.EMERALD)==6 && s.sink.isEmpty(),"Issued second withdrawal");
                s.band.hands.get(s.one.getUUID()).personalOrder=Order.WORK;
            }).thenWaitUntil(()->t.assertTrue(!s.job().getBoolean("Active"),"Did not resume "+CrewOrders.summary(s.band.workOrder)))
            .thenExecute(()->{
                t.assertTrue(s.sink.countItem(Items.EMERALD)==6 && s.job().getInt("Hauled")==6,"Duplicate delivery");
                s.done();
            }).thenSucceed();
    }

    @GameTest(template="hand_meadow",batch="team_reassign",timeoutTicks=1350)
    public static void releaseOnlyUncollectedClaims(GameTestHelper t) {
        var s=new Site(t,290);
        s.store.setItem(0,new ItemStack(Items.GOLD_INGOT,12));
        s.keep("仓库",Items.GOLD_INGOT);
        s.order(Items.GOLD_INGOT,11);
        boolean[] revoked={false};
        t.onEachTick(()->{
            for(String key:Workshop.HELPERS) {
                var actor=s.job().getCompound(key);
                if (!revoked[0] && actor.getCompound("Claim").getString("Task").equals("领取")) {
                    t.assertTrue(actor.getUUID("Worker").equals(s.one.getUUID()),"Unexpected first courier");
                    s.band.hands.get(s.one.getUUID()).personalOrder=Order.STAY;
                    revoked[0]=true;
                }
            }
        });
        t.succeedWhen(()->{
            t.assertTrue(!s.job().getBoolean("Active"),"Claim was not reassigned "+CrewOrders.summary(s.band.workOrder));
            t.assertTrue(revoked[0] && s.one.mind.practice(HandMind.Skill.DELIVER)==0
                    && s.two.mind.practice(HandMind.Skill.DELIVER)==1 && s.store.countItem(Items.GOLD_INGOT)==1
                    && s.sink.countItem(Items.GOLD_INGOT)==11 && s.job().getInt("Hauled")==11,"Duplicate transfer or wrong worker");
            s.done();
        });
    }

    @GameTest(template="hand_meadow",batch="team_external",timeoutTicks=1350)
    public static void externallyDeliveredWhileWaiting(GameTestHelper t) {
        var s=new Site(t,298);
        s.store.setItem(0,new ItemStack(Items.OAK_LOG));
        s.keep("仓库",Items.OAK_LOG);
        s.order(Items.OAK_STAIRS,4);
        t.startSequence().thenWaitUntil(()->t.assertTrue(s.job().getCompound("A").getString("Message").contains("协作缺"),
                    "No shortage diagnosis "+CrewOrders.summary(s.band.workOrder)))
            .thenExecute(()->s.sink.setItem(0,new ItemStack(Items.OAK_STAIRS,4)))
            .thenWaitUntil(()->t.assertTrue(!s.job().getBoolean("Active"),"Ignored player delivery "+CrewOrders.summary(s.band.workOrder)))
            .thenExecute(()->{
                t.assertTrue(s.store.countItem(Items.OAK_LOG)==1 && s.sink.countItem(Items.OAK_STAIRS)==4
                        && s.job().getInt("Crafted")==0 && s.job().getInt("Hauled")==0,"Took the reserve");
                s.done();
            }).thenSucceed();
    }

    @GameTest(template="hand_meadow",batch="team_furnace",timeoutTicks=1600)
    public static void firingReceiptSurvivesInterference(GameTestHelper t) {
        var s=new Site(t,306);
        var at=s.pad.east();
        s.level.setBlockAndUpdate(at,Blocks.FURNACE.defaultBlockState());
        CrewOrders.bind(s.band.workOrder,WorkshopFurnace.KEY,s.level,at,Direction.UP);
        var furnace=(Container)s.level.getBlockEntity(at);
        s.store.setItem(0,new ItemStack(Items.RAW_COPPER,2));
        s.second.setItem(0,new ItemStack(Items.COAL,2));
        s.keep("仓库2",Items.COAL);
        s.order(Items.COPPER_INGOT,1);
        var taken=new ItemStack[]{ItemStack.EMPTY};
        t.startSequence().thenWaitUntil(()->t.assertTrue(s.job().getCompound("Workshop").contains("Firing"),
                    "No actual furnace batch "+CrewOrders.summary(s.band.workOrder)))
            .thenExecute(()->{
                taken[0]=furnace.removeItem(0,1);
                s.reload();
                t.assertTrue(taken[0].is(Items.RAW_COPPER),"Empty batch");
            }).thenIdle(115).thenExecute(()->{
                t.assertTrue(s.store.countItem(Items.RAW_COPPER)==1 && furnace.getItem(0).isEmpty()
                        && s.sink.isEmpty() && s.job().getInt("Fuel")==1,"Fed the furnace twice");
                furnace.setItem(0,taken[0]);
            }).thenWaitUntil(()->t.assertTrue(!s.job().getBoolean("Active"),"Furnace stalled "+CrewOrders.summary(s.band.workOrder)))
            .thenExecute(()->{
                t.assertTrue(s.sink.countItem(Items.COPPER_INGOT)==1 && s.store.countItem(Items.RAW_COPPER)==1
                        && s.second.countItem(Items.COAL)==1 && s.job().getInt("Fuel")==1
                        && s.job().getInt("Hauled")==2 && s.job().getInt("Crafted")==1,"Extra raw or coal");
                s.done();
            }).thenSucceed();
    }

    @GameTest(template="hand_meadow",batch="team_full",timeoutTicks=1400)
    public static void noSpaceAndNoPermission(GameTestHelper t) {
        var s=new Site(t,282);
        s.one.setNoAi(true);
        s.band.hands.get(s.one.getUUID()).personalOrder=Order.STAY;
        s.band.hands.get(s.two.getUUID()).personalOrder=Order.STAY;
        for(int slot=0;slot<s.bench.getContainerSize();slot++) s.bench.setItem(slot,new ItemStack(Items.COBBLESTONE,64));
        s.bench.setItem(0,new ItemStack(Items.OAK_LOG,2));
        s.order(Items.OAK_PLANKS,4);
        t.startSequence().thenWaitUntil(()->t.assertTrue(s.job().getCompound("Workshop").getString("Issue").contains("已满"),
                    "Expected full box "+CrewOrders.summary(s.band.workOrder)))
            .thenExecute(()->{
                t.assertTrue(s.bench.countItem(Items.OAK_LOG)==2,"Lost materials");
                s.job().putUUID("Issuer",UUID.randomUUID());
                s.bench.removeItem(1,64);
            }).thenIdle(100).thenExecute(()->{
                t.assertTrue(s.bench.countItem(Items.OAK_LOG)==2 && s.sink.isEmpty(),"Worked after revocation");
                s.job().putUUID("Issuer",s.owner.getUUID());
            }).thenWaitUntil(()->t.assertTrue(!s.job().getBoolean("Active"),"Solo stalled "+CrewOrders.summary(s.band.workOrder)))
            .thenExecute(()->{
                t.assertTrue(s.bench.countItem(Items.OAK_LOG)==1 && s.sink.countItem(Items.OAK_PLANKS)==4,"Solo craft wrong");
                s.done();
            }).thenSucceed();
    }
}
