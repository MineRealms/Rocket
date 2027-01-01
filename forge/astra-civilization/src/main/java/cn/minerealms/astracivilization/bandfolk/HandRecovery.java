package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcAid;
import cn.minerealms.astracivilization.storage.NpcMedicine;
import cn.minerealms.astracivilization.storage.NpcLoot;
import cn.minerealms.astracivilization.storage.NpcStorageLids;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraftforge.event.ForgeEventFactory;

final class HandRecovery {
    private enum Errand { MEAL, GEAR, AID }

    private static final int REST_HEAL_TICKS = 600;
    private static final int SEARCH_RADIUS = 8;
    private final HandEntity hand;
    private final NpcAid<HandEntity> aid;
    private int restTicks, nextSearch, nextUse, searchDeadline, nextEmergencySupplies;
    private boolean prioritizingOwnRecovery;
    private Path supplyPath;
    private ItemEntity drop;
    private BlockPos box;
    private Errand errand;
    private HandEntity patient;
    private HandEntity approaching;
    private java.util.UUID stalledPatient;
    private int retryAfter, progressTick;
    private double bestDistance;

    HandRecovery(HandEntity hand) {
        this.hand = hand;
        aid = new NpcAid<>(hand, HandEntity.class, other -> other.recovery.aid);
    }

    void damaged() { restTicks = 0; }

    boolean urgent() {
        return hand.getHealth() <= hand.getMaxHealth() * 0.4F && !hand.hasEffect(MobEffects.REGENERATION);
    }

    boolean hungry() { return hand.hunger() >= 80; }

    boolean critical() {
        return urgent() || hungry();
    }

    boolean canGiveFieldAid(HandEntity fellow) {
        return !hand.isBaby() && !critical() && fellow.recovery.urgent()
                && (fellow.recovery.usableSlot(hand.provisions) >= 0 || fellow.recovery.usableSlot(hand.getInventory()) >= 0);
    }

    Runnable cover(HandEntity fellow) {
        return canGiveFieldAid(fellow) ? aid.cover(fellow) : null;
    }

    boolean fieldAid(HandEntity fellow) {
        if (hand.isBaby() || critical() || !fellow.recovery.urgent()
                || !aid.fieldAid(fellow, () -> fellow.recovery.takeMeal(hand.provisions)
                || fellow.recovery.takeMeal(hand.getInventory()))) return false;
        hand.mind.helped(fellow);
        hand.getLookControl().setLookAt(fellow, 30, 30);
        hand.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        return true;
    }

    // Keep the actual order and cargo in place while taking a meal. A failed search
    // has its own cooldown, independent of the production/transport retry timer.
    void feedOnDuty(ServerLevel level, BandData.Band team) {
        var work = new CrewOrder(level, hand, team);
        if (!work.actor.contains("Meal")) {
            stopSeeking();
            nextSearch = hand.tickCount;
        }
        if (supplyPath != null) {
            if (continueSupply(level, team)) return;
            stopSupply();
        }
        if (hand.tickCount < nextUse || hand.tickCount < nextSearch) return;
        nextSearch = hand.tickCount + 40 + hand.getRandom().nextInt(20);
        boolean found = recover(level,team,true);
        if (!hungry()) return;
        String message = found ? "饥饿，正在找食物，吃完继续原订单"
                : "饥饿，附近没有可取用的食物。请补充面包到仓库或 /ia crew 食物箱，或丢在伙计附近，补齐自动继续";
        if (!message.equals(work.actor.getString("Meal"))) {
            work.actor.putString("Meal",message);
            BandData.get(level).setDirty();
            var player=level.getServer().getPlayerList().getPlayer(work.job.getUUID("Issuer"));
            if (player!=null) player.sendSystemMessage(hand.getName().copy().append("  ")
                    .append(CrewText.text(message)).append("  "+hand.blockPosition().toShortString()));
        }
    }

