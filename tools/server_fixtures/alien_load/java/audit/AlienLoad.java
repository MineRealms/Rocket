package audit;

import cn.minerealms.ImmersiveAstra.IA;
import cn.minerealms.ImmersiveAstra.civilization.Civilization;
import cn.minerealms.ImmersiveAstra.civilization.ResidentBehavior;
import cn.minerealms.ImmersiveAstra.civilization.PracticeTrial;
import cn.minerealms.ImmersiveAstra.storage.NpcLifeMap;
import cn.minerealms.ImmersiveAstra.storage.NpcErrand;
import cn.minerealms.ImmersiveAstra.storage.ResidentMind;
import cn.minerealms.ImmersiveAstra.storage.NpcReasoning;
import cn.minerealms.ImmersiveAstra.storage.NpcTask;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

/** Run on a fresh flat dedicated server only. Keep every subject loaded with normal AI. */
@Mod.EventBusSubscriber(modid = IA.MODID)
public final class AlienLoad {
    private static final String[] TYPES = {"lunar_villager", "pump_engineer", "ice_porter", "mars_city_grower",
            "venus_resident", "mercury_solar_clerk", "europa_medusan", "proxima_grove_tender",
            "proxima_ant_scout", "proxima_ant_grower"};
    private static final int SCALE=Integer.getInteger("astra.residentScale",200);
    private static final int[] TIERS = SCALE>=1000?new int[]{0,20,80,200,500,1000}:
            SCALE>=500?new int[]{0,20,80,200,500}:SCALE==300?new int[]{0,20,80,100,300}:SCALE==100?new int[]{0,20,80,100}:new int[]{0,20,80,200};
    private static final int WIDTH=SCALE>=1000?8:SCALE>=500?5:4;
    private static final long SOAK=Math.min(86400,Math.max(0,Integer.getInteger("astra.residentSoakSeconds",0)));
    private static long soakStart;
    private static final boolean WEEK=Boolean.getBoolean("astra.marketWeek");
    private static boolean weekDone;
    private static final boolean PLANT=Boolean.getBoolean("astra.busyPlant");
    private static boolean plantDone;
    private static java.lang.reflect.Method plantStep;
    private static int windows;

