package cn.minerealms.ImmersiveAstra.civilization;

import cn.minerealms.ImmersiveAstra.lunar.village.LunarVillage;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;

/** Dedicated test module only. Furnish two neighbourhoods once, then observe for 168000 ticks.
 * No production method, conversation, cooldown, attitude, destination or clock is driven by the fixture. */
public final class MarketWeek {
    private static final BlockPos CENTER=new BlockPos(1672,100,1672);
    private static final ChunkPos CHUNK=new ChunkPos(CENTER);
    private static final TicketType<ChunkPos> KEY=TicketType.create("market_week",Comparator.comparingLong(p->p.toLong()));
    private static final ArrayList<PathfinderMob> residents=new ArrayList<>();
    private static long opened,daylight,firstSale;
    private static boolean warm,finished;
    private static int day;

    private static void prepare(ServerLevel level) {
        for (int x=-5;x<=5;x++) for (int z=-5;z<=5;z++) {
            var at=CENTER.offset(x,0,z);
            level.setBlockAndUpdate(at.below(),Blocks.SMOOTH_STONE.defaultBlockState());
            level.setBlockAndUpdate(at.above(3),Blocks.GLASS.defaultBlockState());
            if (Math.abs(x)==5 || Math.abs(z)==5) {
                for (int y=0;y<3;y++) level.setBlockAndUpdate(at.above(y),Blocks.GLASS.defaultBlockState());
            }
        }
        for (int sign:new int[]{-1,1}) {
            var home=CENTER.offset(sign*3,0,0);
            level.setBlockAndUpdate(home,Blocks.CRAFTING_TABLE.defaultBlockState());
            // Give porters their normal station so they do not keep searching unrelated chunks.
            if (sign<0) level.setBlockAndUpdate(home.west(),Civilization.HOOFPRINTS.get().defaultBlockState());
            for (int i=0;i<4;i++) {
                PathfinderMob actor=sign<0 ? Civilization.PORTER.get().create(level) : LunarVillage.VILLAGER.get().create(level);
                actor.setPersistenceRequired();
                actor.restrictTo(home,6);
                actor.moveTo(CENTER.offset(sign*(1+i%2),0,i*2-3),0,0);
                if (!level.addFreshEntity(actor)) throw new AssertionError("Market resident spawn failed");
                var personal=ResidentBehavior.of(actor).inventory();
                if (sign<0) {
                    if (!personal.addItem(new ItemStack(Items.BREAD,16)).isEmpty()
                            || !personal.addItem(new ItemStack(Items.WHEAT,12)).isEmpty())
                        throw new AssertionError("Could not stock the bakery");
                } else {
                    var coins=new ItemStack(Items.EMERALD,12);
                    for (int n=0;n<12;n++)
                        if (!ResidentBehavior.sponsor(actor,coins)) throw new AssertionError("Allowance refused");
                    if (!coins.isEmpty()) throw new AssertionError("Allowance not transferred");
                }
                residents.add(actor);
            }
        }
        opened=level.getGameTime();
        daylight=level.getDayTime();
        LogUtils.getLogger().info("MARKET57_OPEN start={} dayTime={} actors={} bread=64 wheat=48 emeralds=48",opened,daylight,residents.size());
    }

    /** Snapshot the regular pressure-test crowd without calling its brain or changing a timer. */
    public static String summary(java.util.List<PathfinderMob> cohort) {
        var totals=new java.util.HashMap<String,long[]>();
        for (var actor:cohort) {
            var life=actor.getPersistentData().getCompound("AstraResidentLessons").getCompound("Life");
            if (!life.contains("Market")) continue;
            var m=life.getCompound("Market");
            for (var key:m.getAllKeys())
                if (m.contains(key,net.minecraft.nbt.Tag.TAG_LONG)) totals.computeIfAbsent(key,k->new long[1])[0]+=m.getLong(key);
        }
        var ordered=new TreeMap<String,Long>();
        totals.forEach((k,n)->ordered.put(k,n[0]));
        return ordered.toString();
    }

    private static void inspect(ServerLevel level) {
        int coins=0,bread=0,grain=0;
        long paid=0,earned=0;
        var counts=new TreeMap<String,Long>();
        for (int i=0;i<residents.size();i++) {
            var actor=residents.get(i);
            if (!actor.isAlive() || level.getEntity(actor.getUUID())!=actor || actor.tickCount<day*24000-10)
                throw new AssertionError("Market actor inactive "+actor.getUUID()+" ticks="+actor.tickCount);
            var bag=ResidentBehavior.of(actor).inventory();
            var life=actor.getPersistentData().getCompound("AstraResidentLessons").getCompound("Life");
            int balance=bag.countItem(Items.EMERALD);
            long spent=life.getLong("CoinsPaid"),income=life.getLong("CoinsEarned");
            if (balance!=life.getInt("Purse") || balance+spent-income!=(i<4?0:12))
                throw new AssertionError("Personal balance mismatch "+actor.getUUID());
            coins+=balance;
            bread+=bag.countItem(Items.BREAD);
            grain+=bag.countItem(Items.WHEAT);
            paid+=spent;
            earned+=income;
            var market=life.getCompound("Market");
            for (String key:market.getAllKeys())
                if (market.contains(key,net.minecraft.nbt.Tag.TAG_LONG)) counts.merge(key,market.getLong(key),Long::sum);
        }
        long meals=counts.getOrDefault("Meals",0L), baked=counts.getOrDefault("Baked",0L);
        LogUtils.getLogger().info("MARKET57_DAY day={} ticks={} daylight={} bread={} wheat={} emeralds={} paid={} earned={} totals={}",
                day,level.getGameTime()-opened,level.getDayTime()-daylight,bread,grain,coins,paid,earned,counts);
        if (paid!=earned || coins!=48 || grain+3*baked!=48 || bread+meals!=64+baked)
            throw new AssertionError("Market account divergence");
        if (day==7) {
            long foreign=counts.getOrDefault("ForeignPaid",0L);
            LogUtils.getLogger().info("MARKET57_END days=7 foreign={} paid={} earned={} totals={}",foreign,paid,earned,counts);
            if (foreign==0 || paid<foreign) throw new AssertionError("No independently paid inter-settlement trade");
        }
    }

    public static boolean step(ServerLevel level) {
        if (finished) return true;
        if (!warm) {
            level.getChunkSource().addRegionTicket(KEY,CHUNK,2,CHUNK);
            warm=true;
            return false;
        }
        if (residents.isEmpty()) {
            if (level.isPositionEntityTicking(CENTER) && level.areEntitiesLoaded(CHUNK.toLong())) prepare(level);
            return false;
        }
        long elapsed=level.getGameTime()-opened;
        if (firstSale==0 && elapsed>0 && elapsed%200==0) {
            for (var actor:residents) {
                var d=actor.getPersistentData().getCompound("AstraResidentLessons").getCompound("Life");
                if (d.getCompound("Market").getLong("ForeignPaid")>0) {
                    firstSale=elapsed;
                    LogUtils.getLogger().info("MARKET57_FIRST_SEEN tick={} interval=200 buyer={} spent={} balance={}",
                            elapsed,actor.getType(),d.getLong("CoinsPaid"),d.getInt("Purse"));
                    break;
                }
            }
        }
        if (elapsed>=24000L*(day+1)) {
            day++;
            inspect(level);
            if (day==7) {
                level.getChunkSource().removeRegionTicket(KEY,CHUNK,2,CHUNK);
                finished=true;
            }
        }
        return finished;
    }
}