    boolean occupied() {
        return aid.assigned() || patient != null || approaching != null || errand != null || supplyPath != null;
    }

    void tickRest() {
        if (hand.getHealth() >= hand.getMaxHealth() || hand.getTarget() != null || hand.hasEffect(MobEffects.REGENERATION)) {
            restTicks = 0;
        } else if (supplyPath == null && ++restTicks >= REST_HEAL_TICKS) {
            hand.heal(1);
            restTicks = 0;
        }
    }

    boolean seek(ServerLevel level, BandData.Band team, boolean canLeave) {
        if (hand.isSleeping() || hand.getTradingPlayer() != null) {
            stopSeeking();
            return false;
        }
        boolean critical = critical();
        if (critical && !prioritizingOwnRecovery) {
            if (errand != Errand.MEAL && drop == null || patient != null) stopSeeking();
            nextSearch = hand.tickCount;
        }
        prioritizingOwnRecovery = critical;
        boolean canHelp = !critical && !hand.isBaby()
                && (team != null || !hand.getBrain().isActive(Activity.MEET));
        if (!canHelp && patient != null) stopSeeking();
        if (patient != null) {
            patient = aid.select(level, canLeave, other -> canTreat(other, team), hand.mind::aidCost,hand.mind.social);
            if (patient == null) stopSupply();
        }
        if (supplyPath != null) {
            if (canLeave && continueSupply(level, team)) return true;
            stopSupply();
        }
        if (patient != null && help(level, team, canLeave)) return true;
        // Spawned mobs have no ground contact on the first AI tick. A failed route then
        // consumes both search cooldowns and lets an unrelated WORK errand move the medic away.
        if (team != null && canLeave && hand.tickCount <= 1 && !hand.onGround() && !hand.isInWater()) return true;
        if (hand.tickCount < nextSearch && !(canHelp && aid.summoned(level))) return false;
        nextSearch = hand.tickCount + 40 + hand.getRandom().nextInt(20);

        boolean needsMeal = hand.tickCount >= nextUse && (needsFood() || needsPotion());
        if (needsMeal && critical && recover(level, team, canLeave)) return true;
        if (!hand.protectedResident() && !hand.isBaby() && hand.brain.armFromGround(canLeave)) return true;
        if (canHelp) {
            patient = aid.select(level, canLeave, other -> canTreat(other, team), hand.mind::aidCost, hand.mind.social,
                    other -> other.recovery.usableSlot(hand.provisions) >= 0
                            || other.recovery.usableSlot(hand.getInventory()) >= 0);
            if (patient != null && help(level, team, canLeave)) return true;
        }
        if (needsMeal && !critical && recover(level, team, canLeave)) return true;
        if (hand.protectedResident() || hand.isBaby() || !NpcMedicine.needsGear(hand, HandEntity::isCombatGear)) return false;
        return takeGear(hand.valuables) || takeGear(hand.getInventory()) || seekBox(level, team, canLeave, Errand.GEAR);
    }

    private boolean recover(ServerLevel level, BandData.Band team, boolean canLeave) {
        return takeMeal(hand.provisions) || takeMeal(hand.getInventory()) || seekMeal(level, team, canLeave);
    }

    void combatSupplies(ServerLevel level, BandData.Band team, boolean canArm) {
        boolean needsMedicine = urgent() && hand.tickCount >= nextUse;
        boolean needsWeapon = canArm && !hand.isBaby() && hand.needsWeapon();
        if (hand.tickCount < nextEmergencySupplies || !needsMedicine && !needsWeapon) return;
        nextEmergencySupplies = hand.tickCount + 45;
        if (needsMedicine && (takeMeal(hand.provisions) || takeMeal(hand.getInventory())
                || seekBox(level, team, false, Errand.MEAL))) return;
        if (needsWeapon && !hand.brain.armFromGround(false) && !takeWeapon(hand.valuables) && !takeWeapon(hand.getInventory()))
            seekBox(level, team, false, Errand.GEAR);
    }