    private static long openingBalance(net.minecraft.nbt.CompoundTag life) {
        // Paid and earned are measured in emeralds. Bought and supplied count items,
        // including gifts and purchases whose prices are not necessarily one.
        return life.getInt("Purse")+life.getLong("CoinsPaid")-life.getLong("CoinsEarned");
    }
    // Keep the contact drill outside the measured resident roster and factory pads.
    private static PathfinderMob sentry, intruder;
    private static boolean combat;
    private static void contact(ServerLevel level) {
        if (responseTicks==100) {
            var at=new BlockPos(16,176,56);
            for (var p:BlockPos.betweenClosed(at.offset(-5,-1,-5),at.offset(5,-1,5)))
                level.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
            var id=ResourceLocation.parse(IA.MODID+":venus_resident");
            sentry=(PathfinderMob)ForgeRegistries.ENTITY_TYPES.getValue(id).create(level);
            intruder=net.minecraft.world.entity.EntityType.HUSK.create(level);
            sentry.moveTo(at,0,0);
            sentry.setPersistenceRequired();
            sentry.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND,new ItemStack(Items.IRON_SWORD));
            intruder.moveTo(at.east(),0,0);
            intruder.setPersistenceRequired();
            level.addFreshEntity(sentry);
            level.addFreshEntity(intruder);
        }
        if (responseTicks==113 && intruder.isAlive() && sentry.isAlive()) {
            intruder.setTarget(sentry);
            intruder.doHurtTarget(sentry);
        }
        if (sentry!=null && !combat && intruder.getHealth()<intruder.getMaxHealth()
                && (intruder.getLastHurtByMob()==sentry || sentry.getLastHurtMob()==intruder)) {
            combat=true;
            LogUtils.getLogger().info("ALIEN_CONTACT_OK world={} defender={} dealt={} ticks={}",
                    level.dimension().location(),sentry.getType(),intruder.getMaxHealth()-intruder.getHealth(),responseTicks-100);
        }
        if (responseTicks==300) {
            sentry.discard();intruder.discard();sentry=null;intruder=null;
        }
    }
    private static final java.util.ArrayList<long[]> measured=new java.util.ArrayList<>();
    private static final long[] samples = new long[Integer.getInteger("astra.residentTicks", 400)];
    private static final List<PathfinderMob> crowd = new ArrayList<>();
    private static int tier, tick = -1;
    private static long start, wall;
    private static int[] ages;
    private static int walking, routes;
    private static Object drill, cascade, industry, fleet, office;
    private static cn.minerealms.ImmersiveAstra.freight.FactorySupplyTrial export;
    private static boolean responseDone, cascadeDone, industryDone, fleetDone, officeDone;
    private static int responseTicks;
    private static boolean verified;
    private static boolean planetDone;
    private static Object growth;
    private static boolean growthDone,settled;
    private static Object settlement,city,decision;
    private static boolean decisionDone;

    private static void emergency(ServerLevel level) {
        try {
            String pkg="cn.minerealms.astracivilization.bandfolk.";
            switch (++responseTicks) {
                case 1 -> drill=Class.forName(pkg+"ResponseChecks").getConstructor(ServerLevel.class).newInstance(level);
                case 6 -> cascade=Class.forName(pkg+"CascadeChecks").getConstructor(ServerLevel.class).newInstance(level);
                case 11 -> industry=Class.forName(pkg+"IndustrialChecks").getConstructor(ServerLevel.class).newInstance(level);
                case 16 -> fleet=Class.forName(pkg+"FactoryScaleChecks").getConstructor(ServerLevel.class).newInstance(level);
                case 21 -> {
                    office=Class.forName(pkg+"OfficeChecks").getConstructor(ServerLevel.class).newInstance(level);
                    export=new cn.minerealms.ImmersiveAstra.freight.FactorySupplyTrial(level,office);
                }
                case 50 -> TrialAreas.release();
            }
            if (SCALE>=500 && responseTicks>=100 && responseTicks<=300) contact(level);
            if (Boolean.getBoolean("astra.growthTrial") && !growthDone && responseTicks>=26) {
                if (growth==null) growth=Class.forName("cn.minerealms.astracivilization.bandfolk.GrowthTrial")
                        .getConstructor(ServerLevel.class).newInstance(level);
                growthDone=step(growth);
            }
            if (Boolean.getBoolean("astra.settlementTrial") && !settled && responseTicks>=31) {
                if (settlement==null) settlement=Class.forName("cn.minerealms.astracivilization.bandfolk.SettlementTrial")
                        .getConstructor(ServerLevel.class).newInstance(level);
                settled=step(settlement);
            }
            if (Boolean.getBoolean("astra.decisionTrial") && !decisionDone && responseTicks>=55) {
                if (decision==null) decision=Class.forName(pkg+"DecisionTrial").getConstructor(ServerLevel.class).newInstance(level);
                decisionDone=step(decision);
            }
            if (!responseDone) responseDone=step(drill);
            if (cascade!=null && !cascadeDone) cascadeDone=step(cascade);
            if (industry!=null && !industryDone) industryDone=step(industry);
            if (fleet!=null && !fleetDone) fleetDone=step(fleet);
            if (office!=null && !officeDone && step(office)) {
                export.verify();
                officeDone=true;
            }
            if (Boolean.getBoolean("astra.planetTrial") && !planetDone && responseTicks>=36) {
                if (planet==null) planet=new cn.minerealms.ImmersiveAstra.freight.PlanetTrial(level);
                planetDone=planet.step();
            }
            if ((!Boolean.getBoolean("astra.decisionTrial") || decisionDone) && responseDone && cascadeDone && industryDone && fleetDone && officeDone
                    && (!Boolean.getBoolean("astra.growthTrial") || growthDone)
                    && (!Boolean.getBoolean("astra.settlementTrial") || settled)
                    && (!Boolean.getBoolean("astra.planetTrial") || planetDone)) {
                verified=true;
                LogUtils.getLogger().info("ALIEN_RESPONSE_OK elapsed={} players={}",responseTicks,level.players().size());
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Emergency fixture failed",e);
        }
    }
    private static boolean step(Object test) throws ReflectiveOperationException {
        var type=test.getClass();
        if ((boolean)type.getMethod("finished").invoke(test)) {
            type.getMethod("close").invoke(test);
            return true;
        }
        if (responseTicks%200==0 || responseTicks==10 || responseTicks==55)
            LogUtils.getLogger().info("ALIEN_RESPONSE_PENDING {} {}",type.getSimpleName(),type.getMethod("status").invoke(test));
        return false;
    }

    private static cn.minerealms.ImmersiveAstra.freight.PlanetTrial planet;
    private static final Object[] paths = new Object[TIERS[TIERS.length - 1]];
    private static BlockPos center(int group) {
        return new BlockPos((group % WIDTH) * 24, -60, (group / WIDTH) * 24);
    }

    // Opt-in fixture profiler. Sample slow ticks off the server thread, and include
    // the cost of fixture initialization (normally outside the gameplay sample).
    private static volatile long started;
    private static volatile String part;
    private static Thread monitor;
    private static void profile() {
        var server=Thread.currentThread();
        monitor=new Thread(()->{
            long reported=0;
            while (server.isAlive()) {
                java.util.concurrent.locks.LockSupport.parkNanos(12000000);
                long mark=started,now=System.nanoTime();
                if (mark==0 || now-mark<40000000 || now-reported<100000000) continue;
                var stack=server.getStackTrace();
                if (started!=mark) continue;
                reported=now;
                StringBuilder frames=new StringBuilder();
                int n=0;
                for (var f:stack) {
                    if (n++>4 && !f.getClassName().startsWith("cn.minerealms")
                            && !f.getClassName().startsWith("audit.")) continue;
                    frames.append(f.getClassName()).append(".").append(f.getMethodName()).append(":").append(f.getLineNumber()).append(" ");
                }
                LogUtils.getLogger().info("TICK19_SAMPLE section={} ms={} {}",part,(now-mark)/1000000,frames);
            }
        },"Resident fixture sampler");
        monitor.setDaemon(true);
        monitor.start();
    }

    private static long priorStart;

    @SubscribeEvent
    public static void measure(TickEvent.ServerTickEvent event) {
        if (!Boolean.getBoolean("astra.residentTrial") || tier==TIERS.length) return;
        if (event.phase==TickEvent.Phase.START) {
            if (monitor==null) profile();
            part="engine";
            started=System.nanoTime();
            int phase=event.getServer().getTickCount()%6000;
            if (priorStart!=0 && (phase<=3 || phase>=5998))
                LogUtils.getLogger().info("CHECKPOINT180 phase={} betweenStartsUs={}",phase,(started-priorStart)/1000);
            priorStart=started;
            sample(event);
            return;
        }
        part="fixture";
        long before=System.nanoTime();
        try { sample(event); }
        finally {
            long end=System.nanoTime(),mark=started;
            started=0;
            int phase=event.getServer().getTickCount()%6000;
            if (phase==0 || phase>=5896 && (phase>=5997 || before-mark>25000000))
                LogUtils.getLogger().info("CHECKPOINT110 phase={} tier={} tick={} engineUs={} fixtureUs={}",
                        phase,tier,tick,(before-mark)/1000,(end-before)/1000);
            if (end-mark>50000000) LogUtils.getLogger().info("TICK19_SLOW tier={} tick={} engineMs={} fixtureMs={}",
                    tier,tick,(before-mark)/1000000,(end-before)/1000000);
        }
    }

    private static void sample(TickEvent.ServerTickEvent event) {
        if (!Boolean.getBoolean("astra.residentTrial") || tier == TIERS.length) return;
        if (event.phase == TickEvent.Phase.START) {
            start = System.nanoTime();
            if (tick == 0) wall = start;
            return;
        }
        long elapsed = System.nanoTime() - start;
        ServerLevel level = event.getServer().overworld();
        if (PLANT && tier==TIERS.length-1 && (tick>=200 || plantStep!=null)
                && !plantDone && !Boolean.getBoolean("astra.verifyResidents")) {
            try {
                if (plantStep==null) plantStep=Class.forName("cn.minerealms.astracivilization.bandfolk.BusyPlant")
                        .getMethod("step",ServerLevel.class);
                plantDone=(boolean)plantStep.invoke(null,level);
                if (plantDone) LogUtils.getLogger().info("MIXED60_PLANT_OK population={} tick={}",crowd.size(),tick);
            } catch (ReflectiveOperationException e) { throw new IllegalStateException("Parallel production trial",e); }
        }
        if (WEEK && soakStart!=0 && !weekDone)
            weekDone=cn.minerealms.ImmersiveAstra.civilization.MarketWeek.step(level);
        if (Boolean.getBoolean("astra.cityTrial")) {
            try {
                var type=Class.forName("cn.minerealms.astracivilization.bandfolk.CityTrial");
                if (Boolean.getBoolean("astra.verifyResidents")) {
                    if (++tick<100) return;
                    type.getMethod("reloaded",ServerLevel.class).invoke(null,level);
                } else {
                    if (city==null) {
                        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false,event.getServer());
                        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false,event.getServer());
                        level.setDayTime(2000);
                        city=type.getConstructor(ServerLevel.class).newInstance(level);
                    }
                    if (!(boolean)type.getMethod("finished").invoke(city)) return;
                    type.getMethod("close").invoke(city);
                }
                LogUtils.getLogger().info("ALIEN_TRIAL_END");
                tier=TIERS.length;
            } catch (ReflectiveOperationException ex) { throw new IllegalStateException(ex); }
            return;
        }
        if (Boolean.getBoolean("astra.flightOnly")) {
            try {
                if (++tick<35) return;
                boolean resume=Boolean.getBoolean("astra.colonyTrial") && Boolean.getBoolean("astra.verifyResidents");
                if (!resume && planet==null) planet=new cn.minerealms.ImmersiveAstra.freight.PlanetTrial(level);
                if (resume?cn.minerealms.ImmersiveAstra.freight.PlanetTrial.resume(level,tick):planet.step()) {
                    LogUtils.getLogger().info("ALIEN_TRIAL_END");
                    tier=TIERS.length;
                }
            } catch (ReflectiveOperationException ex) { throw new IllegalStateException(ex); }
            return;
        }
        if (Boolean.getBoolean("astra.verifyResidents")) {
            if (++tick < 120) return;
            if (Boolean.getBoolean("astra.planetTrial")) cn.minerealms.ImmersiveAstra.freight.PlanetTrial.reloaded(level);
            if (Boolean.getBoolean("astra.growthTrial")) {
                try {
                    if (Boolean.getBoolean("astra.settlementTrial"))
                        Class.forName("cn.minerealms.astracivilization.bandfolk.SettlementTrial")
                                .getMethod("reloaded",ServerLevel.class).invoke(null,level);
                    Class.forName("cn.minerealms.astracivilization.bandfolk.GrowthTrial")
                            .getMethod("reloaded",ServerLevel.class).invoke(null,level);
                } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
            }
            if (Boolean.getBoolean("astra.decisionTrial")) {
                try {
                    Class.forName("cn.minerealms.astracivilization.bandfolk.DecisionTrial")
                            .getMethod("reloaded",ServerLevel.class).invoke(null,level);
                } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
            }
            int resumed=0, reconciled=0, failedPickups=0, learnedRoads=0, patterns=0, breakthroughs=0, recoveries=0, errands=0;
            int restored = 0, records = 0, oldTies = 0, hobbies = 0, ledgers = 0, corrected = 0;
            boolean remembered = false;
            for (int i = 0; i < TIERS[TIERS.length - 1]; i++) {
                var entity = level.getEntity(new UUID(54321, i + 300));
                if (entity instanceof PathfinderMob mob && mob.isAlive() && mob.tickCount > 0) {
                    restored++;
                    if (mob.getPersistentData().contains("TrialEvidence")) {
                        var site=BlockPos.of(mob.getPersistentData().getLong("TrialEvidence"));
                        if (NpcReasoning.risk(mob,"verification",site)<=0 || NpcReasoning.risk(mob,"verification",site.above())!=0)
                            throw new AssertionError("Misattributed path evidence "+mob.getUUID()+" site="+site
                                    +" evidence="+mob.getPersistentData().getCompound("AstraDeliberation").getList("Evidence",10));
                        NpcReasoning.verified(mob,"verification",site);
                        if (NpcReasoning.risk(mob,"verification",site)!=0)
                            throw new AssertionError("Did not retire old evidence "+mob.getUUID());
                        if (mob.getPersistentData().contains("TrialArchive")) {
                            var holder=mob.getPersistentData();
                            var old=holder.get(NpcTask.KEY);
                            holder.remove(NpcTask.KEY);
                            var work=new NpcTask(mob);
                            work.begin("SUPPLY",site,"other");
                            if (holder.getCompound(NpcTask.KEY).contains("Resumed")) throw new AssertionError("Wrong issuer");
                            work.end(NpcTask.Outcome.INTERVENED,NpcTask.Reason.PLAYER);
                            work.begin("SUPPLY",site,"trial100");
                            var state=holder.getCompound(NpcTask.KEY);
                            if (state.getLong("Resumed")!=1 || state.contains("Need") || !"SELECT".equals(state.getString("Action"))
                                    || holder.getCompound("AstraDeliberation").getInt("PriorCount")!=7)
                                throw new AssertionError("Lost or unsafe deferred task "+mob.getUUID());
                            resumed++;
                            if (holder.getBoolean("TrialReceipt110")) {
                                work.end(NpcTask.Outcome.INTERVENED,NpcTask.Reason.PLAYER);
                                work.begin("MAKE",site,"trial110");
                                var slip=state.getCompound("Receipt");
                                if (slip.getInt("Total")!=12 || !slip.hasUUID("Carrier")
                                        || !slip.getUUID("Carrier").equals(mob.getUUID()))
                                    throw new AssertionError("Lost cross-month custody "+mob.getUUID());
                                var empty=new net.minecraft.world.SimpleContainer(3);
                                work.recount(empty);
                                if (!empty.isEmpty() || state.contains("Milestone") || state.contains("Receipt")
                                        || state.getLong("Resumed")!=2 || !"SELECT".equals(state.getString("Action")))
                                    throw new AssertionError("Replay instead of verification "+mob.getUUID());
                                holder.remove("TrialReceipt110");
                                reconciled++;
                            }
                            if (holder.contains("TrialMastery150")) {
                                PracticeTrial.verify(mob);
                                var solved=holder.getCompound("AstraLifeMap").getCompound("Practice").getCompound("trial160");
                                if (solved.getInt("Turns")!=1 || solved.getInt("Mean")!=56 || solved.getInt("Proved")!=1
                                        || NpcLifeMap.cost(mob,"trial160")>=0)
                                    throw new AssertionError("Lost independent recovery across restart "+mob.getUUID());
                                NpcErrand.finish(mob,site.above(),"TrialCare");
                                var saved=mob.getPersistentData().getCompound("AstraErrands").getCompound("TrialWork");
                                if (saved.getLong("At")!=site.asLong() || saved.getList("Failed",10).size()!=1
                                        || !saved.getList("Failed",10).getCompound(0).getBoolean("Path")
                                        || mob.getPersistentData().getCompound("AstraErrands").contains("TrialCare"))
                                    throw new AssertionError("Lost paused errand, cause or interruption");
                                if (holder.contains("TrialLanding180")) {
                                    long landing=holder.getLong("TrialLanding180");
                                    boolean found=false;
                                    for (var raw:holder.getCompound("AstraPassage").getList("Trips",10)) {
                                        var trip=(net.minecraft.nbt.CompoundTag)raw;
                                        if (trip.getLong("To")==landing && trip.contains("Failure")) found=true;
                                    }
                                    if (!found) throw new AssertionError("Forgot failed landing "+mob.getUUID());
                                    NpcErrand.finish(mob,BlockPos.of(landing),"Trial180");
                                    holder.remove("TrialLanding180");
                                }
                                NpcErrand.finish(mob,site,"TrialWork");
                                errands++;
                                recoveries++;
                                breakthroughs++;
                            }
                            if (holder.getBoolean("TrialPattern140")) {
                                var delivery=site.south(18);
                                NpcReasoning.failed(mob,"SUPPLY",delivery,NpcReasoning.Cause.STOCK);
                                if (NpcReasoning.risk(mob,"SUPPLY",delivery)<=4
                                        || NpcReasoning.risk(mob,"HAUL",delivery)!=0)
                                    throw new AssertionError("Failed to transfer or conflated orders "+mob.getUUID());
                                NpcReasoning.verified(mob,"SUPPLY",delivery);
                                if (NpcReasoning.risk(mob,"SUPPLY",delivery)!=0)
                                    throw new AssertionError("Prediction survived proof "+mob.getUUID());
                                holder.remove("TrialPattern140");
                                patterns++;
                            }
                            if (holder.getBoolean("TrialRoad130")) {
                                var distant=site.above(15);
                                if (NpcReasoning.approachCost(mob,"HAUL",distant)<=0
                                        || NpcReasoning.approachCost(mob,"HAUL",distant.above(3))!=0)
                                    throw new AssertionError("Long-term route or floor mismatch "+mob.getUUID());
                                learnedRoads++;
                                holder.remove("TrialRoad130");
                            }
                            if (holder.getBoolean("TrialFailedPickup120")) {
                                work.end(NpcTask.Outcome.INTERVENED, NpcTask.Reason.PLAYER);
                                work.begin("HAUL", site.east(), "trial120");
                                var slip = state.getCompound("Receipt");
                                if (slip.getInt("Total") != 6 || !mob.getUUID().equals(slip.getUUID("Carrier")))
                                    throw new AssertionError("Failed task lost custody " + mob.getUUID());
                                var reserved = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.OAK_PLANKS, 6);
                                reserved.setHoverName(net.minecraft.network.chat.Component.literal("Reserved"));
                                var bag = new net.minecraft.world.SimpleContainer(reserved);
                                work.recount(bag);
                                if (state.contains("Receipt") || state.contains("Milestone")
                                        || !net.minecraft.world.item.ItemStack.matches(reserved, bag.getItem(0))
                                        || bag.countItem(net.minecraft.world.item.Items.OAK_PLANKS) != 6)
                                    throw new AssertionError("Substituted or replayed inventory " + mob.getUUID());
                                holder.remove("TrialFailedPickup120");
                                failedPickups++;
                            }
                            holder.remove("TrialArchive");
                            holder.remove(NpcTask.KEY);
                            if (old!=null) holder.put(NpcTask.KEY,old);
                        }
                        mob.getPersistentData().remove("TrialEvidence");
                        corrected++;
                    }
                    var book = mob.getPersistentData().getCompound("AstraResidentLessons");
                    if (!book.isEmpty()) records++;
                    if (mob.getPersistentData().contains("TrialMoney")) {
                        var life=book.getCompound("Life");
                        if (openingBalance(life)!=mob.getPersistentData().getInt("TrialMoney"))
                            throw new AssertionError("Incorrect personal allowance after reload "+mob.getUUID());
                        ledgers++;
                    }
                    if (mob.getPersistentData().contains("TrialHobby")) {
                        if (!mob.getPersistentData().getString("TrialHobby").equals(book.getCompound("Life").getString("Hobby")))
                            throw new AssertionError("Personality changed for " + mob.getUUID());
                        hobbies++;
                    }
                    var ties = book.getCompound("Bonds");
                    if (mob.getPersistentData().hasUUID("TrialContact")) {
                        var known = mob.getPersistentData().getUUID("TrialContact");
                        if (!ties.contains(known.toString())) throw new AssertionError("Forgot " + known);
                        oldTies++;
                    }
                    if (i == 0) {
                        var other = new UUID(54321, 301);
                        var history = book.getList("SocialHistory", net.minecraft.nbt.Tag.TAG_COMPOUND);
                        for (int n = 0; n < history.size(); n++) {
                            var eventRecord = history.getCompound(n);
                            if (eventRecord.getString("Event").equals("HURT") && other.equals(eventRecord.getUUID("Other"))
                                    && ties.getCompound(other.toString()).getInt("Grudge")>0
                                    && (SOAK==0 ? new ResidentMind(mob).social.bond(other)<0
                                        : mob.getPersistentData().contains("TrialBond") &&
                                          new ResidentMind(mob).social.bond(other)==mob.getPersistentData().getInt("TrialBond")))
                                remembered = true;
                        }
                    }
                }
            }
            if (!remembered) throw new AssertionError("Lost saved grudge or its source");
            LogUtils.getLogger().info("ALIEN_RELOADED active={} memories={} oldContacts={} grudge={} hobbies={}",
                    restored, records, oldTies, remembered, hobbies);
            LogUtils.getLogger().info("ALIEN_LEDGER_RELOAD count={}",ledgers);
            LogUtils.getLogger().info("DECISION90_RELOAD corrected={}",corrected);
            LogUtils.getLogger().info("DECISION100_RELOAD archived={}",resumed);
            LogUtils.getLogger().info("DECISION110_RELOAD recounted={}",reconciled);
            if (failedPickups != 0 && failedPickups != restored) throw new AssertionError("Missing failed pickups");
            LogUtils.getLogger().info("DECISION120_RELOAD revalidated={}",failedPickups);
            LogUtils.getLogger().info("DECISION130_RELOAD learnedRoads={}",learnedRoads);
            LogUtils.getLogger().info("DECISION140_RELOAD patterns={}",patterns);
            LogUtils.getLogger().info("DECISION150_RELOAD breakthroughs={}",breakthroughs);
            LogUtils.getLogger().info("DECISION170_RELOAD errands={}",errands);
            LogUtils.getLogger().info("DECISION160_RELOAD recoveries={}",recoveries);
            if (restored != TIERS[TIERS.length - 1] || records == 0) throw new AssertionError("Missing saved residents");
            tier = TIERS.length;
            LogUtils.getLogger().info("ALIEN_TRIAL_END");
            return;
        }
        if (Boolean.getBoolean("astra.responseDrill") && !verified) {
            if (tier>=1) emergency(level);
            else if (tick>=1 && tick%12==1) TrialAreas.warm(level);
        }
        if (tick == -1) {
            level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, event.getServer());
            level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, event.getServer());
            level.setDayTime(2000);
            for (int x = -2; x <= WIDTH*3/2; x++) for (int z = -2; z <= (SCALE>=500?WIDTH*3/2:5); z++)
                level.setChunkForced(x, z, true);
            if (Boolean.getBoolean("astra.residentPlayers")) {
                int observers=Integer.getInteger("astra.residentPlayerCount",2);
                for (int i = 0; i < observers; i++) {
                    var player = new FakePlayer(level, new GameProfile(new UUID(54321, 50 + i), "Observer" + i));
                    // Additional observers stay inside the existing resident grid.
                    // Keep the original spacing for small regression runs.
                    if (observers<=8) player.setPos(9.5 + (i % 2) * 38, -60, 13.5 + (i / 2) * 12);
                    else player.setPos((i%10)*8+1.5,-60,(i/10)*8+1.5);
                    level.addNewPlayer(player);
                }
                LogUtils.getLogger().info("ALIEN_SIMULATED_PLAYERS count={}", level.players().size());
            }
            begin(level);
            return;
        }
        if (tick == -2) {
            ages = crowd.stream().mapToInt(mob -> mob.tickCount).toArray();
            tick = 0;
            return;
        }
        if (tick < 0) { tick++; return; }
        if (tick % 80 == 0) for (int i = 0; i < crowd.size() / 20; i++) {
            BlockPos p = center(i);
            level.addFreshEntity(new ItemEntity(level, p.getX() + 4.5, p.getY(), p.getZ(), new ItemStack(Items.EMERALD, 2)));
            var patient = crowd.get(i * 20 + (tick / 80) % 20);
            patient.setHealth(patient.getMaxHealth() * .5f);
        }
        for (int i = 0; i < crowd.size(); i++) {
            var nav = crowd.get(i).getNavigation();
            if (tick % 20 == 0 && !nav.isDone()) walking++;
            if (paths[i] != nav.getPath()) {
                paths[i] = nav.getPath();
                if (!nav.isDone()) routes++;
            }
        }
        samples[tick++] = elapsed;
        if (tick < samples.length) return;
        double seconds = (System.nanoTime() - wall) * 1e-9;
        Arrays.sort(samples);
        int active = 0;
        for (int i = 0; i < crowd.size(); i++) {
            var mob = crowd.get(i);
            if (mob.isAlive() && !mob.isNoAi() && mob.tickCount - ages[i] == samples.length) active++;
        }
        LogUtils.getLogger().info("ALIEN_TRIAL count={} active={} ticks={} TPS={} avg={} p50={} p95={} p99={} max={} slow={} movingSamples={}",
                crowd.size(), active, tick, Math.round(100.0 * (tick - 1) / seconds) / 100.0,
                Arrays.stream(samples).average().orElseThrow() / 1e6, samples[tick / 2 - 1] / 1e6, samples[tick * 95 / 100 - 1] / 1e6,
                samples[tick * 99 / 100 - 1] / 1e6, samples[tick - 1] / 1e6, Arrays.stream(samples).filter(n -> n > 50000000).count(), walking);
        var vm = Runtime.getRuntime();
        LogUtils.getLogger().info("ALIEN_ACTIVITY routes={} usedHeapMiB={}", routes, (vm.totalMemory() - vm.freeMemory()) >> 20);
        var experienced = crowd.stream().filter(m -> m.getPersistentData().contains("AstraResidentLessons")).toList();
        if (!experienced.isEmpty()) {
            var first = experienced.get(0);
            LogUtils.getLogger().info("ALIEN_MEMORY count={} sample={} keys={}", experienced.size(),
                    first.getUUID(), first.getPersistentData().getCompound("AstraResidentLessons").getAllKeys());
        }
        if (active != crowd.size()) throw new AssertionError("Inactive NPCs: " + (crowd.size() - active));
        int connected = 0, stories = 0, hobbies = 0, activeLives = 0;
        int purses=0, trades=0, supplied=0;
        var interests = new java.util.HashSet<String>();
        for (var mob : crowd) {
            var book = mob.getPersistentData().getCompound("AstraResidentLessons");
            var life = book.getCompound("Life");
            if (life.contains("Purse")) {
                purses++;
                trades+=life.getInt("Bought");
                if (openingBalance(life)!=mob.getPersistentData().getInt("TrialMoney"))
                    throw new AssertionError("Incorrect trading balance "+mob.getUUID());
            }
            supplied+=life.getInt("Supplied");
            if (life.contains("Hobby")) {
                hobbies++;
                interests.add(life.getString("Hobby"));
                mob.getPersistentData().putString("TrialHobby", life.getString("Hobby"));
                if (life.contains("Last")) activeLives++;
            }
            var ties = book.getCompound("Bonds");
            if (!ties.isEmpty()) {
                connected++;
                var tie = ties.getCompound(ties.getAllKeys().iterator().next());
                mob.getPersistentData().putUUID("TrialContact", tie.getUUID("Who"));
            }
            if (!book.getList("SocialHistory", net.minecraft.nbt.Tag.TAG_COMPOUND).isEmpty()) stories++;
        }
        LogUtils.getLogger().info("ALIEN_SOCIAL connected={} histories={} hobbies={} types={} activities={}",
                connected, stories, hobbies, interests.size(), activeLives);
        LogUtils.getLogger().info("ALIEN_MARKET purses={} purchases={} supplied={}",purses,trades,supplied);
        if (WEEK) LogUtils.getLogger().info("ALIEN_MARKET_TRIALS {}",
                cn.minerealms.ImmersiveAstra.civilization.MarketWeek.summary(crowd));
        if (SOAK>0 && tier==TIERS.length-1) {
            if (soakStart==0) {
                soakStart=wall;
                level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(true,event.getServer());
            }
            measured.add(samples.clone());
            long span=(System.nanoTime()-soakStart)/1_000_000_000L;
            LogUtils.getLogger().info("ALIEN_SOAK window={} seconds={} target={} active={}",++windows,span,SOAK,active);
            if (span<SOAK || WEEK && !weekDone) {
                walking=routes=0;
                ages=crowd.stream().mapToInt(mob->mob.tickCount).toArray();
                tick=0;
                return;
            }
            long[] all=measured.stream().flatMapToLong(Arrays::stream).sorted().toArray();
            LogUtils.getLogger().info("ALIEN_SOAK_END seconds={} ticks={} TPS={} avg={} p95={} p99={} max={} slow={}",
                    span,all.length,all.length*1.0/span,Arrays.stream(all).average().orElseThrow()/1e6,
                    all[all.length*95/100]/1e6,all[all.length*99/100]/1e6,all[all.length-1]/1e6,
                    Arrays.stream(all).filter(n->n>50000000).count());
        }
        if (++tier == TIERS.length) {
            if (PLANT && !plantDone) throw new AssertionError("Parallel production did not finish");
            if (Boolean.getBoolean("astra.responseDrill") && !verified)
                throw new AssertionError("Factory and habitat drills not completed within sampling time");
            // Inject at the end so this persistence test never counts as an autonomous decision.
            for (var mob:crowd) {
                var site=mob.blockPosition().north();
                mob.getPersistentData().putLong("TrialEvidence",site.asLong());
                NpcReasoning.failed(mob,"verification",site,NpcReasoning.Cause.PATH);
                var holder=mob.getPersistentData();
                var old=holder.get(NpcTask.KEY);
                holder.remove(NpcTask.KEY);
                var work=new NpcTask(mob);
                work.begin("SUPPLY",site,"trial100");
                work.missing(net.minecraft.world.item.Items.IRON_INGOT,7);
                work.begin("MAKE",site,"trial110");
                work.received(net.minecraft.world.item.Items.OAK_PLANKS,12,site.south());
                work.begin("HAUL", site.east(), "trial120");
                work.received(net.minecraft.world.item.Items.OAK_PLANKS, 6, site.west());
                work.end(NpcTask.Outcome.FAILED, NpcTask.Reason.UNREACHABLE);
                holder.putBoolean("TrialFailedPickup120", true);
                // Compress an independent pair of failures after sampling. Keep only the
                // durable road record so a recent strike cannot pass a reload test.
                var distant=site.above(15);
                NpcReasoning.failed(mob,"trial130",distant,NpcReasoning.Cause.PATH);
                var events=holder.getCompound("AstraDeliberation").getList("Evidence",10);
                events.getCompound(events.size()-1).putLong("Time",level.getGameTime()-50);
                NpcReasoning.failed(mob,"trial130",distant,NpcReasoning.Cause.PATH);
                events.remove(events.size()-1);
                holder.putBoolean("TrialRoad130",true);
                for (int j=1;j<=2;j++) {
                    var location=site.south(j+8);
                    NpcReasoning.failed(mob,"HAUL",location,NpcReasoning.Cause.STOCK);
                    NpcReasoning.failed(mob,"HAUL",location,NpcReasoning.Cause.SPACE);
                    NpcReasoning.verified(mob,"HAUL",location);
                }
                holder.putBoolean("TrialPattern140",true);
                PracticeTrial.prepare(mob);
                NpcLifeMap.learn(mob,"trial160",false,45);
                NpcLifeMap.learn(mob,"trial160",true,56);
                // A deferred job and a higher-priority interruption. No real container
                // or transport reservation is created by the persistence fixture.
                // A failed delivery on another floor, with a separate root cause.
                // The destination is a fixture, never open it.
                mob.setTarget(null);
                BlockPos landing=mob.blockPosition().above(5);
                NpcErrand.depart(mob,landing,"Trial180");
                NpcErrand.fail(mob,landing,"Trial180",true);
                holder.putLong("TrialLanding180",landing.asLong());
                NpcErrand.depart(mob,site,"TrialWork");
                NpcErrand.fail(mob,site,"TrialWork",true);
                NpcErrand.depart(mob,site.above(),"TrialCare");
                NpcErrand.release(mob,site.above());
                for (int j=1;j<=7;j++) work.begin("REPAIR",site.above(j),"trial100");
                work.end(NpcTask.Outcome.INTERVENED,NpcTask.Reason.PLAYER);
                holder.remove(NpcTask.KEY);
                if (old!=null) holder.put(NpcTask.KEY,old);
                holder.putBoolean("TrialArchive",true);
                var kept=holder.getCompound("AstraDeliberation").getList("Obligations",10);
                if (kept.isEmpty() || kept.size()>6) throw new AssertionError("Unbounded or missing receipts");
                for (var e : kept) {
                    var ticket = (net.minecraft.nbt.CompoundTag)e;
                    if (ticket.getString("Origin").equals("trial110") || ticket.getString("Origin").equals("trial120"))
                        ticket.putLong("When",level.getGameTime()-75L*24000);
                }
                holder.putBoolean("TrialReceipt110",true);
                if (mob.getPersistentData().getCompound("AstraDeliberation").getList("Evidence",10).size()>10)
                    throw new AssertionError("Evidence cap exceeded");
            }
            // Synthetic event after measurement. No guaranteed natural attack in a peaceful arena.
            var subject = new ResidentMind(crowd.get(0)).social;
            if (!subject.offended(crowd.get(1), false) || subject.offended(crowd.get(1), false))
                throw new AssertionError("Attack did not register exactly once");
            // Two hours of cooperation can leave a positive net bond even after
            // an offence. Verify the real score as well as its grudge and cause.
            crowd.get(0).getPersistentData().putInt("TrialBond",subject.bond(crowd.get(1).getUUID()));
            LogUtils.getLogger().info("ALIEN_TRIAL_END");
        } else begin(level);
    }

    private static void begin(ServerLevel level) {
        for (int i = crowd.size(); i < TIERS[tier]; i++) {
            BlockPos p = center(i / 20);
            if (i % 20 == 0) {
                level.setBlockAndUpdate(p.west(), Civilization.HOOFPRINTS.get().defaultBlockState());
                level.setBlockAndUpdate(p, Blocks.BARREL.defaultBlockState());
                ((BarrelBlockEntity) level.getBlockEntity(p)).setItem(0, new ItemStack(Items.BREAD, 64));
            }
            var id = new ResourceLocation(IA.MODID, TYPES[i % TYPES.length]);
            var mob = (PathfinderMob) ForgeRegistries.ENTITY_TYPES.getValue(id).create(level);
            mob.setUUID(new UUID(54321, i + 300));
            mob.setPersistenceRequired();
            mob.restrictTo(p.west(), 10);
            mob.moveTo(p.getX() + (i % 5) * 3 - 5.5, p.getY(), p.getZ() + (i / 5 % 4) * 3 - 4.5, 0, 0);
            if (!(mob instanceof ResidentBehavior.Resident r) || r.residentBehavior() == null || !level.addFreshEntity(mob))
                throw new AssertionError(id);
            // Real private supplies, with no world inventory access granted by the trial.
            if (i%20 < 10 && i%10 != 5) {
                var bunch=new ItemStack(Items.WHEAT,3);
                level.setBlockAndUpdate(mob.blockPosition().north(),Blocks.CRAFTING_TABLE.defaultBlockState());
                for (int n=0;n<3;n++) ResidentBehavior.sponsor(mob,bunch);
            } else if (ResidentBehavior.sponsor(mob,new ItemStack(Items.EMERALD))) {
                mob.getPersistentData().putInt("TrialMoney",1);
            }
            crowd.add(mob);
        }
        walking = routes = 0;
        tick = -101;
    }
}
