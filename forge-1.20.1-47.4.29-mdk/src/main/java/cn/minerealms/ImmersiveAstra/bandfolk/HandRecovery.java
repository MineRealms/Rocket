package cn.minerealms.ImmersiveAstra.bandfolk;

import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.SectionPos;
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
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BaseContainerBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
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
        if (!canLeave || !ForgeEventFactory.getMobGriefingEvent(level, hand)) return false;

        var nearby = level.getEntitiesOfClass(ItemEntity.class, hand.getBoundingBox().inflate(SEARCH_RADIUS, 3, SEARCH_RADIUS),
                item -> hand.distanceToSqr(item) <= SEARCH_RADIUS * SEARCH_RADIUS && eligibleDrop(item));
        nearby.sort(Comparator.comparingDouble(hand::distanceToSqr));
        for (var item : nearby.stream().limit(4).toList()) {
            if (takeDrop(level, item)) return true;
            if (walkTo(item.blockPosition(), 0)) {
                drop = item;
                return true;
            }
        }
        var boxes = new LinkedHashSet<BlockPos>();
        nearbyBoxes(level, boxes);
        if (team != null) {
            addTeamBox(level, boxes, team.strongbox);
            team.marks.forEach((pos, mode) -> {
                if (mode == BandData.ChestMode.SORT_FOOD) addTeamBox(level, boxes, pos);
            });
        }
        int routes = 0;
        for (BlockPos pos : boxes.stream().sorted(Comparator.comparingDouble(p -> p.distToCenterSqr(hand.position()))).toList()) {
            Container inventory = supplies(level, team, pos);
            if (inventory == null || usableSlot(inventory) < 0 || lockedStorage(level, pos)) continue;
            if (takeFromBox(level, team, pos)) return true;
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

    private void nearbyBoxes(ServerLevel level, Set<BlockPos> boxes) {
        var origin = hand.blockPosition();
        for (int x = SectionPos.blockToSectionCoord(origin.getX() - SEARCH_RADIUS);
                x <= SectionPos.blockToSectionCoord(origin.getX() + SEARCH_RADIUS); x++) {
            for (int z = SectionPos.blockToSectionCoord(origin.getZ() - SEARCH_RADIUS);
                    z <= SectionPos.blockToSectionCoord(origin.getZ() + SEARCH_RADIUS); z++) {
                var chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                chunk.getBlockEntities().forEach((pos, entity) -> {
                    if ((entity instanceof ChestBlockEntity || entity instanceof BarrelBlockEntity)
                            && pos.closerToCenterThan(hand.position(), SEARCH_RADIUS)) boxes.add(pos);
                });
            }
        }
    }

    private void addTeamBox(ServerLevel level, Set<BlockPos> boxes, GlobalPos pos) {
        if (pos != null && pos.dimension().equals(level.dimension()) && pos.pos().closerToCenterThan(hand.position(), 48))
            boxes.add(pos.pos());
    }

    private Container supplies(ServerLevel level, BandData.Band team, BlockPos pos) {
        if (!level.hasChunkAt(pos) || restricted(level, pos)) return null;
        var state = level.getBlockState(pos);
        if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            BlockPos other = pos.relative(ChestBlock.getConnectedDirection(state));
            if (!level.hasChunkAt(other) || restricted(level, other)) return null;
        }
        var key = BandService.canonical(level, pos);
        for (var owner : BandData.get(level).bands()) {
            if (owner != team && (key.equals(owner.strongbox) || owner.marks.containsKey(key))) return null;
        }
        return BandService.container(level, key);
    }

    private static boolean restricted(ServerLevel level, BlockPos pos) {
        var entity = level.getBlockEntity(pos);
        return entity instanceof ZombieChestOwnership.LootSource loot && loot.bandfolk$getPendingLoot() != null
                || entity instanceof ChestBlockEntity chest && ZombieChestOwnership.protectedLoot(chest);
    }

    private static boolean locked(ServerLevel level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof BaseContainerBlockEntity inventory
                && !inventory.saveWithoutMetadata().getString("Lock").isEmpty();
    }

    private static boolean lockedStorage(ServerLevel level, BlockPos pos) {
        if (locked(level, pos)) return true;
        var state = level.getBlockState(pos);
        return state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                && locked(level, pos.relative(ChestBlock.getConnectedDirection(state)));
    }

    private boolean takeFromBox(ServerLevel level, BandData.Band team, BlockPos pos) {
        if (!pos.closerToCenterThan(hand.position(), 2.75) || !level.hasChunkAt(pos)) return false;
        var hit = level.clip(new ClipContext(hand.getEyePosition(), Vec3.atCenterOf(pos),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, hand));
        if (hit.getType() != HitResult.Type.MISS && !hit.getBlockPos().equals(pos)) return false;
        var container = supplies(level, team, pos);
        if (container == null || lockedStorage(level, pos) || !ForgeEventFactory.getMobGriefingEvent(level, hand)) return false;
        if (!take(container)) return false;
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
        var food = stack.getFoodProperties(hand);
        return needsFood() && food != null && food.getNutrition() > 0 && food.getEffects().stream()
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