    private boolean takeWeapon(Container source) {
        int slot = NpcMedicine.gearSlot(source, hand, HandEntity::isMeleeWeapon, hand::canStowReplacedGear);
        if (slot < 0) return false;
        hand.equipFoundGear(source.removeItem(slot, 1));
        source.setChanged();
        return true;
    }

    private boolean canTreat(HandEntity other, BandData.Band team) {
        if (hand.tickCount < retryAfter && other.getUUID().equals(stalledPatient)) return false;
        if (other.getTarget() != null || other.isSleeping() || other.getTradingPlayer() != null
                || other.tickCount < other.recovery.nextUse
                || !other.recovery.needsFood() && !other.recovery.needsPotion()) return false;
        if (needsFood() && hand.getHealth() / hand.getMaxHealth() <= other.getHealth() / other.getMaxHealth()
                && hand.hunger() >= other.hunger()) return false;
        if (!hand.hasLineOfSight(other) && enclosed(other)) return false;
        if (team != null) return team.commander.equals(hand.commander()) && team.commander.equals(other.commander())
                && team.hands.containsKey(hand.getUUID()) && team.hands.containsKey(other.getUUID());
        return hand.commander() == null && other.commander() == null && !hand.wasHired() && !other.wasHired()
                && hand.homeVillage() != null && Objects.equals(hand.homeVillage(), other.homeVillage());
    }

    // A path to the patient's occupied cell is not a treatment position when all four walls are closed.
    private static boolean enclosed(HandEntity other) {
        var level = other.level();
        var feet = other.blockPosition();
        for (var side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            var wall = feet.relative(side);
            if (!level.getBlockState(wall).isCollisionShapeFullBlock(level, wall)
                    || !level.getBlockState(wall.above()).isCollisionShapeFullBlock(level, wall.above())) return false;
        }
        return true;
    }

    // Navigation ticks every game tick, while a hired hand normally makes a new decision once a second.
    // Keep the walk on a clear, level floor responsive between decisions. Leave bends, doors and steps to pathfinding.
    void tickApproach() {
        if (approaching == null || approaching != patient || !patient.isAlive() || !aid.assigned()) return;
        if (hand.getTarget() != null || hand.isSleeping() || hand.getTradingPlayer() != null) return;
        if (critical() || !aid.owns((ServerLevel) hand.level())) {
            stopSeeking();
            return;
        }
        double distance = hand.distanceTo(patient);
        if (distance < bestDistance - 0.25) {
            progressTick = hand.tickCount;
            bestDistance = distance;
        }
        if (aid.inReach(patient)) {
            hand.getNavigation().stop();
            // Resolve a short-lived line of sight now, rather than waiting another brain interval.
            var level = (ServerLevel) hand.level();
            var team = hand.commander() == null ? null : BandData.get(level).owned(hand.commander());
            if ((hand.commander() == null || team != null && team.hands.containsKey(hand.getUUID())) && canTreat(patient, team)) {
                help(level, team, false);
            } else stopSeeking();
            return;
        }
        if (hand.tickCount - progressTick >= 40) {
            // Release the exclusive reservation before another helper's next search.
            stalledPatient = patient.getUUID();
            retryAfter = hand.tickCount + 60;
            stopSeeking();
            nextSearch = hand.tickCount;
            return;
        }
        if (!hand.onGround() || Math.abs(patient.getY() - hand.getY()) > 0.1 || !hand.hasLineOfSight(patient)) return;
        var delta = patient.position().subtract(hand.position());
        var level = hand.level();
        int steps = (int) Math.ceil(distance * 2);
        for (int step = 1; step < steps; step++) {
            var offset = delta.scale((double) step / steps);
            var feet = BlockPos.containing(hand.position().add(offset));
            var floor = feet.below();
            if (!level.getBlockState(floor).isFaceSturdy(level, floor, net.minecraft.core.Direction.UP)
                    || !level.getFluidState(feet).isEmpty()
                    || level.getBlockCollisions(hand, hand.getBoundingBox().move(offset)).iterator().hasNext()) return;
        }
        // Align before MoveControl applies forward input. A newly spawned helper may face
        // directly away, and a turn capped at 90 degrees otherwise starts against a wall.
        hand.setYRot((float) Math.toDegrees(Math.atan2(-delta.x, delta.z)));
        hand.getMoveControl().setWantedPosition(patient.getX(), patient.getY(), patient.getZ(), 0.87);
    }

