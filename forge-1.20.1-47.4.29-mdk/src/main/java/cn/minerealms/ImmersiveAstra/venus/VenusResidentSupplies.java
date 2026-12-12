package cn.minerealms.ImmersiveAstra.venus;

import cn.minerealms.ImmersiveAstra.storage.NpcStorageLids;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.PotionItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.TieredItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.event.ForgeEventFactory;

final class VenusResidentSupplies {
    private static final ResourceKey<Structure> BASE =
            ResourceKey.create(Registries.STRUCTURE, VenusContent.id("venus_underground_base"));
    private static final int STORAGE_RADIUS = 8;
    private final VenusResident resident;
    private int nextMeal;
    private int restingTicks;

    VenusResidentSupplies(VenusResident resident) {
        this.resident = resident;
    }

    static boolean combatGear(ItemStack stack) {
        return !stack.isEmpty() && (Mob.getEquipmentSlotForItem(stack).isArmor()
                || stack.getItem() instanceof SwordItem || stack.getItem() instanceof AxeItem
                || stack.getItem() instanceof TridentItem || stack.getItem() instanceof Resonance.Focus);
    }

    static boolean collectible(ItemStack stack) {
        return combatGear(stack) || stack.getItem() instanceof TieredItem || stack.getItem() instanceof ShieldItem
                || stack.getItem() instanceof BowItem || stack.getItem() instanceof CrossbowItem
                || stack.is(Tags.Items.GEMS) || stack.is(Items.EMERALD)
                || stack.is(Items.AMETHYST_SHARD) || stack.is(Items.ENCHANTED_BOOK)
                || stack.is(Items.GOLD_INGOT) || stack.is(Items.NETHERITE_INGOT)
                || stack.is(Items.ENCHANTED_GOLDEN_APPLE);
    }

    static boolean canReach(VenusResident resident, BlockPos pos, double distance) {
        if (!pos.closerToCenterThan(resident.position(), distance) || !resident.level().hasChunkAt(pos)) return false;
        var result = resident.level().clip(new ClipContext(resident.getEyePosition(), Vec3.atCenterOf(pos),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, resident));
        return result.getType() == HitResult.Type.MISS || result.getBlockPos().equals(pos);
    }

    boolean acceptsSupply(ItemStack stack) {
        return food(stack) || healingPotion(stack);
    }

    private boolean food(ItemStack stack) {
        if (stack.isEmpty() || stack.is(Items.ENCHANTED_GOLDEN_APPLE)) return false;
        var food = stack.getFoodProperties(resident);
        return food != null && food.getNutrition() > 0 && food.getEffects().stream()
                .noneMatch(effect -> effect.getFirst() != null
                        && effect.getFirst().getEffect().getCategory() == MobEffectCategory.HARMFUL);
    }

    private static boolean healingPotion(ItemStack stack) {
        if (!(stack.getItem() instanceof PotionItem) || stack.getUseAnimation() != UseAnim.DRINK) return false;
        var effects = PotionUtils.getMobEffects(stack);
        return effects.stream().noneMatch(effect -> effect.getEffect().getCategory() == MobEffectCategory.HARMFUL)
                && effects.stream().anyMatch(effect -> effect.getEffect() == MobEffects.HEAL
                        || effect.getEffect() == MobEffects.REGENERATION);
    }

    void damaged() {
        restingTicks = 0;
    }

    void tick() {
        if (resident.getHealth() >= resident.getMaxHealth() || resident.hasEffect(MobEffects.REGENERATION)) {
            restingTicks = 0;
            return;
        }
        if (!resident.isSleeping() && !resident.isTrading() && resident.tickCount % 20 == 0
                && consumeFrom(resident.getInventory())) return;
        if (resident.getTarget() == null && ++restingTicks >= 600) {
            resident.heal(1);
            restingTicks = 0;
        }
    }

