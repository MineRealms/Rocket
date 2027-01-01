package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcStorageLids;
import cn.minerealms.astracivilization.storage.NpcErrand;
import cn.minerealms.astracivilization.storage.NpcSupplyLesson;
import cn.minerealms.astracivilization.storage.NpcLifeMap;
import cn.minerealms.astracivilization.storage.NpcDiagnosis;
import cn.minerealms.astracivilization.storage.NpcLoot;
import cn.minerealms.astracivilization.storage.NpcMedicine;
import com.mojang.logging.LogUtils;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.neoforged.neoforge.event.EventHooks;
import static cn.minerealms.astracivilization.bandfolk.BandData.*;

/** One carried stack belongs to the entity, even while its chunk is on disk. */
public final class HandJobs {
    enum Step { SEEK_SOURCE, GOTO_SOURCE, EXTRACT, GOTO_DEST, INSERT, SEEK_GROUND, PICKUP, IDLE }
    private record Lease(UUID holder, long end) {}
    private static final Map<ServerLevel,Map<BlockPos,Lease>> LOCKS = new WeakHashMap<>();
    private static final List<TagKey<Item>> SEEDS = tags("seeds","crops");
    private static final TagKey<Item> CROPS = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("minecraft","crops"));
    private static final TagKey<net.minecraft.world.level.block.Block> FARM_SOILS = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath("bandfolk", "farm_soils"));

    private Step step = Step.SEEK_SOURCE;
    private ItemStack cargo = ItemStack.EMPTY;
    private GlobalPos source, destination;
    private UUID ground;
    private int travel, farmCursor;
    private long nextWorkTick;
    private long nextSupplyCheck;
    private BlockPos supplyStorage;
    private boolean followingLesson;
    private final Map<BlockPos, Long> storageRetries = new HashMap<>();
    private Path supplyPath;
    private int supplySlot;
    private BlockPos farmTarget;
    private ItemStack farmSeed = ItemStack.EMPTY;
    private GlobalPos farmSeedSource;

    private static List<TagKey<Item>> tags(String... names) {
        List<TagKey<Item>> result = new ArrayList<>();
        for (String ns : List.of("forge","c"))
            for (String n : names) result.add(TagKey.create(Registries.ITEM,ResourceLocation.fromNamespaceAndPath(ns,n)));
        return List.copyOf(result);
    }

    private static ChestMode category(ItemStack stack) {
        if (stack.getFoodProperties(null) != null || NpcMedicine.healingPotion(stack)) return ChestMode.SORT_FOOD;
        if (HandEntity.isStorableGear(stack)) return ChestMode.SORT_GEAR;
        if (HandEntity.isValuable(stack) || NpcLoot.material(stack) || stack.is(Blocks.COBBLESTONE.asItem()))
            return ChestMode.SORT_ORE;
        if (stack.is(CROPS) || SEEDS.stream().anyMatch(stack::is)) return ChestMode.SORT_CROP;
        return null;
    }

    final DockTraffic traffic=new DockTraffic();
    final HandDelivery delivery = new HandDelivery();
    final net.minecraft.world.SimpleContainer freight = new net.minecraft.world.SimpleContainer(9);
    // Gathering shares the saved freight bag. Slot 0 is the tool, 1–8 are the actual drops.
    UUID gatherId;
    GlobalPos loanHome;
    long gatherRetry;
    String gatherWarning = "";
    UUID buildId;
    LinePlan layout;
    long dispatchAfter, nextPowerScan;
    // A short invitation to meet, never a second owner of the manifest.
    UUID reliefFor;
    long reliefUntil;
    int routeTicks;
    BlockPos routeTarget;
    void releaseFreight(HandEntity hand) {
        gatherId = null;
        loanHome = null;
        if (!hand.level().isClientSide) freight.removeAllItems().forEach(hand::spawnAtLocation);
    }
    ItemStack shipment() { return cargo; }
    void receive(ItemStack goods, GlobalPos from, GlobalPos to) {
        if (isCarrying()) throw new IllegalStateException("Occupied cargo slot");
        cargo = goods;
        source = from;
        destination = to;
        step = Step.GOTO_DEST;
    }

    static boolean availableTo(ServerLevel level, BlockPos pos, HandEntity hand) {
        var locks = LOCKS.get(level);
        var lock = locks == null ? null : locks.get(pos);
        return lock == null || lock.end <= level.getGameTime() || lock.holder.equals(hand.getUUID());
    }

    static boolean turn(ServerLevel level,BlockPos pos,HandEntity hand) {
        // Priority is for an actual rescue or meal request. Injury alone
        // must not skip the queue while doing ordinary industrial work.
        return turn(level,pos,hand,false);
    }

    static boolean turn(ServerLevel level,BlockPos pos,HandEntity hand,boolean urgent) {
        var traffic=hand.jobs.traffic;
        if (traffic.yielded(level,pos) && !urgent) return false;
        if (!availableTo(level,pos,hand)) {
            traffic.waitFor(level,hand,pos,DockTraffic.Kind.PICKUP);
            if (!availableTo(level,pos,hand)) return false;
        }
        if (!cn.minerealms.astracivilization.storage.NpcStoragePath.turn(level,hand,pos,urgent)) {
            traffic.waitFor(level,hand,pos,DockTraffic.Kind.TURN);
            return false;
        }
        traffic.obtained(level,pos);
        return true;
    }

    static UUID holder(ServerLevel level,BlockPos pos) {
        var map=LOCKS.get(level);
        var lock=map==null?null:map.get(pos);
        return lock!=null && level.getGameTime()<lock.end?lock.holder:null;
    }

    static boolean renounce(ServerLevel level,BlockPos pos,UUID id) {
        var map=LOCKS.get(level);
        return map!=null && id.equals(holder(level,pos)) && map.remove(pos)!=null;
    }

    static boolean unreserved(ItemEntity item) {
        var saved = new CompoundTag();
        item.addAdditionalSaveData(saved);
        if (saved.hasUUID("Owner")) return false;
        var data = item.getPersistentData();
        return !data.hasUUID("AstraLootWorker")
                || data.getLong("AstraLootUntil") <= item.level().getGameTime();
    }

    static int delay(ServerLevel level,BlockPos pos,HandEntity hand) {
        var map=LOCKS.get(level);
        var lock=map==null?null:map.get(pos);
        int delay=lock==null || lock.holder.equals(hand.getUUID()) ? 0
                :(int)Math.max(0,Math.min(40,lock.end-level.getGameTime()));
        return delay+cn.minerealms.astracivilization.storage.NpcStoragePath.delay(level,hand,pos);
    }

    static void release(ServerLevel level, HandEntity hand) {
        var locks = LOCKS.get(level);
        if (locks != null) locks.values().removeIf(l -> l.holder.equals(hand.getUUID()));
    }

    static boolean lease(ServerLevel level, GlobalPos pos, HandEntity hand) {
        Map<BlockPos,Lease> locks = LOCKS.computeIfAbsent(level, x -> new HashMap<>());
        long now = level.getGameTime();
        locks.values().removeIf(l -> l.end <= now);
        Lease prior = locks.get(pos.pos());
        if (!pos.dimension().equals(level.dimension()) || hand.jobs.traffic.yielded(level,pos.pos())) return false;
        if (prior != null && !prior.holder.equals(hand.getUUID())) {
            hand.jobs.traffic.waitFor(level,hand,pos.pos(),DockTraffic.Kind.PICKUP);
            if (!availableTo(level,pos.pos(),hand)) return false;
        }
        hand.jobs.traffic.obtained(level,pos.pos());
        locks.put(pos.pos(),new Lease(hand.getUUID(), now+40));
        return true;
    }

    public void work(HandEntity hand) {
        if (!(hand.level() instanceof ServerLevel level)) return;
        var band = BandData.get(level).forHand(hand.getUUID());
        if (band == null || !band.commander.equals(hand.commander()) || band.effectiveOrder(hand.getUUID()) != Order.WORK
                || hand.hunger() >= 80 || !band.hands.containsKey(hand.getUUID())) {
            interrupt(hand);
            return;
        }
        if (delivery.active()) { delivery.tick(level, hand, band); return; }
        if (level.getGameTime()<nextWorkTick) return;
        nextWorkTick=level.getGameTime()+20;
        Profession profession = band.hands.get(hand.getUUID()).profession;
        if (profession != Profession.FARMHAND) returnFarmSeed(hand);
        if (profession == Profession.HAULER) haul(level,hand,band);
        else {
            if (!cargo.isEmpty()) returnCargo(hand);
            if (profession == Profession.FARMHAND) farm(level,hand,band);
        }
    }

    boolean hasRefuseSpace(HandEntity hand, ItemStack stack) {
        var level = (ServerLevel) hand.level();
        var nearby = new LinkedHashSet<BlockPos>();
        HandStorage.nearby(level, hand, NpcLoot.STORAGE_RADIUS, nearby);
        for (var pos : nearby) {
            if (!HandStorage.streetBin(level, pos) || HandStorage.locked(level, pos)) continue;
            var box = HandStorage.available(level, null, pos);
            if (box != null && capacity(box, stack) > 0) return true;
        }
        return false;
    }

    boolean storeSupplies(ServerLevel level, HandEntity hand, Band band, boolean canWalk) {
        if (!cargo.isEmpty() || hand.valuables.isEmpty()) {
            stopStoring(hand);
            return false;
        }
        long now = level.getGameTime();
        if (supplyStorage != null) {
            if (HandStorage.inReach(level, hand, supplyStorage)) {
                var carried=hand.valuables.getItem(supplySlot);
                // A newly assigned bin outranks a remembered pair, even if
                // the player changed the assignment while we were walking.
                var assigned=followingLesson && band!=null && !carried.isEmpty()?storageFor(level,hand,band,carried,1):null;
                if ((!followingLesson || supplyStorage.equals(assigned!=null?assigned.pos():lesson(level,hand,band,carried,null)))
                        && storeAt(level, hand, band, supplySlot, supplyStorage, false)) return true;
            } else if (canWalk && supplyPath!=null && hand.getNavigation().getPath() == supplyPath) {
                if (!supplyPath.isDone()) return true;
                NpcErrand.fail(hand,supplyStorage,NpcErrand.STORE,true);
                storageRetries.put(supplyStorage, now + 100);
            }
            stopStoring(hand);
        }
        if (now < nextSupplyCheck) return false;
        nextSupplyCheck = now + 20;
        storageRetries.values().removeIf(until -> until <= now);
        if (!EventHooks.canEntityGrief(level, hand)) return false;
        var nearby = new LinkedHashSet<BlockPos>();
        HandStorage.nearby(level, hand, canWalk ? NpcLoot.STORAGE_RADIUS : 3, nearby);
        var owner=band==null?null:band.commander;
        for (int i = 0; i < hand.valuables.getContainerSize(); i++) {
            ItemStack item = hand.valuables.getItem(i);
            if (item.isEmpty() || hand.keepsArrows(item)) continue;
            if (band != null) {
                var assigned = storageFor(level, hand, band, item, 1);
                if (assigned != null && storeAt(level, hand, band, i, assigned.pos(), canWalk)) return true;
            }
            var preferred=lesson(level,hand,band,item,nearby);
            if (preferred!=null && storeAt(level,hand,band,i,preferred,canWalk)) {
                followingLesson=supplyStorage!=null;
                return true;
            }
            for (var pos : NpcSupplyLesson.storageOrder(hand,nearby,item,owner))
                if (storeAt(level, hand, band, i, pos, canWalk)) return true;
        }
        return false;
    }

    private BlockPos lesson(ServerLevel level,HandEntity hand,Band band,ItemStack item,Set<BlockPos> sites) {
        if (sites==null) {
            sites=new LinkedHashSet<>();
            HandStorage.nearby(level,hand,NpcLoot.STORAGE_RADIUS,sites);
        }
        return NpcSupplyLesson.nextShelf(hand,sites,item,band==null?null:band.commander,
                pos->availableTo(level,pos,hand)?supplies(level,band,pos,item):null);
    }

    private Container supplies(ServerLevel level,Band band,BlockPos pos,ItemStack item) {
        if (!level.hasChunkAt(pos)) return null;
        if (HandEntity.isStreetLitter(item) != HandStorage.streetBin(level, pos)) return null;
        if (band != null) {
            var key = BandService.canonical(level, pos);
            var mark = band.marks.get(key);
            if (mark != null && mark != category(item) && !key.equals(band.strongbox)) return null;
        }
        var storage=HandStorage.available(level,band,pos);
        return storage==null || HandStorage.locked(level,pos)?null:storage;
    }

    private boolean storeAt(ServerLevel level, HandEntity hand, Band band, int slot, BlockPos pos, boolean canWalk) {
        boolean inReach = HandStorage.inReach(level, hand, pos);
        if (!inReach && storageRetries.containsKey(pos)) return false;
        if (NpcErrand.defer(hand,pos,NpcErrand.STORE)) return false;
        var item = hand.valuables.getItem(slot);
        if ((!inReach && !canWalk) || item.isEmpty() || hand.keepsArrows(item)) return false;
        var storage = supplies(level,band,pos,item);
        if (storage == null || capacity(storage, item) == 0) {
            if (pos.equals(supplyStorage) && inReach) NpcErrand.fail(hand,pos,NpcErrand.STORE,false);
            return false;
        }
        if (!inReach) {
            if (!hand.brain.walkToStorage(pos, 0.9)) return false;
            NpcErrand.depart(hand,pos,NpcErrand.STORE);
            supplyStorage = pos;
            supplySlot = slot;
            supplyPath = hand.getNavigation().getPath();
            return true;
        }
        if (!EventHooks.canEntityGrief(level, hand)) return false;
        if (!turn(level,pos,hand)) return false;
        hand.brain.arrived(pos);
        NpcStorageLids.open(level, pos, hand);
        int before=item.getCount();
        insert(storage, item);
        if (item.getCount()<before) NpcErrand.finish(hand,pos,NpcErrand.STORE);
        else NpcErrand.fail(hand,pos,NpcErrand.STORE,false);
        hand.valuables.setChanged();
        ZombieChestOwnership.recordUse(level, pos);
        stopStoring(hand);
        return true;
    }

    boolean storingSupplies() { return supplyStorage != null; }

    void stopStoring(HandEntity hand) {
        NpcErrand.release(hand,supplyStorage);
        if (supplyPath != null && hand.getNavigation().getPath() == supplyPath) hand.getNavigation().stop();
        supplyPath = null;
        supplyStorage = null;
        followingLesson = false;
    }

    private final Map<BlockPos,Long> intakeRetry = new HashMap<>();

    private int firstSlotHere(ServerLevel level, HandEntity hand, Band band, GlobalPos pos) {
        var chest = HandStorage.available(level, band, pos.pos());
        if (chest == null || !HandStorage.unlocks(level, pos.pos(), hand)) return -1;
        delivery.observe(level, hand, band, pos.pos(), chest);
        return firstSlot(chest);
    }

    private void haul(ServerLevel level, HandEntity hand, Band band) {
        switch (step) {
            case IDLE -> {
                var marks=nearbyMarks(hand,band,ChestMode.INTAKE);
                GlobalPos post=marks.isEmpty()?band.strongbox:marks.get(0);
                if(accessible(hand,post) && !near(hand,post.pos())) hand.walkTo(post.pos(),0.75);
                step=Step.SEEK_SOURCE;
            }
            case SEEK_SOURCE -> {
                source = null;
                for (GlobalPos pos : nearbyMarks(hand,band,ChestMode.INTAKE)) {
                    if (hand.brain.routeDeferred(pos.pos()) || !availableTo(level, pos.pos(), hand)
                            || intakeRetry.getOrDefault(pos.pos(), 0L) > level.getGameTime()) continue;
                    if (HandStorage.inReach(level, hand, pos.pos()) && firstSlotHere(level, hand, band, pos) < 0) continue;
                    if (lease(level, pos, hand)) {
                        source = pos;
                        break;
                    }
                }
                travel=0;
                step = source == null ? Step.SEEK_GROUND : Step.GOTO_SOURCE;
            }
            case GOTO_SOURCE -> {
                if (!accessible(hand,source) || band.marks.get(source)!=ChestMode.INTAKE || !lease(level,source,hand)) reset();
                else if (travel++>18) {
                    NpcDiagnosis.failed(hand,source.pos());
                    NpcLifeMap.learn(hand,"HAUL",false,travel*20);
                    reset();
                }
                else if (HandStorage.inReach(level, hand, source.pos())) step=Step.EXTRACT;
                else {
                    hand.brain.walkToStorage(source.pos(), 1.0);
                    if (hand.brain.routeDeferred(source.pos())) {
                        var leases = LOCKS.get(level);
                        if (leases != null) leases.remove(source.pos());
                        reset();
                    }
                }
            }
            case EXTRACT -> {
                Container chest = accessible(hand,source) && band.marks.get(source)==ChestMode.INTAKE
                        && HandStorage.inReach(level, hand, source.pos())
                        && lease(level,source,hand) && HandStorage.unlocks(level, source.pos(), hand)
                        && EventHooks.canEntityGrief(level, hand) ? HandStorage.available(level,band,source.pos()) : null;
                if (chest!=null && !turn(level,source.pos(),hand)) {
                    release(level,hand);
                    step=Step.GOTO_SOURCE;
                    return;
                }
                int slot=chest==null?-1:firstSlot(chest);
                if (slot<0) {
                    if (chest != null) delivery.observe(level, hand, band, source.pos(), chest);
                    intakeRetry.values().removeIf(t -> t <= level.getGameTime());
                    if (source != null) intakeRetry.put(source.pos(), level.getGameTime() + 100);
                    release(level, hand);
                    reset();
                    break;
                }
                // Single server thread. removeItem is the sole extraction and returns ownership of the removed stack.
                cargo=chest.removeItem(slot,Math.max(1,BandConfig.get().haulBatch));
                chest.setChanged();
                if (cargo.isEmpty()) { reset(); break; }
                NpcStorageLids.open(level, source.pos(), hand);
                ZombieChestOwnership.recordUse(level, source.pos());
                NpcDiagnosis.arrived(hand,source.pos());
                delivery.observe(level, hand, band, source.pos(), chest);
                release(level, hand);
                if (BandConfig.get().debugHaul) LogUtils.getLogger().debug("Hauler {} extracted {} from {}",hand.getUUID(),cargo,source);
                dispatch(level,hand,band);
            }
            case SEEK_GROUND -> {
                var selected = NpcLoot.visibleDrops(hand, NpcLoot.PICKUP_RADIUS, item -> available(item, hand)).stream()
                        .filter(item -> storageFor(level, hand, band, item.getItem(), 1) != null)
                        .findFirst().orElse(null);
                ground = selected == null ? null : selected.getUUID();
                if (selected != null) NpcLoot.reserve(selected, hand);
                travel=0;
                step=ground==null?Step.IDLE:Step.PICKUP;
            }
            case PICKUP -> {
                if (!(level.getEntity(ground) instanceof ItemEntity item)) { reset(); break; }
                if (!available(item, hand) || item.distanceToSqr(hand)>NpcLoot.PICKUP_DISTANCE_SQR || travel++>12) {
                    NpcLoot.release(item, hand);
                    reset();
                    break;
                }
                NpcLoot.reserve(item, hand);
                if (item.distanceToSqr(hand)>5 || !hand.hasLineOfSight(item)) {hand.walkTo(item.blockPosition(),1.0);break;}
                var remaining=item.getItem().copy();
                destination = storageFor(level, hand, band, remaining, 1);
                Container storage = BandService.container(level, destination);
                if (storage == null) {
                    NpcLoot.release(item, hand);
                    reset();
                    break;
                }
                cargo=remaining.split(Math.min(Math.max(1,BandConfig.get().haulBatch), capacity(storage, remaining)));
                NpcLoot.release(item, hand);
                if (remaining.isEmpty()) item.discard(); else item.setItem(remaining);
                source=null;
                travel=0;
                step=Step.GOTO_DEST;
            }
            case GOTO_DEST -> {
                if (!accessible(hand,destination) || !allowedDestination(band)) returnCargo(hand);
                else if (travel++>18) {
                    NpcDiagnosis.failed(hand,destination.pos());
                    NpcLifeMap.learn(hand,"HAUL",false,travel*20);
                    returnCargo(hand);
                } else if (HandStorage.inReach(level, hand, destination.pos())) step=Step.INSERT;
                else {
                    hand.brain.walkToStorage(destination.pos(), 1.0);
                    if (hand.brain.routeDeferred(destination.pos())) {
                        var alternative = storageFor(level, hand, band, cargo, cargo.getCount());
                        if (alternative != null) {
                            destination = alternative;
                            travel = 0;
                        }
                    }
                }
            }
            case INSERT -> {
                Container dest=accessible(hand,destination) && HandStorage.inReach(level, hand, destination.pos()) && allowedDestination(band)
                        && HandStorage.unlocks(level, destination.pos(), hand) && EventHooks.canEntityGrief(level, hand)
                        ? HandStorage.available(level,band,destination.pos()):null;
                if (dest!=null && !turn(level,destination.pos(),hand)) return;
                if (dest!=null && capacity(dest,cargo)>=cargo.getCount()) {
                    if (BandConfig.get().debugHaul) LogUtils.getLogger().debug("Hauler {} inserts {} at {}",hand.getUUID(),cargo,destination);
                    NpcStorageLids.open(level, destination.pos(), hand);
                    insert(dest,cargo);
                    ZombieChestOwnership.recordUse(level, destination.pos());
                    if (cargo.isEmpty()) {
                        NpcDiagnosis.arrived(hand,destination.pos());
                        NpcLifeMap.learn(hand,"HAUL",true,Math.max(1,travel)*20);
                    }
                }
                if (!cargo.isEmpty()) returnCargo(hand); else reset();
            }
        }
    }

    private boolean allowedDestination(Band band) {
        ChestMode mode=category(cargo);
        return destination!=null && (destination.equals(band.strongbox) || (mode!=null && mode==band.marks.get(destination)));
    }

    private static boolean available(ItemEntity item, HandEntity hand) {
        var stack = item.getItem();
        return item.getAge() > BandConfig.get().pickupDelayTicks && !HandEntity.isStreetLitter(stack)
                && (HandEntity.isCollectible(stack) || NpcMedicine.safeFood(stack, hand)
                    || NpcMedicine.healingPotion(stack) || category(stack) == ChestMode.SORT_CROP)
                && NpcLoot.available(item, hand);
    }

    private static boolean accessible(HandEntity hand, GlobalPos pos) {
        return pos!=null && pos.dimension().equals(hand.level().dimension()) && pos.pos().closerToCenterThan(hand.position(),48)
                && hand.level().hasChunkAt(pos.pos());
    }

    private static boolean near(HandEntity hand, BlockPos pos) { return pos.closerToCenterThan(hand.position(),3); }

    private static List<GlobalPos> nearbyMarks(HandEntity hand, Band band, ChestMode mode) {
        if (mode==null) return List.of();
        return band.marks.entrySet().stream().filter(e->e.getValue()==mode && !e.getKey().equals(band.strongbox) && accessible(hand,e.getKey()))
                .map(Map.Entry::getKey).sorted(Comparator.comparingDouble(p->p.pos().distSqr(hand.blockPosition()))).toList();
    }

    private void dispatch(ServerLevel level, HandEntity hand, Band band) {
        destination = storageFor(level, hand, band, cargo, cargo.getCount());
        travel=0;
        step=Step.GOTO_DEST;
        if (BandConfig.get().debugHaul) LogUtils.getLogger().debug("Hauler {} carries {} toward {}",hand.getUUID(),cargo,destination);
        if (destination==null) returnCargo(hand);
    }

    private static GlobalPos storageFor(ServerLevel level, HandEntity hand, Band band, ItemStack stack, int needed) {
        GlobalPos vacant=null;
        for (GlobalPos p:nearbyMarks(hand,band,category(stack))) {
            Container c=HandStorage.available(level,band,p.pos());
            if (c==null) {
                BandService.cleanMark(level,band,p);
                continue;
            }
            if (hand.brain.routeDeferred(p.pos()) || capacity(c,stack)<needed || HandStorage.locked(level,p.pos())) continue;
            if (contains(c,stack)) return p;
            if (vacant==null) vacant=p;
        }
        if (vacant != null) return vacant;
        if (!accessible(hand,band.strongbox) || hand.brain.routeDeferred(band.strongbox.pos())) return null;
        Container common = HandStorage.available(level, band, band.strongbox.pos());
        return common != null && capacity(common,stack)>=needed && !HandStorage.locked(level,band.strongbox.pos())
                ? band.strongbox : null;
    }

    private static boolean contains(Container container, ItemStack stack) {
        for(int i=0;i<container.getContainerSize();i++) if (NeoCivilCompat.same(stack,container.getItem(i))) return true;
        return false;
    }

    private static int firstSlot(Container c) {
        for(int i=0;i<c.getContainerSize();i++) if (!c.getItem(i).isEmpty()) return i;
        return -1;
    }

    private static int space(Container c,int i,ItemStack item) {
        if(!c.canPlaceItem(i,item)) return 0;
        var in=c.getItem(i);
        if (!in.isEmpty() && !NeoCivilCompat.same(in,item)) return 0;
        return Math.max(0,Math.min(c.getMaxStackSize(),item.getMaxStackSize())-in.getCount());
    }

    static int capacity(Container c,ItemStack item) {
        int total=0;
        for(int i=0;i<c.getContainerSize() && total<item.getCount();i++) total+=space(c,i,item);
        return total;
    }

    static void insert(Container c, ItemStack item) {
        for(int pass=0;pass<2;pass++) {
            for(int i=0;i<c.getContainerSize() && !item.isEmpty();i++) {
                var in=c.getItem(i);
                if ((pass==1)!=in.isEmpty()) continue;
                int move=Math.min(space(c,i,item),item.getCount());
                if (move<=0) continue;
                ItemStack result=item.copyWithCount(in.getCount()+move);
                c.setItem(i,result);
                item.shrink(move);
                c.setChanged();
            }
        }
    }

    public void interrupt(HandEntity hand) {
        stopStoring(hand);
        interruptWork(hand);
    }

    boolean isCarrying() { return !cargo.isEmpty(); }

    void resumeAfterEscape() {
        travel = 0;
        // Range, ownership and space must be checked again from the new position.
        if (step == Step.INSERT) step = Step.GOTO_DEST;
        if (step == Step.EXTRACT) step = Step.GOTO_SOURCE;
    }

    String liveStep() {
        if (storingSupplies()) return "前往收纳物资";
        if (farmTarget!=null) return "前往农田";
        return switch(step) {
            case SEEK_SOURCE -> "选择取货处";
            case GOTO_SOURCE -> "前往取货处";
            case EXTRACT -> "取出物资";
            case GOTO_DEST -> "前往交付处";
            case INSERT -> "存入物资";
            case SEEK_GROUND -> "寻找掉落物";
            case PICKUP -> "捡取物品";
            case IDLE -> "等待派工";
        };
    }

    boolean pursuingWork() {
        return isCarrying() || !farmSeed.isEmpty() || farmTarget != null || step == Step.GOTO_SOURCE || step == Step.EXTRACT || step == Step.PICKUP;
    }

    // Combat and recovery release shared leases, not the underlying job. The next
    // work step must reacquire permission and check the actual source or crop.
    void pauseWork(HandEntity hand) {
        stopStoring(hand);
        releaseReservations(hand);
        resumeAfterEscape();
    }

    private void releaseReservations(HandEntity hand) {
        if (hand.level() instanceof ServerLevel level && (delivery.active() || source != null)) {
            release(level, hand);
            delivery.interrupt();
        }
        if (ground != null && hand.level() instanceof ServerLevel level && level.getEntity(ground) instanceof ItemEntity item)
            NpcLoot.release(item, hand);
    }

    void interruptWork(HandEntity hand) {
        releaseReservations(hand);
        returnFarmSeed(hand);
        farmTarget=null;
        if (isCarrying()) {
            step = Step.GOTO_DEST;
            travel = 0;
        } else if (step != Step.SEEK_SOURCE) reset();
    }

    public void dropCargo(HandEntity hand) {
        if (hand.level().isClientSide) return;
        if (!cargo.isEmpty()) hand.spawnAtLocation(cargo.copy());
        if (!farmSeed.isEmpty()) hand.spawnAtLocation(farmSeed.copy());
        farmSeed = ItemStack.EMPTY;
        farmSeedSource = null;
        reset();
    }

    public void returnCargo(HandEntity hand) {
        if (!(hand.level() instanceof ServerLevel level)) return;
        returnFarmSeed(hand);
        if (!cargo.isEmpty()) {
            Container origin = accessible(hand,source) && HandStorage.inReach(level, hand, source.pos())
                    && HandStorage.unlocks(level, source.pos(), hand) && EventHooks.canEntityGrief(level, hand)
                    ? HandStorage.available(level, BandData.get(level).forHand(hand.getUUID()), source.pos()) : null;
            if (origin!=null && capacity(origin, cargo) > 0) {
                NpcStorageLids.open(level, source.pos(), hand);
                insert(origin,cargo);
                ZombieChestOwnership.recordUse(level, source.pos());
            }
            if (!cargo.isEmpty()) {
                if (BandConfig.get().debugHaul) LogUtils.getLogger().debug("Hauler {} drops undelivered {}",hand.getUUID(),cargo);
                hand.spawnAtLocation(cargo.copy());
            }
        }
        reset();
    }

    private void reset() {
        cargo=ItemStack.EMPTY;
        source=null;
        destination=null;
        ground=null;
        farmTarget=null;
        travel=0;
        step=Step.SEEK_SOURCE;
    }

    static boolean farmSoil(BlockState state) {
        return state.getBlock() instanceof FarmBlock || state.is(FARM_SOILS);
    }

    private static CropBlock seedCrop(ItemStack seed) {
        return cn.minerealms.astracivilization.storage.NpcFood.ordinary(seed)
                && seed.getItem() instanceof BlockItem item && item.getBlock() instanceof CropBlock crop ? crop : null;
    }

    private void returnFarmSeed(HandEntity hand) {
        if (farmSeed.isEmpty() || !(hand.level() instanceof ServerLevel level)) return;
        var retained = farmSeed;
        var origin = farmSeedSource;
        farmSeed = ItemStack.EMPTY;
        farmSeedSource = null;
        Container storage = accessible(hand, origin) && HandStorage.inReach(level, hand, origin.pos())
                && HandStorage.unlocks(level, origin.pos(), hand) && EventHooks.canEntityGrief(level, hand)
                ? HandStorage.available(level, BandData.get(level).forHand(hand.getUUID()), origin.pos()) : null;
        if (storage != null) insert(storage, retained);
        if (!retained.isEmpty()) {
            var remainder = hand.getInventory().addItem(retained);
            if (!remainder.isEmpty()) hand.spawnAtLocation(remainder);
        }
    }

    private void farm(ServerLevel level, HandEntity hand, Band band) {
        if (!farmSeed.isEmpty() && !cn.minerealms.astracivilization.storage.NpcFood.ordinary(farmSeed)) {
            returnFarmSeed(hand); farmTarget=null; return;
        }
        if (!accessible(hand,band.farmCenter)) {
            returnFarmSeed(hand);
            farmTarget=null;
            if(accessible(hand,band.strongbox) && !near(hand,band.strongbox.pos())) hand.walkTo(band.strongbox.pos(),0.75);
            return;
        }
        if (!accessible(hand,band.strongbox) || !EventHooks.canEntityGrief(level,hand)) {
            returnFarmSeed(hand);
            farmTarget=null;
            return;
        }
        Container chest=HandStorage.available(level,band,band.strongbox.pos());
        if(chest==null || !HandStorage.unlocks(level,band.strongbox.pos(),hand)) {
            returnFarmSeed(hand);
            farmTarget=null;
            return;
        }
        BlockPos center=band.farmCenter.pos().above();
        int radius=Math.min(4, Math.max(0, BandConfig.get().farmRadius)), width=radius*2+1;
        if(farmTarget==null) {
            int index=Math.floorMod(farmCursor++,width*width);
            farmTarget=center.offset(index%width-radius,0,index/width-radius);
            travel=0;
        }
        var pos=farmTarget;
        if(!level.hasChunkAt(pos) || pos.getY()!=center.getY() || Math.abs(pos.getX()-center.getX())>radius
                || Math.abs(pos.getZ()-center.getZ())>radius || !farmSoil(level.getBlockState(pos.below()))) {
            returnFarmSeed(hand); farmTarget=null; return;
        }
        var state=level.getBlockState(pos);
        CropBlock crop = state.getBlock() instanceof CropBlock existing && existing.isMaxAge(state) ? existing : null;
        if (state.isAir()) {
            crop = seedCrop(farmSeed);
            for (int i=0; crop==null && i<chest.getContainerSize(); i++) {
                var candidate=seedCrop(chest.getItem(Math.floorMod(farmCursor+i,chest.getContainerSize())));
                if(candidate!=null && candidate.getStateForAge(0).canSurvive(level,pos)) crop=candidate;
            }
        }
        if(crop==null || travel++>60) {
            returnFarmSeed(hand);
            farmTarget=null;
            if(!near(hand,center))hand.walkTo(center,0.75);
            return;
        }
        var seed=crop.getCloneItemStack(level,pos,crop.getStateForAge(0));
        var replanted = crop.getStateForAge(0);
        if (seed.isEmpty() || !replanted.canSurvive(level, pos)) {
            returnFarmSeed(hand); farmTarget=null; return;
        }
        if (!farmSeed.isEmpty() && !farmSeed.is(seed.getItem())) returnFarmSeed(hand);
        if (farmSeed.isEmpty()) {
            int slot=-1;
            for(int i=0;i<chest.getContainerSize();i++) if(chest.getItem(i).is(seed.getItem())
                    && cn.minerealms.astracivilization.storage.NpcFood.ordinary(chest.getItem(i))) {slot=i;break;}
            if(slot<0) {farmTarget=null;return;}
            if(!HandStorage.inReach(level,hand,band.strongbox.pos())) {
                hand.brain.walkToStorage(band.strongbox.pos(),.85); return;
            }
            if(!turn(level,band.strongbox.pos(),hand)) return;
            farmSeed=chest.removeItem(slot,1);
            farmSeedSource=band.strongbox;
            chest.setChanged();
            NpcStorageLids.open(level,band.strongbox.pos(),hand);
            ZombieChestOwnership.recordUse(level,band.strongbox.pos());
        }
        if(farmSeed.isEmpty()) {farmTarget=null;return;}
        if(!HandStorage.inReach(level,hand,pos)) {hand.walkTo(pos,.85);return;}
        // Seed ownership moves before harvesting; only a successful placement consumes it.
        if ((state.isAir() || level.destroyBlock(pos,true,hand)) && level.isEmptyBlock(pos)
                && replanted.canSurvive(level,pos) && level.setBlockAndUpdate(pos,replanted)) {
            farmSeed.shrink(1);
            NpcDiagnosis.arrived(hand,pos);
            NpcLifeMap.learn(hand,"FARM",true,Math.max(1,travel)*20);
        }
        if(!farmSeed.isEmpty()) returnFarmSeed(hand);
        farmSeedSource=null;
        farmTarget=null;
        travel=0;
    }

    public void save(CompoundTag tag) {
        delivery.save(tag);
        if (!freight.isEmpty()) {
            var manifest = new CompoundTag();
            for (int slot = 0; slot < freight.getContainerSize(); slot++)
                if (!freight.getItem(slot).isEmpty()) manifest.put("S" + slot, NeoCivilCompat.save(freight.getItem(slot)));
            if (gatherId != null) manifest.putUUID("GatherId", gatherId);
            putPos(manifest,"ToolHome",loanHome);
            tag.put("CrewCargo", manifest);
        }
        tag.putString("JobState",step.name());
        if (ground != null && step == Step.PICKUP) tag.putUUID("JobPickup", ground);
        if (farmTarget != null) tag.putLong("JobCrop", farmTarget.asLong());
        if (!farmSeed.isEmpty()) tag.put("FarmSeed",NeoCivilCompat.save(farmSeed));
        putPos(tag,"FarmSeedSource",farmSeedSource);
        tag.putInt("FarmCursor",farmCursor);
        if (!cargo.isEmpty()) tag.put("HeldStack",NeoCivilCompat.save(cargo));
        putPos(tag,"HaulSource",source);
        putPos(tag,"HaulDestination",destination);
    }

    public void save(CompoundTag tag, net.minecraft.core.HolderLookup.Provider ignored) { save(tag); }

    public void load(CompoundTag tag) {
        traffic.clear();
        reset();
        delivery.load(tag);
        freight.clearContent();
        var manifest = tag.getCompound("CrewCargo");
        gatherId = manifest.hasUUID("GatherId") ? manifest.getUUID("GatherId") : null;
        loanHome = getPos(manifest,"ToolHome");
        for (int slot = 0; slot < freight.getContainerSize(); slot++)
            freight.setItem(slot, NeoCivilCompat.item(manifest.getCompound("S" + slot)));
        cargo=NeoCivilCompat.item(tag.getCompound("HeldStack"));
        source=getPos(tag,"HaulSource");
        destination=getPos(tag,"HaulDestination");
        farmSeed=NeoCivilCompat.item(tag.getCompound("FarmSeed"));
        farmSeedSource=getPos(tag,"FarmSeedSource");
        farmCursor=tag.getInt("FarmCursor");
        // Only restore intent. No lock, route or unchecked extraction survives a reload.
        String saved = tag.getString("JobState");
        if (!cargo.isEmpty()) step=Step.GOTO_DEST;
        else if (source != null && (Step.GOTO_SOURCE.name().equals(saved) || Step.EXTRACT.name().equals(saved)))
            step = Step.GOTO_SOURCE;
        else if (Step.PICKUP.name().equals(saved) && tag.hasUUID("JobPickup")) {
            ground = tag.getUUID("JobPickup");
            step = Step.PICKUP;
        } else if (tag.contains("JobCrop")) farmTarget = BlockPos.of(tag.getLong("JobCrop"));
    }

    private static void putPos(CompoundTag tag,String key,GlobalPos pos) {
        if(pos==null)return;
        var point=new CompoundTag();
        point.putString("Dimension",pos.dimension().location().toString());
        point.putLong("Pos",pos.pos().asLong());
        tag.put(key,point);
    }

    private static GlobalPos getPos(CompoundTag tag,String key) {
        if(!tag.contains(key))return null;
        var point=tag.getCompound(key);
        var id=ResourceLocation.tryParse(point.getString("Dimension"));
        return id==null?null:GlobalPos.of(ResourceKey.create(Registries.DIMENSION,id),BlockPos.of(point.getLong("Pos")));
    }
}
