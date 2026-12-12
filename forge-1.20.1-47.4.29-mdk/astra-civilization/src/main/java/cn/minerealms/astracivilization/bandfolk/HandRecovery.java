package cn.minerealms.astracivilization.bandfolk;

import cn.minerealms.astracivilization.storage.NpcStorageLids;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraftforge.event.ForgeEventFactory;

final class HandRecovery {
    private static final int REST_HEAL_TICKS = 600;
    private static final int SEARCH_RADIUS = 8;
    private final HandEntity hand;
    private int restTicks, nextSearch, nextUse, searchDeadline;
    private Path supplyPath;
    private ItemEntity drop;
    private BlockPos box;

    HandRecovery(HandEntity hand) { this.hand = hand; }

    void damaged() { restTicks = 0; }

    void tickRest() {
        if (hand.getHealth() >= hand.getMaxHealth() || hand.getTarget() != null || hand.hasEffect(MobEffects.REGENERATION)) {
            restTicks = 0;
        } else if (supplyPath == null && ++restTicks >= REST_HEAL_TICKS) {
            hand.heal(1);
            restTicks = 0;
        }
    }

    boolean seek(ServerLevel level, BandData.Band team, boolean canLeave) {
        if (hand.isSleeping() || hand.getTradingPlayer() != null || hand.tickCount < nextUse
                || !needsFood() && !needsPotion()) {
            stopSeeking();
            return false;
        }
        if (!canLeave) stopSeeking();
        if (supplyPath != null) {
            if (drop != null ? takeDrop(level, drop) : takeFromBox(level, team, box)) {
                stopSeeking();
                return true;
            }
            if (hand.tickCount < searchDeadline && hand.getNavigation().getPath() == supplyPath
                    && !supplyPath.isDone() && (drop == null || drop.isAlive())) return true;
            stopSeeking();
        }
        if (hand.tickCount < nextSearch) return false;
        nextSearch = hand.tickCount + 40 + hand.getRandom().nextInt(20);
        if (take(hand.provisions) || take(hand.getInventory())) return true;
        if (!ForgeEventFactory.getMobGriefingEvent(level, hand)) return false;

        var nearby = level.getEntitiesOfClass(ItemEntity.class, hand.getBoundingBox().inflate(SEARCH_RADIUS, 3, SEARCH_RADIUS),
                item -> hand.distanceToSqr(item) <= SEARCH_RADIUS * SEARCH_RADIUS && eligibleDrop(item));
        nearby.sort(Comparator.comparingDouble(hand::distanceToSqr));
        for (var item : nearby.stream().limit(4).toList()) {
            if (takeDrop(level, item)) return true;
            if (canLeave && walkTo(item.blockPosition(), 0)) {
                drop = item;
                return true;
            }
        }
        var boxes = new LinkedHashSet<BlockPos>();
        HandStorage.nearby(level, hand, canLeave ? SEARCH_RADIUS : 3, boxes);
        if (team != null && canLeave) {
            addTeamBox(level, boxes, team.strongbox);
            team.marks.forEach((pos, mode) -> {
                if (mode == BandData.ChestMode.SORT_FOOD) addTeamBox(level, boxes, pos);
            });
        }
        int routes = 0;
        for (BlockPos pos : boxes.stream().sorted(Comparator.comparingDouble(p -> p.distToCenterSqr(hand.position()))).toList()) {
            Container inventory = HandStorage.available(level, team, pos);
            if (inventory == null || usableSlot(inventory) < 0 || HandStorage.locked(level, pos)) continue;
            if (takeFromBox(level, team, pos)) return true;
            if (!canLeave) continue;
            if (++routes > 4) break;
            if (walkTo(pos, 1)) {
                box = pos;
                return true;
            }
        }
        return false;
    }

    void stopSeeking() {
        if (supplyPath != null && hand.getNavigation().getPath() == supplyPath) hand.getNavigation().stop();
        supplyPath = null;
        drop = null;
        box = null;
    }

    private boolean walkTo(BlockPos pos, int tolerance) {
        var navigation = hand.getNavigation();
        var path = navigation.createPath(pos, tolerance);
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

    private boolean takeFromBox(ServerLevel level, BandData.Band team, BlockPos pos) {
        if (!HandStorage.inReach(level, hand, pos)) return false;
        var container = HandStorage.available(level, team, pos);
        if (container == null || HandStorage.locked(level, pos) || !ForgeEventFactory.getMobGriefingEvent(level, hand)) return false;
        if (!take(container)) return false;
        NpcStorageLids.open(level, pos, hand);
        ZombieChestOwnership.recordUse(level, pos);
        return true;
    }

    private boolean eligibleDrop(ItemEntity item) {
        return item.isAlive() && !item.hasPickUpDelay() && item.getAge() > BandConfig.get().pickupDelayTicks
                && usable(item.getItem()) && hand.hasLineOfSight(item) && HandJobs.unreserved(item);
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

    private boolean take(Container inventory) {
        int slot = usableSlot(inventory);
        if (slot == -1) return false;
        var stack = inventory.removeItem(slot, 1);
        if (stack.isEmpty()) return false;
        inventory.setChanged();
        consume(stack);
        return true;
    }

    private int usableSlot(Container inventory) {
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (usable(inventory.getItem(slot))) return slot;
        }
        return -1;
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
            if (safeFood(inventory.getItem(slot))) return slot;
        }
        return -1;
    }

    private boolean needsFood() {
        return hand.hunger() >= 80 || missingHealth() >= 2 && !hand.hasEffect(MobEffects.REGENERATION);
    }

    private boolean needsPotion() {
        return missingHealth() >= 4 && !hand.hasEffect(MobEffects.REGENERATION);
    }

    private boolean usable(ItemStack stack) {
        if (stack.isEmpty() || stack.is(Items.ENCHANTED_GOLDEN_APPLE)) return false;
        if (stack.getItem() instanceof PotionItem && stack.getUseAnimation() == UseAnim.DRINK) {
            if (!needsPotion()) return false;
            var effects = PotionUtils.getMobEffects(stack);
            return effects.stream().noneMatch(effect -> effect.getEffect().getCategory() == MobEffectCategory.HARMFUL)
                    && effects.stream().anyMatch(effect -> effect.getEffect() == MobEffects.HEAL
                            || effect.getEffect() == MobEffects.REGENERATION);
        }
        return needsFood() && safeFood(stack);
    }

    private boolean safeFood(ItemStack stack) {
        if (stack.isEmpty() || stack.is(Items.ENCHANTED_GOLDEN_APPLE)) return false;
        var food = stack.getFoodProperties(hand);
        return food != null && food.getNutrition() > 0 && food.getEffects().stream()
                .noneMatch(effect -> effect.getFirst() != null
                        && effect.getFirst().getEffect().getCategory() == MobEffectCategory.HARMFUL);
    }

    private void consume(ItemStack stack) {
        var item = stack.getItem();
        var food = stack.getFoodProperties(hand);
        var remainder = stack.finishUsingItem(hand.level(), hand);
        if (item instanceof PotionItem && remainder.is(item)) remainder = new ItemStack(Items.GLASS_BOTTLE);
        if (!remainder.isEmpty() && !remainder.is(item)) hand.spawnAtLocation(remainder);
        if (food != null) {
            hand.setHunger(hand.hunger() - Math.max(20, food.getNutrition() * 8));
            hand.heal(Math.max(1, food.getNutrition() * 0.5F));
        }
        nextUse = hand.tickCount + 60;
        restTicks = 0;
    }
}