    private net.minecraft.world.SimpleContainer volunteer(ServerLevel level, BandData.Band team, HandEntity other) {
        if (!other.atLeisure(level) || other.recovery.needsFood() || other.recovery.needsPotion()) return null;
        boolean peer = team == null ? hand.commander()==null && other.commander()==null
                && !hand.wasHired() && !other.wasHired() && hand.homeVillage()!=null
                && Objects.equals(hand.homeVillage(),other.homeVillage())
                : team.commander.equals(hand.commander()) && team.commander.equals(other.commander())
                && team.hands.containsKey(hand.getUUID()) && team.hands.containsKey(other.getUUID());
        return peer ? other.provisions : null;
    }

    private boolean help(ServerLevel level, BandData.Band team, boolean canLeave) {
        if (!aid.owns(level)) {
            stopSeeking();
            return false;
        }
        var needed = patient.recovery;
        Container source = hand.provisions;
        int slot = needed.usableSlot(source);
        if (slot < 0) {
            source = hand.getInventory();
            slot = needed.usableSlot(source);
        }
        if (slot < 0 && aid.askNearby(level, hand.provisions, other -> volunteer(level,team,other), needed::usableSlot)) {
            source=hand.provisions;
            slot=needed.usableSlot(source);
        }
        if (slot < 0) {
            if (seekBox(level, team, canLeave, Errand.AID)) return true;
            aid.requestSupport(other -> volunteer(level,team,other), needed::usableSlot);
        } else if (aid.inReach(patient)) {
            var dose = source.removeItem(slot, 1);
            if (!dose.isEmpty()) {
                source.setChanged();
                hand.getLookControl().setLookAt(patient, 30, 30);
                hand.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
                float before = patient.getHealth();
                int hunger = patient.hunger();
                boolean regen = patient.hasEffect(MobEffects.REGENERATION);
                needed.consume(dose);
                if (patient.getHealth() > before || patient.hunger() < hunger || !regen && patient.hasEffect(MobEffects.REGENERATION))
                    hand.mind.helped(patient);
                stopSeeking();
                return true;
            }
        } else {
            hand.brain.stopScavenging();
            if (aid.approach(level, patient, canLeave)) {
                if (approaching != patient) {
                    approaching = patient;
                    progressTick = hand.tickCount;
                    bestDistance = hand.distanceTo(patient);
                }
                return true;
            }
        }
        stopSeeking();
        return false;
    }

    private boolean seekMeal(ServerLevel level, BandData.Band team, boolean canLeave) {
        if (!ForgeEventFactory.getMobGriefingEvent(level, hand)) return false;
        var nearby = level.getEntitiesOfClass(ItemEntity.class, hand.getBoundingBox().inflate(SEARCH_RADIUS, 3, SEARCH_RADIUS),
                item -> hand.distanceToSqr(item) <= SEARCH_RADIUS * SEARCH_RADIUS && eligibleDrop(item));
        nearby.sort(Comparator.comparingDouble(hand::distanceToSqr));
        for (var item : nearby.stream().limit(4).toList()) {
            if (takeDrop(level, item)) return true;
            if (canLeave && startSupplyPath(hand.getNavigation().createPath(item.blockPosition(), 0))) {
                drop = item;
                NpcLoot.reserve(item, hand);
                return true;
            }
        }
        return seekBox(level, team, canLeave, Errand.MEAL);
    }