    private int mealSlot(Container container) {
        if (resident.tickCount < nextMeal || resident.hasEffect(MobEffects.REGENERATION)) return -1;
        float missing = resident.getMaxHealth() - resident.getHealth();
        if (missing < 2) return -1;
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            var stack = container.getItem(slot);
            if (missing >= 4 && healingPotion(stack) || food(stack)) return slot;
        }
        return -1;
    }

    private boolean consumeFrom(Container source) {
        int slot = mealSlot(source);
        if (slot < 0) return false;
        var meal = source.removeItem(slot, 1);
        var food = meal.getFoodProperties(resident);
        var item = meal.getItem();
        var remaining = meal.finishUsingItem(resident.level(), resident);
        if (item instanceof PotionItem && remaining.is(item)) remaining = Items.GLASS_BOTTLE.getDefaultInstance();
        if (!remaining.isEmpty() && !remaining.is(item)) resident.spawnAtLocation(remaining);
        if (food != null) resident.heal(Math.max(1, food.getNutrition() * 0.5f));
        source.setChanged();
        nextMeal = resident.tickCount + 60;
        restingTicks = 0;
        return true;
    }

    private List<BlockPos> stores(ServerLevel level) {
        var home = resident.getRestrictCenter();
        if (!level.hasChunkAt(home)) return List.of();
        var base = level.structureManager().getStructureWithPieceAt(home, BASE);
        if (!base.isValid()) return List.of();
        List<BlockPos> result = new ArrayList<>();
        var pieces = base.getPieces();
        int maxChunkX = SectionPos.blockToSectionCoord(home.getX() + STORAGE_RADIUS);
        int maxChunkZ = SectionPos.blockToSectionCoord(home.getZ() + STORAGE_RADIUS);
        for (int x = SectionPos.blockToSectionCoord(home.getX() - STORAGE_RADIUS); x <= maxChunkX; x++) {
            for (int z = SectionPos.blockToSectionCoord(home.getZ() - STORAGE_RADIUS); z <= maxChunkZ; z++) {
                var chunk = level.getChunkSource().getChunkNow(x, z);
                if (chunk == null) continue;
                chunk.getBlockEntities().forEach((pos, entity) -> {
                    if (entity instanceof BarrelBlockEntity && pos.distSqr(home) <= STORAGE_RADIUS * STORAGE_RADIUS
                            && pieces.stream().anyMatch(piece -> piece.getBoundingBox().isInside(pos)))
                        result.add(pos);
                });
            }
        }
        result.sort(Comparator.comparingDouble(pos -> pos.distToCenterSqr(resident.position())));
        return result;
    }

    private BarrelBlockEntity availableStore(ServerLevel level, BlockPos pos) {
        if (!level.hasChunkAt(pos) || !(level.getBlockEntity(pos) instanceof BarrelBlockEntity barrel)) return null;
        var state = barrel.saveWithoutMetadata();
        return state.getString("Lock").isEmpty() && !state.contains("LootTable") ? barrel : null;
    }

    private boolean carryValuables() {
        var inventory = resident.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (collectible(inventory.getItem(slot))) return true;
        }
        return false;
    }

    private boolean deposit(Container store) {
        boolean moved = false;
        var inventory = resident.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            var stack = inventory.getItem(slot);
            if (collectible(stack)) {
                var remaining = HopperBlockEntity.addItem(inventory, store, stack.copy(), null);
                if (remaining.getCount() != stack.getCount()) {
                    inventory.setItem(slot, remaining);
                    moved = true;
                }
            }
        }
        return moved;
    }

    void accessStore(ServerLevel level, BarrelBlockEntity barrel) {
        boolean ate = consumeFrom(barrel);
        if (deposit(barrel) || ate) NpcStorageLids.open(level, barrel.getBlockPos(), resident);
    }

    Goal storeRun() {
        return new StoreRun();
    }

    private final class StoreRun extends Goal {
        private BlockPos store;
        private Path path;
        private int nextSearch;
        private int deadline;

        StoreRun() {
            setFlags(EnumSet.of(Flag.MOVE));
        }

        private boolean calm() {
            return !resident.isSleeping() && !resident.isTrading() && resident.getTarget() == null
                    && !VenusResident.restTime(resident.level());
        }

        @Override public boolean canUse() {
            if (!calm() || resident.tickCount < nextSearch || !(resident.level() instanceof ServerLevel level)) return false;
            nextSearch = resident.tickCount + 100 + resident.getRandom().nextInt(40);
            boolean deposit = carryValuables();
            if (!deposit && resident.getMaxHealth() - resident.getHealth() < 2) return false;
            if (!ForgeEventFactory.getMobGriefingEvent(level, resident)) return false;
            for (BlockPos candidate : stores(level).stream().limit(4).toList()) {
                var barrel = availableStore(level, candidate);
                if (barrel == null || (!deposit && mealSlot(barrel) < 0)) continue;
                if (canReach(resident, candidate, 2.75)) {
                    store = candidate;
                    return true;
                }
                var route = resident.getNavigation().createPath(candidate, 1);
                if (route != null && route.canReach() && !route.isDone()) {
                    store = candidate;
                    path = route;
                    return true;
                }
            }
            return false;
        }

        @Override public void start() {
            deadline = resident.tickCount + 100;
            if (path != null) resident.getNavigation().moveTo(path, 0.85);
            else tick();
        }

        @Override public boolean canContinueToUse() {
            return store != null && calm() && resident.tickCount < deadline
                    && (!resident.getNavigation().isDone() || canReach(resident, store, 2.75));
        }

        @Override public void tick() {
            if (store == null || !canReach(resident, store, 2.75)) return;
            var level = (ServerLevel) resident.level();
            var barrel = availableStore(level, store);
            if (barrel != null && ForgeEventFactory.getMobGriefingEvent(level, resident)) {
                accessStore(level, barrel);
            }
            store = null;
        }

        @Override public void stop() {
            if (path != null && resident.getNavigation().getPath() == path) resident.getNavigation().stop();
            path = null;
            store = null;
        }
    }
}