    private boolean seekBox(ServerLevel level, BandData.Band team, boolean canLeave, Errand task) {
        if (!ForgeEventFactory.getMobGriefingEvent(level, hand)) return false;
        var boxes = new LinkedHashSet<BlockPos>();
        HandStorage.nearby(level, hand, canLeave ? SEARCH_RADIUS : 3, boxes);
        if (team != null && canLeave) {
            addTeamBox(level, boxes, team.strongbox);
            team.marks.forEach((pos, mode) -> {
                if (mode == (task == Errand.GEAR ? BandData.ChestMode.SORT_GEAR : BandData.ChestMode.SORT_FOOD))
                    addTeamBox(level, boxes, pos);
            });
        }
        if (team != null && canLeave && task == Errand.MEAL && hungry()) {
            for (String key : FOOD_STORES) {
                var site=team.workOrder.getCompound(key);
                if (!level.dimension().location().toString().equals(site.getString("World"))) continue;
                var pos=BlockPos.of(site.getLong("At"));
                if (pos.closerToCenterThan(hand.position(),48)) boxes.add(pos);
            }
        }
        int routes = 0;
        var stops = boxes.stream().sorted(Comparator.comparingDouble(p -> p.distToCenterSqr(hand.position()))).limit(16).toList();
        if (task == Errand.AID) {
            stops = aid.supplies(level, stops, pos -> medicalStore(level, team, pos), container -> {
                int i = slot(container, task);
                return i >= 0 && hand.provisions.canAddItem(container.getItem(i).copyWithCount(1)) ? i : -1;
            }, pos -> Math.sqrt(pos.distToCenterSqr(hand.position())));
        }
        for (BlockPos pos : stops) {
            if (task != Errand.AID) {
                String key = foodStore(level,team,pos,task);
                Container inventory = supplies(level,team,pos,key);
                if (inventory == null || supplySlot(inventory,task,team,key,pos) < 0) continue;
            }
            if (takeFromBox(level, team, pos, task)) return true;
            if (!canLeave) continue;
            if (routes++ >= 4) break;
            if (startSupplyPath(HandStorage.approach(level, hand, pos))) {
                box = pos;
                if (task == Errand.AID) aid.collecting(pos, stops.size());
                errand = task;
                return true;
            }
            if (task == Errand.AID) aid.missed(pos, true);
        }
        return false;
    }

    private boolean continueSupply(ServerLevel level, BandData.Band team) {
        boolean done = drop != null ? takeDrop(level, drop) : takeFromBox(level, team, box, errand);
        if (done) {
            stopSupply();
            return true;
        }
        boolean walking = hand.tickCount < searchDeadline && hand.getNavigation().getPath() == supplyPath
                && !supplyPath.isDone() && (drop != null ? drop.isAlive() : errand != Errand.AID || patient != null);
        if (!walking && errand == Errand.AID && patient != null && box != null)
            aid.missed(box, !HandStorage.inReach(level, hand, box));
        return walking;
    }

    void stopSeeking() {
        aid.stop();
        patient = null;
        approaching = null;
        stopSupply();
    }

    private void stopSupply() {
        if (supplyPath != null && hand.getNavigation().getPath() == supplyPath) hand.getNavigation().stop();
        supplyPath = null;
        if (drop != null) NpcLoot.release(drop, hand);
        drop = null;
        box = null;
        errand = null;
    }

    private boolean startSupplyPath(Path path) {
        var navigation = hand.getNavigation();
        if (path == null || !path.canReach() || path.isDone()) return false;
        hand.brain.stopScavenging();
        if (!navigation.moveTo(path, 0.9)) return false;
        supplyPath = path;
        searchDeadline = hand.tickCount + 150;
        return true;
    }

    private void addTeamBox(ServerLevel level, Set<BlockPos> boxes, GlobalPos pos) {
        if (pos != null && pos.dimension().equals(level.dimension()) && pos.pos().closerToCenterThan(hand.position(), 48))
            boxes.add(pos.pos());
    }

    private boolean takeFromBox(ServerLevel level, BandData.Band team, BlockPos pos, Errand task) {
        if (!HandStorage.inReach(level, hand, pos)) return false;
        String key = foodStore(level,team,pos,task);
        var container = task == Errand.AID ? medicalStore(level, team, pos) : supplies(level,team,pos,key);
        if (container == null || !ForgeEventFactory.getMobGriefingEvent(level, hand)) return false;
        if (supplySlot(container,task,team,key,pos)<0 || !HandJobs.turn(level,pos,hand,task==Errand.AID || urgent())) return false;
        boolean took = switch (task) {
            case MEAL -> takeMeal(container, supplySlot(container,task,team,key,pos));
            case GEAR -> takeGear(container, supplySlot(container,task,team,key,pos));
            case AID -> aid.pack(level, container, slot(container, task), hand.provisions);
        };
        if (!took) return false;
        if (task == Errand.AID) aid.collected(pos);
        NpcStorageLids.open(level, pos, hand);
        ZombieChestOwnership.recordUse(level, pos);
        return true;
    }

    private static final java.util.List<String> FOOD_STORES = java.util.List.of("食物箱","仓库","仓库2","仓库3");

    private String foodStore(ServerLevel level,BandData.Band team,BlockPos pos,Errand task) {
        if (team!=null && task==Errand.MEAL && hungry()) {
            for (String key : FOOD_STORES)
                if (CrewOrders.samePlace(team.workOrder.getCompound(key),level,pos)) return key;
        }
        return null;
    }

    private Container supplies(ServerLevel level,BandData.Band team,BlockPos pos,String key) {
        if (!level.hasChunkAt(pos) || HandStorage.locked(level,pos)) return null;
        if (key==null) return HandStorage.available(level,team,pos);
        if (!CrewSpace.mayUse(level,pos,team.commander) || HandStorage.streetBin(level,pos)
                || !HandJobs.availableTo(level,pos,hand) || !HandStorage.unlocks(level,pos,hand)) return null;
        return HandStorage.forOrder(level,team,pos);
    }

    private int supplySlot(Container inventory,Errand task,BandData.Band team,String key,BlockPos pos) {
        // When logging, the last axe is work equipment, not a free upgrade for a bystander.
        if (task == Errand.GEAR && team != null && team.project != null && team.project.kind == HandTerrain.Kind.FELL
                && team.strongbox != null && team.strongbox.equals(BandService.canonical((ServerLevel)hand.level(), pos)))
            return NpcMedicine.gearSlot(inventory, hand, stack -> HandEntity.isCombatGear(stack)
                    && !stack.canPerformAction(net.minecraftforge.common.ToolActions.AXE_DIG), hand::canStowReplacedGear);
        if (key==null) return slot(inventory,task);
        if (hand.tickCount < nextUse) return -1;
        for (int i=0; i<inventory.getContainerSize(); i++) {
            var food=inventory.getItem(i);
            if (NpcMedicine.safeFood(food,hand)
                    && CrewOrder.count(inventory,food)>CrewOrder.reserve(team.workOrder,key,food)) return i;
        }
        return -1;
    }

    private int slot(Container inventory, Errand task) {
        return switch (task) {
            case MEAL -> usableSlot(inventory);
            case GEAR -> gearSlot(inventory);
            case AID -> patient == null ? -1 : patient.recovery.usableSlot(inventory);
        };
    }

    Container medicalStore(ServerLevel level, BandData.Band team, BlockPos pos) {
        var owner = team == null ? hand.getUUID() : team.commander;
        if (!NpcAid.mayFetch(level, pos, half -> level.getBlockEntity(half) instanceof BaseContainerBlockEntity box
                && !box.getPersistentData().getBoolean("astrathief:generated_loot")
                && !HandStorage.streetBin(level, half) && HandJobs.availableTo(level, half, hand)
                && CrewSpace.mayUse(level, half, owner))) return null;
        return supplies(level, team, pos, null);
    }

    private int gearSlot(Container inventory) {
        return NpcMedicine.gearSlot(inventory, hand, HandEntity::isCombatGear, hand::canStowReplacedGear);
    }

    private boolean takeGear(Container inventory) {
        return takeGear(inventory, gearSlot(inventory));
    }

    private boolean takeGear(Container inventory, int slot) {
        if (slot < 0) return false;
        var gear = inventory.removeItem(slot, 1);
        if (gear.isEmpty()) return false;
        hand.equipFoundGear(gear);
        inventory.setChanged();
        return true;
    }

    private boolean eligibleDrop(ItemEntity item) {
        return item.isAlive() && !item.hasPickUpDelay() && item.getAge() > BandConfig.get().pickupDelayTicks
                && hand.tickCount >= nextUse && NpcMedicine.treatmentScore(item.getItem(), hand, hand.hunger() >= 80) > 0
                && hand.hasLineOfSight(item) && NpcLoot.available(item, hand);
    }

    private boolean takeDrop(ServerLevel level, ItemEntity item) {
        if (hand.distanceToSqr(item) > 2.25 || !eligibleDrop(item)
                || !ForgeEventFactory.getMobGriefingEvent(level, hand)) return false;
        var stack = item.getItem();
        var meal = stack.split(1);
        hand.finishPickup(item, stack, 1);
        consume(meal);
        return true;
    }

    private boolean takeMeal(Container inventory) {
        return takeMeal(inventory,usableSlot(inventory));
    }

    private boolean takeMeal(Container inventory,int slot) {
        if (slot < 0) return false;
        var stack = inventory.removeItem(slot, 1);
        if (stack.isEmpty()) return false;
        inventory.setChanged();
        consume(stack);
        return true;
    }

    private int usableSlot(Container inventory) {
        return hand.tickCount < nextUse ? -1 : NpcMedicine.treatmentSlot(inventory, hand, hand.hunger() >= 80);
    }

    private float missingHealth() { return hand.getMaxHealth() - hand.getHealth(); }

    boolean canShareMeal() {
        return !needsFood() && (mealSlot(hand.provisions) >= 0 || mealSlot(hand.getInventory()) >= 0);
    }

    boolean shareMealWith(HandRecovery neighbor) {
        if (!neighbor.needsFood() || neighbor.hand.getTarget() != null || neighbor.usableSlot(neighbor.hand.provisions) >= 0
                || neighbor.usableSlot(neighbor.hand.getInventory()) >= 0) return false;
        Container source = hand.provisions;
        int slot = neighbor.mealSlot(source);
        if (slot < 0) {
            source = hand.getInventory();
            slot = neighbor.mealSlot(source);
        }
        if (slot < 0 || !neighbor.hand.provisions.canAddItem(source.getItem(slot).copyWithCount(1))) return false;
        neighbor.hand.provisions.addItem(source.removeItem(slot, 1));
        source.setChanged();
        return true;
    }

    private int mealSlot(Container inventory) {
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (NpcMedicine.safeFood(inventory.getItem(slot), hand)) return slot;
        }
        return -1;
    }

    private boolean needsFood() {
        return hand.hunger() >= 80 || missingHealth() >= 2 && !hand.hasEffect(MobEffects.REGENERATION);
    }

    private boolean needsPotion() {
        return missingHealth() >= 4 && !hand.hasEffect(MobEffects.REGENERATION);
    }

    private void consume(ItemStack stack) {
        int nutrition = NpcMedicine.administer(stack, hand, hand.provisions);
        if (nutrition > 0) hand.setHunger(hand.hunger() - (int) Math.min(100L, nutrition * 8L));
        nextUse = hand.tickCount + 60;
        restTicks = 0;
    }
}
